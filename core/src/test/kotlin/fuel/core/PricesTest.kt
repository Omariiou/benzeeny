package fuel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PricesTest {
    private val book = PriceBook.DEFAULT

    @Test fun defaults() {
        assertEquals(20.75, book.price(FuelGrade.G80), 1e-9)
        assertEquals(22.25, book.price(FuelGrade.G92), 1e-9)
        assertEquals(24.00, book.price(FuelGrade.G95), 1e-9)
    }

    @Test fun samePriceNoUpdate() = assertNull(RefuelInput.resolve(445.0, 20.0, FuelGrade.G92, book).newPrice)

    @Test fun changedPriceDetected() = assertEquals(25.0, RefuelInput.resolve(500.0, 20.0, FuelGrade.G92, book).newPrice!!, 1e-9)

    @Test fun smallDifferenceIgnored() = assertNull(RefuelInput.resolve(450.0, 20.0, FuelGrade.G92, book).newPrice) // 22.5, +1.1%

    @Test fun onlyMoney() {
        val r = RefuelInput.resolve(222.5, null, FuelGrade.G92, book)
        assertEquals(10.0, r.liters, 1e-9); assertNull(r.newPrice)
    }

    @Test fun onlyLiters() = assertEquals(240.0, RefuelInput.resolve(null, 10.0, FuelGrade.G95, book).egp, 1e-9)

    @Test(expected = IllegalArgumentException::class) fun neither() { RefuelInput.resolve(null, null, FuelGrade.G92, book) }

    @Test(expected = IllegalArgumentException::class) fun zero() { RefuelInput.resolve(0.0, null, FuelGrade.G92, book) }

    @Test fun tripCost() = assertEquals(18.69, tripCostEgp(12.0, 7.0, 22.25), 1e-9)

    @Test fun withPrice() = assertEquals(25.0, book.with(FuelGrade.G92, 25.0).price(FuelGrade.G92), 1e-9)
}
