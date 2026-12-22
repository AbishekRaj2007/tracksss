package app.tracksss.core.parse

import app.tracksss.core.Money
import java.io.File
import java.math.BigDecimal
import kotlin.test.assertEquals
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/** Runs every sample in `testdata/alerts`. The format is described in `testdata/README.md`. */
class SampleAlertsTest {
    @TestFactory
    fun samples(): List<DynamicTest> {
        val files = File(System.getProperty("testdata"), "alerts").listFiles().orEmpty().sorted()
        val tests = files.flatMap { file -> readSamples(file) }
        check(tests.isNotEmpty()) { "No samples found" }
        return tests
    }

    private fun readSamples(file: File) = file.readText().trim().split(Regex("\n\\s*\n")).map { block ->
        val (title, from, text, want) = block.lines()
        DynamicTest.dynamicTest("${file.name}: ${title.removePrefix("# ")}") {
            val body = text.removePrefix("text: ").replace("\\n", "\n")
            val result = AlertParser.parse(sender = from.removePrefix("from: "), body = body)
            assertEquals(expected(want.removePrefix("want: ")), result)
        }
    }

    private fun expected(want: String): ParseResult {
        val parts = want.split(" | ")
        val (type, value) = parts.first().split(" ")
        val details = parts.drop(1).associate { it.substringBefore(" ") to it.substringAfter(" ") }
        return when (type) {
            "ignored" -> ParseResult.Ignored(IgnoreReason.valueOf(value))

            "review" -> ParseResult.NeedsReview(ReviewReason.valueOf(value))

            else ->
                ParseResult.Payment(
                    amount = Money(BigDecimal(value).movePointRight(2).longValueExact()),
                    direction = Direction.valueOf(type.uppercase()),
                    kind = details["kind"]?.let(PaymentKind::valueOf) ?: PaymentKind.NORMAL,
                    accountEnding = details["account"],
                    counterparty = details["party"],
                    reference = details["ref"]
                )
        }
    }
}
