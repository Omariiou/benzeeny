package fuel.core

import kotlin.math.abs

/** Reads the car's odometer out of OCR text and judges a reading against what the app expects. */
object Odometer {
    /** Letters a 7-segment / LCD digit is often read as. */
    private val lookalikes = mapOf(
        'S' to '5', 's' to '5', 'O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0',
        'I' to '1', 'l' to '1', 'i' to '1', '|' to '1', 'B' to '8', 'Z' to '2', 'z' to '2',
        'G' to '6', 'b' to '6', 'q' to '9', 'g' to '9',
    )
    private val digitRun = Regex("\\d{3,7}")

    /** Numbers of 3–7 digits in the text. Letters are fixed only inside tokens that already hold a digit, so "km" stays "km". */
    fun candidates(text: String): List<Int> =
        text.split(Regex("\\s+"))
            .map { tok -> if (tok.any(Char::isDigit)) tok.map { lookalikes[it] ?: it }.joinToString("") else tok }
            .flatMap { tok -> digitRun.findAll(tok).map { it.value.toInt() } }
            .distinct()

    /**
     * The reading to suggest. With a known expected value, the closest candidate wins (speedometer
     * labels like 200 / 220 lose). Without one, the candidate with the most digits.
     */
    fun pick(candidates: List<Int>, expectedKm: Double): Int? =
        if (expectedKm > 0) candidates.minByOrNull { abs(it - expectedKm) }
        else candidates.maxWithOrNull(compareBy<Int>({ it.toString().length }, { it }))

    const val RESET_BELOW_KM = 500.0
    const val FAR_AHEAD_KM = 1500.0

    sealed interface Check {
        /** The car ran [km] more than the app recorded (someone else drove, GPS missed a trip). */
        data class Missing(val km: Double) : Check
        /** The app is at or slightly above the car; only the shown odometer is corrected. */
        data object InLine : Check
        /** Far below what the app expects: probably the odometer was reset, ask the driver. */
        data object MaybeReset : Check
        /** Far above: probably a typo or a misread, ask the driver to check. */
        data class FarAhead(val km: Double) : Check
    }

    fun check(readingKm: Double, expectedKm: Double): Check {
        val diff = readingKm - expectedKm
        return when {
            diff < -RESET_BELOW_KM -> Check.MaybeReset
            diff < 1.0 -> Check.InLine
            diff > FAR_AHEAD_KM -> Check.FarAhead(diff)
            else -> Check.Missing(diff)
        }
    }
}
