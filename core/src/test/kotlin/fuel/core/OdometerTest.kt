package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OdometerTest {
    // What ML Kit returns for a Golf Mk3 dashboard: speedometer labels, the LCD read with an S, the clock.
    private val dash = "40\n200\n20 km\nS483\n220\n240\n1/min x 100\n10\n12:00\n70"

    @Test fun lcdDigitReadAsLetterIsFixed() = assertTrue(5483 in Odometer.candidates(dash))

    @Test fun unitsAreNotTurnedIntoDigits() = assertEquals(listOf(100), Odometer.candidates("km 1/min x 100"))

    @Test fun closestToExpectedWins() = assertEquals(5483, Odometer.pick(Odometer.candidates(dash), 5470.0))

    @Test fun withoutExpectedLongestWins() = assertEquals(5483, Odometer.pick(Odometer.candidates(dash), 0.0))

    // The real Golf Mk3 photo: LCD 6981, clock 8:47, while the app wrongly believed the odometer was 92.
    private val golf = "120 140\n100\n160\n80\nkm/h\n180\n60\n200\n40\n220\nkm\n20\n6981\n240\n30 40\n1/min x 100\n8:47\n70\n110"

    @Test fun mainOdometerBeatsDialLabelsEvenWhenAppIsWrong() = assertEquals(6981, Odometer.pick(Odometer.candidates(golf), 92.0))

    @Test fun mainOdometerWithoutExpected() = assertEquals(6981, Odometer.pick(Odometer.candidates(golf), 0.0))

    @Test fun smallReadingStillPossibleForANewCar() = assertEquals(240, Odometer.pick(listOf(200, 240), 238.0))

    @Test fun noNumbers() = assertEquals(null, Odometer.pick(Odometer.candidates("km"), 5000.0))

    @Test fun checks() {
        assertEquals(Odometer.Check.Missing(40.0), Odometer.check(5483.0, 5443.0))
        assertEquals(Odometer.Check.InLine, Odometer.check(5483.0, 5483.4))
        assertEquals(Odometer.Check.InLine, Odometer.check(5480.0, 5483.0))
        assertEquals(Odometer.Check.MaybeReset, Odometer.check(12.0, 5483.0))
        assertTrue(Odometer.check(9000.0, 5483.0) is Odometer.Check.FarAhead)
    }
}
