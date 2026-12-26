package com.example.polyfile.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import com.example.polyfile.R
import com.example.polyfile.data.document.OpenedDocument

internal fun Context.showToast(@StringRes message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

/** Hands the original document to another app. */
internal fun Context.shareDocument(document: OpenedDocument) {
    val uri = Uri.parse(document.uri)
    val intent = Intent(Intent.ACTION_SEND)
        .setType(contentResolver.getType(uri) ?: "application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(document.name, uri)
    try {
        startActivity(Intent.createChooser(intent, null))
    } catch (_: SecurityException) {
        // The sending app allowed only this app to read the document.
        showToast(R.string.share_not_allowed)
    }
}

/** Opens a link from a document in the browser, mail or phone app. */
internal fun Context.openLink(uri: Uri) {
    if (uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")) return
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        showToast(R.string.no_app_for_link)
    }
}
