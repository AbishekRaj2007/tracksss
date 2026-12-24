package app.tracksss.sync

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class SyncHttpTest {
    @Test
    fun snapshotRequiresExactCodeAndUsesRevisionTag() {
        val request = checkNotNull(
            parse(
                "GET /snapshot HTTP/1.1\r\nHost: 192.168.1.3\r\nAuthorization: Bearer 012345678\r\nIf-None-Match: \"4\"\r\n\r\n"
            )
        )
        assertEquals("/snapshot", request.path)
        assertEquals("\"4\"", request.tag)
        assertTrue(request.authorized("012345678"))
        assertFalse(request.authorized("012345679"))
        assertFalse(checkNotNull(parse("GET /identity HTTP/1.1\r\n\r\n")).authorized("012345678"))
    }

    @Test
    fun rejectsWritesUnknownPathsBodiesAndAmbiguousHeaders() {
        assertNull(parse("POST /snapshot HTTP/1.1\r\n\r\n"))
        assertNull(parse("GET /backup HTTP/1.1\r\n\r\n"))
        assertNull(parse("GET /snapshot HTTP/1.1\r\nContent-Length: 4\r\n\r\ndata"))
        assertNull(parse("GET /snapshot HTTP/1.1\r\nAuthorization: A\r\nauthorization: B\r\n\r\n"))
        assertNull(parse("GET /snapshot HTTP/1.1\r\nLarge: " + "x".repeat(9000) + "\r\n\r\n"))
    }

    private fun parse(text: String) = readSyncRequest(text.byteInputStream())
}
