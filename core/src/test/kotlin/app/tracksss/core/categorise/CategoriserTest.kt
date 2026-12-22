package app.tracksss.core.categorise

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CategoriserTest {
    @Test
    fun `different spellings of one merchant share a key`() {
        listOf("SWIGGY", "Swiggy Limited", "swiggy@okbank", "SWIGGY  PVT. LTD", "Swiggy 482913").forEach {
            assertEquals("SWIGGY", merchantKey(it), it)
        }
        assertEquals("JUICE CORNER", merchantKey("juice.corner@okbank"))
    }

    @Test
    fun `payment addresses that are only a number stay distinct`() {
        assertEquals("Q100000001", merchantKey("q100000001@okbank"))
        assertEquals("9000000001", merchantKey("9000000001@okbank"))
        assertEquals("24SEVEN STORE", merchantKey("24SEVEN STORE"))
    }

    @Test
    fun `a name without letters or digits has no key`() {
        assertNull(merchantKey(null))
        assertNull(merchantKey(" - "))
        assertEquals("LTD", merchantKey("LTD"))
    }

    @Test
    fun `recognises common merchants`() {
        val expected = mapOf(
            "SWIGGY" to BuiltInCategory.FOOD,
            "Swiggy Instamart" to BuiltInCategory.GROCERIES,
            "swiggyupi@okbank" to BuiltInCategory.FOOD,
            "AMAZON IN" to BuiltInCategory.SHOPPING,
            "Amazon Prime Video" to BuiltInCategory.ENTERTAINMENT,
            "UBER INDIA" to BuiltInCategory.TRAVEL,
            "CITY METRO" to BuiltInCategory.TRAVEL,
            "SRI BALAJI MEDICALS" to BuiltInCategory.HEALTH,
            "AIRTEL PREPAID" to BuiltInCategory.BILLS,
            "SHARMA PETROL PUMP" to BuiltInCategory.TRAVEL,
            "SMS CHARGES" to BuiltInCategory.FEES
        )
        expected.forEach { (name, category) -> assertEquals(category, knownCategory(merchantKey(name)!!), name) }
    }

    @Test
    fun `does not guess from part of an ordinary word`() {
        listOf("RAVI KUMAR", "METROPOLIS", "OLAF HANSEN", "CAFETERIA SUPPLIES", "Q100000001").forEach {
            assertNull(knownCategory(merchantKey(it)!!), it)
        }
    }
}
