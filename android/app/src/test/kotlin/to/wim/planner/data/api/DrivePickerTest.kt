package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.Attachment

class DrivePickerTest {
    private val asked = mutableListOf<Pair<String, String?>>()
    private var answer = HttpResponse(200, """{"files":[{"fileUrl":"u1","title":"Plan","mimeType":"application/pdf"},{"fileUrl":"u2","title":"","mimeType":null}]}""")
    private val picker = DrivePicker(FakeHttp { _, url, _, body ->
        asked += url to body
        answer
    }, "https://example.test")

    /** The state the server signs for a start page: it carries the challenge. */
    private fun stateOf(url: String): String {
        val challenge = url.substringAfter("challenge=").substringBefore("&")
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"c":"$challenge"}""".toByteArray()) + ".sig"
    }

    @Test fun anAnswerNobodyHereAskedForLeavesTheChoiceOpen() = runBlocking {
        val state = stateOf(picker.begin("android"))
        assertNull(picker.finish(null, null, null, "access_denied"))
        assertNull(picker.finish("X", "S", "a9", null))
        assertEquals(0, asked.size)
        assertEquals(2, picker.finish("C", state, "a1,b2", null)!!.files.size)
    }

    @Test fun theChosenFilesComeBackByName() = runBlocking {
        val url = picker.begin("android")
        assertTrue(url, url.startsWith("https://example.test/auth/google/start?platform=android&challenge=") && url.endsWith("&pick=1"))
        val state = stateOf(url)
        val pick = picker.finish("C", state, "a1,b2", null)
        assertEquals(DrivePick(listOf(Attachment("u1", "Plan", "application/pdf"), Attachment("u2"))), pick)
        assertEquals("https://example.test/auth/google/files", asked.single().first)
        assertTrue(asked.single().second!!.contains("\"picked\":\"a1,b2\""))
        // The same link again (or one nobody asked for) does nothing.
        assertNull(picker.finish("C", state, "a1,b2", null))
        assertEquals(1, asked.size)
    }

    @Test fun nothingChosenIsSilentAndAFailureIsNot() = runBlocking {
        var state = stateOf(picker.begin("android"))
        assertNull(picker.finish(null, state, null, "access_denied"))
        state = stateOf(picker.begin("android"))
        assertNull(picker.finish("C", state, "", null))
        assertEquals(0, asked.size)
        state = stateOf(picker.begin("android"))
        assertEquals(DrivePick(failed = true), picker.finish(null, state, null, "server_error"))
        answer = HttpResponse(502, """{"error":"drive_failed"}""")
        state = stateOf(picker.begin("android"))
        assertEquals(DrivePick(failed = true), picker.finish("C", state, "a1", null))
    }
}
