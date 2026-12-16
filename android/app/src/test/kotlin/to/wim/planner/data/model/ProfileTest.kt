package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject
    private val photo = "https://lh3.googleusercontent.com/a/ACg8ocK123=s100"

    @Test
    fun `people me gives the primary name and the photo that is not Google's placeholder`() {
        val p = json(
            """{"names":[{"displayName":"Other"},{"displayName":" Ann Lee ","metadata":{"primary":true}}],
            "photos":[{"url":"https://lh3.googleusercontent.com/a/def=s100","default":true,"metadata":{"primary":true}},{"url":"$photo"}]}""",
        )
        assertEquals(Profile.Me("Ann Lee", photo), Profile.meOf(p))
    }

    @Test
    fun `a placeholder, a photo elsewhere or nothing gives no photo`() {
        assertEquals(Profile.Me(), Profile.meOf(json("""{"photos":[{"url":"$photo","default":true}]}""")))
        assertEquals(Profile.Me(), Profile.meOf(json("""{"photos":[{"url":"https://evil.example/me.png"}]}""")))
        assertEquals(Profile.Me(), Profile.meOf(json("""{"photos":[{"url":"http://lh3.googleusercontent.com/a/x"}]}""")))
        assertEquals(Profile.Me(), Profile.meOf(json("{}")))
    }

    @Test
    fun `only https addresses on googleusercontent com are photos`() {
        assertTrue(Profile.isGooglePhoto(photo))
        assertFalse(Profile.isGooglePhoto("https://googleusercontent.com.evil.example/a"))
        assertFalse(Profile.isGooglePhoto("https://evilgoogleusercontent.com/a"))
        assertFalse(Profile.isGooglePhoto("javascript:alert(1)"))
        assertFalse(Profile.isGooglePhoto(null))
    }

    @Test
    fun `the size at the end of Google's address is swapped`() {
        assertEquals("https://lh3.googleusercontent.com/a/ACg8ocK123=s96-c", Profile.sized(photo, 96))
        assertEquals("https://lh3.googleusercontent.com/a/x=s96-c", Profile.sized("https://lh3.googleusercontent.com/a/x=s64-c", 96))
        assertEquals("https://lh3.googleusercontent.com/a/x", Profile.sized("https://lh3.googleusercontent.com/a/x", 96))
        assertNull(Profile.sized("https://evil.example/x=s100", 96))
    }

    @Test
    fun `the initial is the name's first letter, else the address's`() {
        assertEquals("A", Profile.initialOf("ann lee", "x@y.com"))
        assertEquals("É", Profile.initialOf(" ", "émile@y.com"))
        assertEquals("", Profile.initialOf(null, null))
        assertEquals("😀", Profile.initialOf("😀 Joy", null))
    }

    @Test
    fun `this phone's copy is read back and checked`() {
        val me = Profile.Me("Ann", photo)
        assertEquals(me, Profile.decode(Profile.encode(me)))
        assertEquals(Profile.Me("Ann", null), Profile.decode("""{"name":"Ann","photo":"https://evil.example/x"}"""))
        assertNull(Profile.decode("""{"name":" "}"""))
        assertNull(Profile.decode("not json"))
        assertNull(Profile.decode(null))
    }
}
