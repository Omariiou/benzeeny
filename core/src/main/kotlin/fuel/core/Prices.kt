package fuel.core

import kotlin.math.abs

data class PriceBook(val prices: Map<FuelGrade, Double>) {
    fun price(g: FuelGrade): Double = prices[g] ?: DEFAULT.prices.getValue(g)
    fun with(g: FuelGrade, price: Double) = PriceBook(prices + (g to price))

    companion object {
        /** Egypt, Dec 2026. Re-verify before each release. */
        val DEFAULT = PriceBook(mapOf(FuelGrade.G80 to 20.75, FuelGrade.G92 to 22.25, FuelGrade.G95 to 24.00))
    }
}

/** newPrice is non-null when the pump numbers reveal a price change worth saving. */
data class ResolvedRefuel(val liters: Double, val egp: Double, val newPrice: Double?)

object RefuelInput {
    private const val CHANGE_THRESHOLD = 0.02

    fun resolve(egp: Double?, liters: Double?, grade: FuelGrade, book: PriceBook): ResolvedRefuel {
        val e = egp?.takeIf { it > 0 }
        val l = liters?.takeIf { it > 0 }
        val stored = book.price(grade)
        return when {
            e != null && l != null -> {
                val p = e / l
                ResolvedRefuel(l, e, p.takeIf { abs(it - stored) / stored > CHANGE_THRESHOLD })
            }
            e != null -> ResolvedRefuel(e / stored, e, null)
            l != null -> ResolvedRefuel(l, l * stored, null)
            else -> throw IllegalArgumentException("Enter the amount, the liters, or both")
        }
    }
}

fun tripCostEgp(distanceKm: Double, rateL100: Double, pricePerL: Double): Double =
    distanceKm * rateL100 / 100 * pricePerL
