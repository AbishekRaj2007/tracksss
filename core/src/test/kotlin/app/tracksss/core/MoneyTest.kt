package app.tracksss.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MoneyTest {
    @Test
    fun `adds and subtracts whole paise exactly`() {
        assertEquals(Money(30), Money(10) + Money(20))
        assertEquals(Money(-10), Money(10) - Money(20))
    }

    @Test
    fun `fails instead of wrapping around when an amount is too large`() {
        assertFailsWith<ArithmeticException> { Money(Long.MAX_VALUE) + Money(1) }
        assertFailsWith<ArithmeticException> { Money(Long.MIN_VALUE) - Money(1) }
    }

    @Test
    fun `shows amounts with Indian commas, and paise only when there are some`() {
        assertEquals("0", Money(0).format())
        assertEquals("320", Money(32_000).format())
        assertEquals("1,250.50", Money(125_050).format())
        assertEquals("1,23,456.07", Money(12_345_607).format())
        assertEquals("1,00,00,000", Money(1_000_000_000).format())
        assertEquals("-0.05", Money(-5).format())
        assertEquals("-92,23,37,20,36,85,47,758.08", Money(Long.MIN_VALUE).format())
    }

    @Test
    fun `plain numbers have no commas and always two decimals`() {
        assertEquals("123456.50", Money(12_345_650).plain())
        assertEquals("0.05", Money(5).plain())
        assertEquals("-400.00", Money(-40_000).plain())
        assertEquals("-92233720368547758.08", Money(Long.MIN_VALUE).plain())
    }
}
