package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test fun threeGrades() = assertEquals(3, FuelGrade.values().size)
}
