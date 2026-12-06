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

    /** The main odometer has 4+ digits; dial labels (20…240, 10…70) and a trip meter rarely do. */
    const val MAIN_MIN_KM = 1000

    /**
     * The reading to suggest. Only 4+ digit numbers are considered when any were read, so a dial label
     * never wins over the main odometer, even when the app's own odometer is wrong. Among those, the one
     * closest to [expectedKm] when it is believable (4+ digits too), otherwise the longest.
     */
    fun pick(candidates: List<Int>, expectedKm: Double): Int? {
        val big = candidates.filter { it >= MAIN_MIN_KM }
        val pool = big.ifEmpty { candidates }
        return if (expectedKm >= MAIN_MIN_KM || (big.isEmpty() && expectedKm > 0)) pool.minByOrNull { abs(it - expectedKm) }
        else pool.maxWithOrNull(compareBy<Int>({ it.toString().length }, { it }))
    }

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
