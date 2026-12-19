package nu.vandael.minnodo.model

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** How the files of tasks are shown (docs/spec.md#attachments), as nextcloud/src/model/files.ts. */
object Files {
    private val UNITS = listOf("B", "KB", "MB", "GB", "TB")

    /**
     * A file's size as Nextcloud shows sizes: in B, KB, MB, GB or TB of 1024 each, with at most one
     * decimal and without a thousands separator.
     */
    fun formatSize(
        bytes: Long,
        locale: Locale,
    ): String {
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < UNITS.size - 1) {
            value /= 1024
            unit++
        }
        val format =
            NumberFormat.getNumberInstance(locale).apply {
                maximumFractionDigits = if (unit == 0) 0 else 1
                isGroupingUsed = false
                // As JavaScript's Intl rounds: a half away from zero.
                roundingMode = RoundingMode.HALF_UP
            }
        return "${format.format(value)} ${UNITS[unit]}"
    }
}
