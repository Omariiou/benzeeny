package fuel.core

/** Parses numbers typed on Arabic or English keyboards ("٢٢٫٢٥", "22,25", "22.25"). */
fun parseNumber(text: String): Double? {
    val normalized = buildString {
        for (c in text.trim()) append(
            when (c) {
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫', ',' -> '.'
                else -> c
            }
        )
    }
    return normalized.toDoubleOrNull()
}
