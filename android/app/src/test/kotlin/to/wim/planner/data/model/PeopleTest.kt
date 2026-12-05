package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeopleTest {
    private val ann = Person("a", "Ann")
    private val bob = Person("b", "Bob")

    @Test
    fun `people only named on a page are added after the listed users`() {
        val guest = Person("g", "Gast")
        assertEquals(listOf(ann, bob, guest), People.merge(listOf(ann, bob), listOf(bob, guest, guest)))
    }

    @Test
    fun `a name from a page fills in a listed user without one, and nameless people are left out`() {
        val merged = People.merge(listOf(Person("a", ""), Person("x", "")), listOf(ann, Person("y", "")))
        assertEquals(listOf(ann), merged)
    }

    @Test
    fun `an id is never shown as a name`() {
        val people = listOf(ann, Person("m", "", "m@x.be"))
        assertEquals("Ann", People.name("a", people))
        assertEquals("m@x.be", People.name("m", people))
        assertNull(People.name("42605621-4273", people))
        assertEquals("Ann, Onbekend", People.names(listOf("a", "42605621-4273"), people, "Onbekend"))
    }
}
