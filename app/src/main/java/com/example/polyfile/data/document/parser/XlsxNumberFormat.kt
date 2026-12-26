package com.example.polyfile.data.document.parser

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats raw cell values with the subset of Excel number formats that matters for reading:
 * dates, times, percentages, decimals, thousands separators and currency symbols.
 */
internal class XlsxNumberFormat(private val locale: Locale, private val uses1904Dates: Boolean) {
    private val symbols = DecimalFormatSymbols.getInstance(locale)

    fun format(raw: String, formatId: Int, customCode: String?): String {
        val value = raw.toBigDecimalOrNull() ?: return raw
        val code = customCode ?: BUILT_IN[formatId] ?: return general(value)
        if (code.equals("General", ignoreCase = true) || code == "@") return general(value)

        val section = code.split(';').first()
        val pattern = section.replace(LITERALS, "").lowercase()
        val isElapsed = ELAPSED.containsMatchIn(section)
        return when {
            isElapsed -> elapsed(value)
            pattern.any { it in "ydhs" } || 'm' in pattern -> date(value, pattern) ?: general(value)
            pattern.none { it in "0#?" } -> general(value)
            else -> number(value, section, pattern)
        }
    }

    private fun general(value: BigDecimal): String {
        val rounded = value.round(MathContext(15)).stripTrailingZeros()
        if (rounded.signum() == 0) return "0"
        val exponent = rounded.precision() - rounded.scale()
        if (exponent > 20 || exponent < -8) return rounded.toString().replace('.', symbols.decimalSeparator)
        return rounded.toPlainString().replace('.', symbols.decimalSeparator)
    }

    private fun number(value: BigDecimal, section: String, pattern: String): String {
        if ('e' in pattern) return general(value)
        val decimals = pattern.substringAfter('.', "").takeWhile { it in "0#?" }
        val format = DecimalFormat("0", symbols).apply {
            isGroupingUsed = ',' in pattern.substringBefore('.')
            groupingSize = 3
            // Codes such as "00000" keep the leading zeros of postal codes.
            minimumIntegerDigits = pattern.substringBefore('.').count { it == '0' }.coerceAtLeast(1)
            minimumFractionDigits = decimals.count { it == '0' }
            maximumFractionDigits = decimals.length
            roundingMode = RoundingMode.HALF_UP
        }
        val isPercent = '%' in pattern
        val text = format.format(if (isPercent) value.movePointRight(2) else value)
        val currency = CURRENCY.find(section)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        return when {
            isPercent -> "$text %"
            currency.isNullOrEmpty() -> text
            else -> "$text $currency"
        }
    }

    private fun date(value: BigDecimal, pattern: String): String? {
        val hasTime = pattern.any { it in "hs" }
        val hasDate = pattern.any { it in "yd" } || !hasTime
        val serial = value.toDouble()
        if (serial < 0 || serial > MAX_SERIAL) return null
        var days = serial.toLong()
        val seconds = Math.round((serial - days) * SECONDS_PER_DAY)
        val epoch = if (uses1904Dates) {
            LocalDate.of(1904, 1, 1)
        } else {
            // Excel counts the non-existent 29 February 1900, so earlier dates are off by one.
            if (days < 60) days++
            LocalDate.of(1899, 12, 30)
        }
        val moment: LocalDateTime = epoch.plusDays(days).atStartOfDay().plusSeconds(seconds)
        val time = if ('s' in pattern) "HH:mm:ss" else "HH:mm"
        val day = if (locale.language == Locale.GERMAN.language) "dd.MM.yyyy" else "yyyy-MM-dd"
        val output = when {
            hasDate && hasTime -> "$day $time"
            hasDate -> day
            else -> time
        }
        return moment.format(DateTimeFormatter.ofPattern(output, locale))
    }

    private fun elapsed(value: BigDecimal): String {
        val total = Math.round(value.toDouble() * SECONDS_PER_DAY)
        return "%d:%02d:%02d".format(Locale.ROOT, total / 3600, total / 60 % 60, total % 60)
    }

    private companion object {
        const val SECONDS_PER_DAY = 86_400
        const val MAX_SERIAL = 2_958_465.999
        val LITERALS = Regex("\"[^\"]*\"|\\\\.|\\[[^\\]]*\\]|_.|\\*.")
        val ELAPSED = Regex("\\[(h+|m+|s+)\\]", RegexOption.IGNORE_CASE)
        val CURRENCY = Regex("\\[\\$([^\\-\\]]+)[^\\]]*\\]|([€$£¥])")
        val BUILT_IN = mapOf(
            1 to "0", 2 to "0.00", 3 to "#,##0", 4 to "#,##0.00", 9 to "0%", 10 to "0.00%",
            14 to "d.m.yyyy", 15 to "d-mmm-yy", 16 to "d-mmm", 17 to "mmm-yy", 18 to "h:mm", 19 to "h:mm:ss",
            20 to "h:mm", 21 to "h:mm:ss", 22 to "d.m.yyyy h:mm", 37 to "#,##0", 38 to "#,##0",
            39 to "#,##0.00", 40 to "#,##0.00", 45 to "h:mm:ss", 46 to "[h]:mm:ss", 47 to "h:mm:ss",
        )
    }
}
