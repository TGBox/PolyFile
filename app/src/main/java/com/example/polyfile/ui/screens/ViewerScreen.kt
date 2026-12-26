package com.example.polyfile.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.polyfile.R
import com.example.polyfile.data.document.DocumentContent
import com.example.polyfile.data.document.DocumentError
import com.example.polyfile.data.document.OpenedDocument
import com.example.polyfile.ui.ViewerState
import com.example.polyfile.ui.shareDocument
import com.example.polyfile.ui.viewer.FindController
import com.example.polyfile.ui.viewer.PdfViewer
import com.example.polyfile.ui.viewer.TableViewer
import com.example.polyfile.ui.viewer.WebViewer

private const val MIN_TEXT_SCALE = 0.7f
private const val MAX_TEXT_SCALE = 2.5f
private const val TEXT_SCALE_STEP = 0.15f

/** Shows one document with search, text size and share actions. */
@Composable
fun ViewerScreen(
    state: ViewerState,
    onBackClick: () -> Unit,
    onDisplayFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val document = (state as? ViewerState.Ready)?.document
    val find = remember(document) { FindController() }
    var isSearching by rememberSaveable(document?.uri) { mutableStateOf(false) }
    var textScale by rememberSaveable { mutableFloatStateOf(1f) }
    val closeSearch = {
        isSearching = false
        find.search("")
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (isSearching && document != null) {
                BackHandler(onBack = closeSearch)
                SearchBar(find, closeSearch)
            } else {
                ViewerBar(
                    document = document,
                    onBackClick = onBackClick,
                    onSearchClick = { isSearching = true },
                    onTextScaleChange = { step ->
                        textScale = (textScale + step).coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            when (state) {
                ViewerState.Closed -> Unit
                ViewerState.Loading -> CircularProgressIndicator()
                is ViewerState.Failed -> ErrorMessage(state.error, onBackClick)
                is ViewerState.Ready -> DocumentView(state.document, find, textScale, onDisplayFailed)
            }
        }
    }
}

@Composable
private fun DocumentView(
    document: OpenedDocument,
    find: FindController,
    textScale: Float,
    onDisplayFailed: () -> Unit,
) {
    when (val content = document.content) {
        DocumentContent.Pdf -> PdfViewer(document.file, onDisplayFailed)
        is DocumentContent.Table -> TableViewer(content, find, textScale)
        is DocumentContent.Web -> Column(Modifier.fillMaxSize()) {
            if (content.isTruncated) TruncatedNotice()
            WebViewer(content, find, textScale, onDisplayFailed, Modifier.weight(1f))
        }
    }
}

/** Tells the reader that only the beginning of a very large file is shown. */
@Composable
internal fun TruncatedNotice() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.truncated_notice),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewerBar(
    document: OpenedDocument?,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onTextScaleChange: (Float) -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = document?.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = { BackButton(onBackClick) },
        actions = {
            if (document != null) {
                val hasText = document.content != DocumentContent.Pdf
                if (hasText) {
                    IconButton(onClick = onSearchClick) {
                        Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search))
                    }
                }
                ViewerMenu(document, hasText, onTextScaleChange)
            }
        },
    )
}

@Composable
private fun ViewerMenu(document: OpenedDocument, hasText: Boolean, onTextScaleChange: (Float) -> Unit) {
    val context = LocalContext.current
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (hasText) {
                // The menu stays open, so that the size can be changed in several steps.
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.text_larger)) },
                    onClick = { onTextScaleChange(TEXT_SCALE_STEP) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.text_smaller)) },
                    onClick = { onTextScaleChange(-TEXT_SCALE_STEP) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share)) },
                onClick = {
                    isOpen = false
                    context.shareDocument(document)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(find: FindController, onCloseClick: () -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }

    TopAppBar(
        navigationIcon = { BackButton(onCloseClick) },
        title = {
            TextField(
                value = find.query,
                onValueChange = find::search,
                placeholder = { Text(stringResource(R.string.search)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        actions = {
            if (find.query.isNotEmpty()) {
                val current = if (find.matchCount == 0) 0 else find.currentMatch + 1
                Text(
                    text = stringResource(R.string.position, current, find.matchCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            IconButton(onClick = { find.step(forward = false) }, enabled = find.matchCount > 0) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.previous_match))
            }
            IconButton(onClick = { find.step(forward = true) }, enabled = find.matchCount > 0) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.next_match))
            }
        },
    )
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
}

@Composable
private fun ErrorMessage(error: DocumentError, onBackClick: () -> Unit) {
    val message = when (error) {
        DocumentError.UNSUPPORTED -> R.string.error_unsupported
        DocumentError.LEGACY_OFFICE -> R.string.error_legacy_office
        DocumentError.PROTECTED -> R.string.error_protected
        DocumentError.TOO_LARGE -> R.string.error_too_large
        DocumentError.NOT_ACCESSIBLE -> R.string.error_not_accessible
        DocumentError.DAMAGED -> R.string.error_damaged
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(32.dp),
    ) {
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onBackClick) { Text(stringResource(R.string.back)) }
    }
}
