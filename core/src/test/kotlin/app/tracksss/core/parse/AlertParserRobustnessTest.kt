package app.tracksss.core.parse

import java.io.File
import java.time.Duration
import kotlin.random.Random
import kotlin.test.Test
import org.junit.jupiter.api.assertTimeoutPreemptively

/** Alert text comes from outside the app, so no text may crash or stall the parser. */
class AlertParserRobustnessTest {
    private val sender = "VM-TESTBK-S"

    @Test
    fun `survives damaged messages`() {
        val random = Random(seed = 1)
        val bodies =
            File(System.getProperty("testdata"), "alerts")
                .listFiles()
                .orEmpty()
                .flatMap { it.readLines() }
                .filter { it.startsWith("text: ") }
        val noise = "0123456789.,;:/*()@₹\n \u0000\u200B\uD83D😀रु"
        assertTimeoutPreemptively(Duration.ofSeconds(20)) {
            repeat(20_000) {
                val text = StringBuilder(bodies.random(random))
                repeat(random.nextInt(1, 12)) {
                    val at = random.nextInt(text.length)
                    if (random.nextBoolean()) text.insert(at, noise.random(random)) else text.deleteCharAt(at)
                }
                AlertParser.parse(sender, text.toString())
            }
        }
    }

    @Test
    fun `survives very long and repetitive messages`() {
        val pieces = listOf("Rs.", "Rs.1 ", "9", "a/c ", "debited to a ", "ref 1", "UPI/", " ", "otp ", "x*", "@", "")
        assertTimeoutPreemptively(Duration.ofSeconds(10)) {
            pieces.forEach { AlertParser.parse(sender, "Rs.5 debited " + it.repeat(50_000)) }
        }
    }

    @Test
    fun `survives amounts too large to store`() {
        AlertParser.parse(sender, "Rs.${"9".repeat(60)} debited from A/c XX1234")
    }
}
