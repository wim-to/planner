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

    @Test fun theChosenFilesComeBackByName() = runBlocking {
        val url = picker.begin("android")
        assertTrue(url, url.startsWith("https://example.test/auth/google/start?platform=android&challenge=") && url.endsWith("&pick=1"))
        val pick = picker.finish("C", "S", "a1,b2", null)
        assertEquals(DrivePick(listOf(Attachment("u1", "Plan", "application/pdf"), Attachment("u2"))), pick)
        assertEquals("https://example.test/auth/google/files", asked.single().first)
        assertTrue(asked.single().second!!.contains("\"picked\":\"a1,b2\""))
        // The same link again (or one nobody asked for) does nothing.
        assertNull(picker.finish("C", "S", "a1,b2", null))
        assertEquals(1, asked.size)
    }

    @Test fun nothingChosenIsSilentAndAFailureIsNot() = runBlocking {
        picker.begin("android")
        assertNull(picker.finish(null, null, null, "access_denied"))
        picker.begin("android")
        assertNull(picker.finish("C", "S", "", null))
        assertEquals(0, asked.size)
        picker.begin("android")
        assertEquals(DrivePick(failed = true), picker.finish(null, null, null, "server_error"))
        answer = HttpResponse(502, """{"error":"drive_failed"}""")
        picker.begin("android")
        assertEquals(DrivePick(failed = true), picker.finish("C", "S", "a1", null))
    }
}
