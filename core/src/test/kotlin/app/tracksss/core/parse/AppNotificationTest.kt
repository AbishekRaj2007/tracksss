package app.tracksss.core.parse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AppNotificationTest {
    private val bankText = "Rs.320.00 debited from A/c XX1234 to SWIGGY. Ref 000000000001"

    @Test
    fun `joins the title and the longest text`() {
        assertEquals("Paid\n₹20 to Metro, line 2", notificationBody("Paid", "₹20 to Metro", "₹20 to Metro, line 2"))
        assertEquals("Paid ₹20", notificationBody("Paid ₹20", null, " "))
        assertEquals("₹20 paid to Metro", notificationBody("₹20 paid", "₹20 paid to Metro", null))
        assertEquals("", notificationBody(null, null, null))
    }

    @Test
    fun `what a friend writes in a chat is never a payment`() {
        val messages = listOf(
            "I sent you Rs 500 on UPI",
            "Paid ₹900 for dinner, you owe me 300",
            "Rs.500 received, thanks!",
            "USD 20 paid"
        )
        messages.forEach {
            assertEquals(ParseResult.Ignored(IgnoreReason.CHAT), AlertParser.parse("Ravi", it, isChat = true), it)
        }
    }

    @Test
    fun `a bank message shown by a chat app still counts`() {
        assertIs<ParseResult.Payment>(AlertParser.parse("Test Bank", bankText, isChat = true))
        assertIs<ParseResult.Payment>(AlertParser.parse("VM-TESTBK", bankText, isChat = true))
    }

    @Test
    fun `a bank message from a phone number is still a scam`() {
        val asShownByApps =
            listOf("+91 90000 00000", "(900) 000-0002", "\u202A+91\u00A090000\u201100000\u202C", "900.000.0002")
        asShownByApps.forEach {
            assertEquals(
                ParseResult.Ignored(IgnoreReason.PERSONAL_NUMBER),
                AlertParser.parse(it, bankText, isChat = true),
                it
            )
        }
    }
}
