package app.tracksss.core.categorise

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CategoryTest {
    @Test
    fun `every category reads back as itself`() {
        val own = listOf("Friend", "FOOD", "own:odd", "दोस्त").map(::OwnCategory)
        (BuiltInCategory.entries + own).forEach { assertEquals(it, Category.of(it.stored)) }
        assertEquals("FOOD", BuiltInCategory.FOOD.stored)
    }

    @Test
    fun `anything else is refused`() {
        listOf("", "own:", "own: ", "PETS").forEach {
            assertFailsWith<IllegalArgumentException>(it) { Category.of(it) }
        }
    }

    @Test
    fun `typed names are tidied`() {
        assertEquals("Office lunch", cleanCategoryName("  Office \n lunch "))
        assertNull(cleanCategoryName(" \t "))
        assertEquals(40, cleanCategoryName("a".repeat(90))?.length)
    }
}
