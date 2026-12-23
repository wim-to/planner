package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotsTest {
    private val settings = PlannerSettings(projects = listOf(Project("p1", "Algemeen", "#3949AB"), Project("p2", "Boortmeerbeek", "#B5531C")))
    private val n1 = "0123456789abcdef0123456789abcdef"
    private val n2 = "fedcba9876543210fedcba9876543210"

    @Test
    fun `format writes the exact Planner description`() {
        val text = Slots.format("Algemeen", listOf("Offerte" to "https://www.notion.so/Offerte-$n1", "Kostenraming" to "https://app.clickup.com/t/86abc"))
        assertEquals(
            "Tijdslot van de Planner\nProject: Algemeen\n\nTaken:\n1. Offerte\nhttps://www.notion.so/Offerte-$n1\n2. Kostenraming\nhttps://app.clickup.com/t/86abc",
            text,
        )
        assertEquals("Tijdslot van de Planner\nProject: Algemeen\n", Slots.format("Algemeen", emptyList()))
    }

    @Test
    fun `parse reads project and tasks in order`() {
        val text = Slots.format("Boortmeerbeek", listOf("A" to "https://www.notion.so/A-$n2", "B" to "https://app.clickup.com/t/9012/86xyz", "C" to "https://notion.so/$n1"))
        val info = Slots.parse(text, "anything", settings)
        assertEquals("p2", info.projectId)
        assertEquals(listOf(n2, "cu:86xyz", n1), info.taskIds)
    }

    @Test
    fun `parse keeps each task's title and link as written`() {
        val text = Slots.format("Algemeen", listOf("Offerte" to "https://www.notion.so/Offerte-$n1", "Bug" to "https://app.clickup.com/t/86abc"), listOf(45, null))
        val info = Slots.parse(text, "x", settings)
        assertEquals(mapOf(n1 to "Offerte", "cu:86abc" to "Bug"), info.titles)
        assertEquals(mapOf(n1 to "https://www.notion.so/Offerte-$n1", "cu:86abc" to "https://app.clickup.com/t/86abc"), info.urls)
        assertEquals(mapOf(n1 to 45), info.minutes)
    }

    @Test
    fun `parse falls back to the title and reads HTML descriptions`() {
        val html = "Tijdslot van de Planner<br><br>Taken:<br>1. A<br><a href=\"https://www.notion.so/A-${n1.uppercase()}\"><b>li</b>nk</a>"
        val info = Slots.parse(html, "algemeen", settings)
        assertEquals("p1", info.projectId)
        assertEquals(listOf(n1), info.taskIds)
    }

    @Test
    fun `parse ignores repeats and unknown projects`() {
        val info = Slots.parse("Project: Onbekend\nhttps://www.notion.so/$n1 https://www.notion.so/$n1", "x", settings)
        assertEquals(null, info.projectId)
        assertEquals(listOf(n1), info.taskIds)
    }

    @Test
    fun `notion ids come from dashed ids and URLs`() {
        assertEquals(n1, Slots.notionId("01234567-89ab-cdef-0123-456789abcdef"))
        assertEquals(n1, Slots.notionId("https://www.notion.so/Title-$n1?pvs=4"))
    }

    @Test
    fun `dropInto reorders by the row the insertion line is drawn at`() {
        val list = listOf("a", "b", "c")
        fun drop(x: String, i: Int?) = Slots.dropInto(list, x, i) { it }.joinToString("")
        assertEquals("bac", drop("a", 2))
        assertEquals("bca", drop("a", 3))
        assertEquals("cab", drop("c", 0))
        assertEquals("abc", drop("b", 1))
        assertEquals("abc", drop("b", 2))
    }

    @Test
    fun `stepIndex moves a row one place up or down`() {
        val list = listOf("a", "b", "c")
        fun step(x: String, up: Boolean) = Slots.dropInto(list, x, Slots.stepIndex(list.indexOf(x), up)) { it }.joinToString("")
        assertEquals("bac", step("b", up = true))
        assertEquals("acb", step("b", up = false))
        assertEquals("bac", step("a", up = false))
        assertEquals("acb", step("c", up = true))
    }

    @Test
    fun `moveIndex puts a dragged row at the place it was let go`() {
        val list = listOf("a", "b", "c", "d")
        fun move(from: Int, to: Int) = Slots.dropInto(list, list[from], Slots.moveIndex(from, to)) { it }.joinToString("")
        assertEquals("bcad", move(0, 2))
        assertEquals("bcda", move(0, 3))
        assertEquals("dabc", move(3, 0))
        assertEquals("acbd", move(2, 1))
        assertEquals("abcd", move(1, 1))
    }

    @Test
    fun `dropInto inserts a task from elsewhere, null or too far means at the end`() {
        val list = listOf("a", "b")
        fun drop(x: String, i: Int?) = Slots.dropInto(list, x, i) { it }.joinToString("")
        assertEquals("axb", drop("x", 1))
        assertEquals("abx", drop("x", null))
        assertEquals("abx", drop("x", 9))
        assertEquals("xab", drop("x", -1))
        assertEquals("x", Slots.dropInto(emptyList(), "x", 0) { it }.joinToString(""))
    }

    @Test
    fun `dropInto replaces the moved entry with the new copy`() {
        val list = listOf("a" to 1, "b" to 1)
        assertEquals(listOf("b" to 1, "a" to 2), Slots.dropInto(list, "a" to 2, 2) { it.first })
    }

    @Test
    fun `parse reads a dashed Notion id, every Notion host and a ClickUp custom id`() {
        val dashed = "01234567-89ab-cdef-0123-456789abcdef"
        val text = listOf(
            "1. A", "https://www.notion.so/$dashed",
            "2. B", "https://team.notion.site/Een-pagina-$n2?pvs=4",
            "3. C", "https://app.clickup.com/t/9012/DEV-123",
            "4. D", "https://app.clickup.com/t/86a_b",
        ).joinToString("\n")
        assertEquals(listOf(n1, n2, "cu:DEV-123", "cu:86a_b"), Slots.parse(text, "x", settings).taskIds)
        val third = "aaaaaaaabbbbccccddddeeeeeeeeeeee"
        assertEquals(listOf(third), Slots.parse("https://www.notion.com/Titel-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "x", settings).taskIds)
        // The view of a database is not the page.
        assertEquals(listOf(n1), Slots.parse("https://www.notion.so/werk/$n1?v=$n2", "x", settings).taskIds)
        // A Notion link without a page id is no task.
        assertEquals(emptyList<String>(), Slots.parse("https://www.notion.so/help", "x", settings).taskIds)
    }

    @Test
    fun `format leaves out an empty project line and an empty task list`() {
        assertEquals("Tijdslot van de Planner\n", Slots.format(null, emptyList()))
        assertEquals("Tijdslot van de Planner\n", Slots.format(" ", emptyList()))
    }

    @Test
    fun `a slot is an event in a project's slot calendar that Planner wrote as a slot or that is named after a project there`() {
        val s = PlannerSettings(projects = listOf(Project("a", "Werk", "#000000", slotCal = "shared"), Project("b", "Thuis", "#000000", slotCal = "shared"), Project("c", "Club", "#000000")))
        val e = CalEvent("shared", "e", "Overleg", start = 0, end = Dates.HOUR)
        // An ordinary event in a calendar that also holds slots stays an event.
        assertEquals(false, Slots.isSlot(e, s))
        assertEquals(true, Slots.isSlot(e.copy(description = Slots.format("Thuis", emptyList())), s))
        assertEquals(true, Slots.isSlot(e.copy(title = " thuis "), s))
        assertEquals(false, Slots.isSlot(e.copy(calendarId = "other", description = Slots.HEADER), s))
        assertEquals(false, Slots.isSlot(e.copy(calendarId = "other", title = "Club"), s))
        // A slot saved in a calendar of its own: Planner's header and the id of a project that exists.
        val own = e.copy(calendarId = "other", projectId = "a", description = Slots.format("Werk", emptyList()))
        assertEquals(true, Slots.isSlot(own, s))
        assertEquals(false, Slots.isSlot(own.copy(projectId = "gone"), s))
        assertEquals(false, Slots.isSlot(own.copy(description = ""), s))
        assertEquals(false, Slots.isSlot(own.copy(attendees = listOf(Attendee("x@y"))), s))
        assertEquals(false, Slots.isSlot(e.copy(title = "Werk", allDay = true), s))
        assertEquals(false, Slots.isSlot(e.copy(title = "Werk", attendees = listOf(Attendee("x@y"))), s))
        assertEquals(false, Slots.isSlot(e.copy(title = "Werk"), PlannerSettings()))
    }

    @Test
    fun `a list made from an older copy goes on the one the slot has now`() {
        fun lines(vararg ids: String) = ids.map { SlotLine(it, it, it) }
        fun ids(known: List<String>, wanted: List<SlotLine>, now: List<SlotLine>) = Slots.rebase(known, wanted, now).map { it.id }
        assertEquals(listOf("b", "a", "c"), ids(listOf("a", "b"), lines("b", "a"), lines("a", "b", "c")))
        assertEquals(listOf("b"), ids(listOf("a", "b"), lines("b", "a"), lines("b")))
        assertEquals(listOf("a", "new"), ids(listOf("a", "b"), lines("a", "new"), lines("a", "b")))
    }

    @Test
    fun `text around Planner's list stays, also when Google made HTML of it`() {
        val url = "https://www.notion.so/" + "a".repeat(32)
        val list = Slots.format("Werk", listOf("Offerte" to url), listOf(45))
        assertEquals(list, Slots.withNotes("", list))
        assertEquals(list, Slots.withNotes(list, list))
        assertEquals("Eerst bellen\n\n$list\n\nKamer 4", Slots.withNotes("Eerst bellen\n\n$list\n\nKamer 4", list))
        val html = "Eerst bellen<br><br>" + list.replace("\n", "<br>").replace(url, "<a href=\"$url\">$url</a>") + "<br><br>Kamer 4 &amp; 5"
        assertEquals("Eerst bellen\n\n$list\n\nKamer 4 & 5", Slots.withNotes(html, list))
        // Twice gives the same.
        val once = Slots.withNotes(html, list)
        assertEquals(once, Slots.withNotes(once, list))
    }

    @Test
    fun `a description of thousands of half links is read at once`() {
        val text = "<a href=\"x\" ".repeat(20_000)
        val start = System.nanoTime()
        Slots.plainText(text)
        assertTrue("took too long", System.nanoTime() - start < 2_000_000_000L)
    }

    @Test
    fun `a less-than sign in one title and a greater-than sign in a later one hide no tasks`() {
        fun url(n: Int) = "https://app.clickup.com/t/86ab$n"
        for (titles in listOf(listOf("Kaartje oma <3", "b", "Menu > Instellingen"), listOf("Laadtijd < 2 s", "Export -> import testen", "c"), listOf("a <b", "c> d", "e"))) {
            val text = Slots.format("Werk", titles.mapIndexed { i, t -> t to url(i) })
            assertEquals(titles, Slots.parse(text, "", PlannerSettings()).let { p -> p.taskIds.map { p.titles[it] } })
            assertEquals("Code < 4\n\n$text", Slots.withNotes("Code < 4\n\n$text", text))
            // As Google Calendar keeps it once edited there.
            val html = text.lines().joinToString("<br>") { l -> if (l.startsWith("https")) "<a href=\"$l\">$l</a>" else l.replace("<", "&lt;").replace(">", "&gt;") }
            assertEquals(titles.indices.map { "cu:86ab$it" }, Slots.parse(html, "", PlannerSettings()).taskIds)
        }
    }

    @Test
    fun `a task link in a title is no task of its own, and a list under the tasks stays`() {
        val b = "https://app.clickup.com/t/86b"
        val text = Slots.format("Werk", listOf("Zie https://app.clickup.com/t/86other" to "https://app.clickup.com/t/86a", "b" to b))
        assertEquals(listOf("cu:86a", "cu:86b"), Slots.parse(text, "", PlannerSettings()).taskIds)
        val next = Slots.format("Werk", listOf("b" to b))
        assertEquals("$next\n\nMeenemen:\n1. Laptop\n2. Lader", Slots.withNotes("$text\n\nMeenemen:\n1. Laptop\n2. Lader", next))
    }

    @Test
    fun `somebody's own numbered notes under the tasks stay (audit 2026-12-23, round 8)`() {
        fun list(vararg n: String) = Slots.format("Acme", n.map { it to "https://app.clickup.com/t/$it" })
        val notes = "\n\nAfspraken:\n3. Factuur sturen\n4. Jan bellen"
        assertEquals(list("b") + notes, Slots.withNotes(list("a", "b") + notes, list("b")))
        val agenda = "\n\nAgenda:\n1. Offerte\n2. Planning"
        assertEquals(list("a") + agenda, Slots.withNotes(list() + agenda, list("a")))
        assertEquals(list("b") + "\n\n3. Bel Jan", Slots.withNotes(list("a", "b") + "\n3. Bel Jan", list("b")))
        // As Google can give it back: a paragraph per line, so a blank line between each.
        val html = list("a", "b", "c").lines().joinToString("") { "<p>$it</p>" }
        assertEquals(list("b") + "\n\nZelf", Slots.withNotes("$html<p>Zelf</p>", list("b")))
    }
}
