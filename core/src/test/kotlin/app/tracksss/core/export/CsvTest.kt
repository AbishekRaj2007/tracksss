package app.tracksss.core.export

import kotlin.test.Test
import kotlin.test.assertEquals

class CsvTest {
    private fun line(vararg cells: String) = csvOf(listOf(cells.toList()))

    @Test
    fun `plain cells are joined with commas and lines end the standard way`() {
        assertEquals("a,b\r\n1,2\r\n", csvOf(listOf(listOf("a", "b"), listOf("1", "2"))))
    }

    @Test
    fun `commas, quotes and line breaks stay inside their cell`() {
        assertEquals("\"Ravi, Priya\",\"the \"\"best\"\"\",\"a\nb\"\r\n", line("Ravi, Priya", "the \"best\"", "a\nb"))
    }

    @Test
    fun `text from an alert can't run as a spreadsheet formula`() {
        assertEquals("'=1+1,'+91,'@x,'-cmd,'\tx\r\n", line("=1+1", "+91", "@x", "-cmd", "\tx"))
        assertEquals("\"'=HYPERLINK(\"\"x\"\")\"\r\n", line("=HYPERLINK(\"x\")"))
    }

    @Test
    fun `negative numbers stay numbers`() = assertEquals("-12.50,-3\r\n", line("-12.50", "-3"))
}
