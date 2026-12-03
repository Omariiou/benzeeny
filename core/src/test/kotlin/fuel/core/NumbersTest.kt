package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumbersTest {
    @Test fun western() = assertEquals(22.25, parseNumber("22.25")!!, 1e-9)
    @Test fun arabicIndic() = assertEquals(55.0, parseNumber("٥٥")!!, 1e-9)
    @Test fun arabicDecimalSeparator() = assertEquals(22.25, parseNumber("٢٢٫٢٥")!!, 1e-9)
    @Test fun comma() = assertEquals(7.5, parseNumber("7,5")!!, 1e-9)
    @Test fun spaces() = assertEquals(300.0, parseNumber(" 300 ")!!, 1e-9)
    @Test fun blank() = assertNull(parseNumber(""))
    @Test fun garbage() = assertNull(parseNumber("abc"))
}
