package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * The one-time move of routine categories into projects, named after the numbered points of
 * docs/redesign/step3.md section 2 (the same cases as Windows/web lib/routineMove.test.js).
 */
class RoutineMoveTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun settings(text: String) = SettingsCodec.decode(PlannerJson.parseToJsonElement(text).jsonObject)

    private val before = settings(
        """{
          "projects":[{"id":"p1","name":"Gezondheid","color":"#E67C73"}],
          "routines":{"acct":"1","db":"d","log":"l","cats":{
            "":{"cal":"def@x"},
            "gezondheid ":{"cal":"g@x","minutes":30},
            "Planten":{"cal":"p@x","free":true,"color":"#00ff00","minutes":10},
            "Medicatie":{"color":"#zzz","minutes":999}
          }},
          "routineCatOrder":["Planten","Medicatie"],
          "notify":{"routinesMuted":["Medicatie"]}
        }""",
    )

    private fun routine(id: String, project: String = "") = Routine(id = id, name = "R $id", project = project)

    @Test fun `point 1 - every category once, in the category order, then by name`() {
        val names = RoutineMove.categoryNames(before, listOf(routine("a", "Boeken"), routine("b", "planten"), routine("c")))
        assertEquals(listOf("Planten", "Medicatie", "Boeken", "gezondheid"), names)
    }

    @Test fun `point 1 - an existing project only gets the length, a new one takes the category's parts`() {
        val out = RoutineMove.projects(before, listOf(routine("a", "Boeken")))
        assertEquals(listOf("p1", "r-planten", "r-medicatie", "r-boeken"), out.map { it.id })
        // Gezondheid keeps everything and only gets the category's length.
        assertEquals(before.projects[0].copy(routineMinutes = 30), out[0])
        val plants = out[1]
        assertEquals("Planten", plants.name)
        assertEquals("#33B679", plants.color)
        assertEquals("p@x", plants.slotCal)
        assertTrue(plants.slotFree)
        assertEquals(10, plants.routineMinutes)
        assertTrue(plants.sources.isEmpty())
        assertNull(plants.time)
        assertTrue(plants.notify)
        // Muted before: notifications off. No valid colour: the next free one; the length kept to 240.
        val meds = out[2]
        assertFalse(meds.notify)
        assertEquals(SettingsCodec.nextProjectColor(listOf("#E67C73", "#33B679")), meds.color)
        assertEquals(240, meds.routineMinutes)
        assertNull(out[3].slotCal)
    }

    @Test fun `point 1 - the same id on every device, and nothing changes the second time`() {
        assertEquals("r-mijn-planten-2", RoutineMove.projectId("  Mijn Planten 2! "))
        // The PC's cases: accents dropped, nothing left is "x".
        assertEquals("een-twee", RoutineMove.slug(" Één & twee! "))
        assertEquals("x", RoutineMove.slug("***"))
        assertEquals("r-ecole", RoutineMove.projectId("École"))
        val once = before.copy(projects = RoutineMove.projects(before, emptyList()))
        assertSame(once.projects, RoutineMove.projects(once, emptyList()))
        // A project with the id taken by another name gets "-2".
        val taken = before.copy(projects = before.projects + Project("r-planten", "Iets anders", "#039BE5"))
        assertEquals("r-planten-2", RoutineMove.projects(taken, emptyList()).first { it.name == "Planten" }.id)
    }

    @Test fun `point 2 - routines without a category are asked about`() {
        val list = listOf(routine("a", "Planten"), routine("b"), routine("c", " "))
        assertEquals(listOf("b", "c"), RoutineMove.withoutProject(list).map { it.id })
    }

    @Test fun `point 3 - Categorie in any language becomes Project in the database's language`() {
        assertEquals(RoutineMove.Rename("Categorie", "Project"), RoutineMove.columnRename(listOf("Naam" to "title", "Categorie" to "select"), RoutineNames.NL))
        assertEquals(RoutineMove.Rename("Kategorie", "Projekt"), RoutineMove.columnRename(listOf("Kategorie" to "select"), RoutineNames.VOCABS.getValue("de")))
        // Nothing to rename: no column, the wrong type, or Project is there already.
        assertNull(RoutineMove.columnRename(listOf("Naam" to "title"), RoutineNames.NL))
        assertNull(RoutineMove.columnRename(listOf("Categorie" to "rich_text"), RoutineNames.NL))
        assertNull(RoutineMove.columnRename(listOf("Categorie" to "select", "Project" to "select"), RoutineNames.NL))
    }

    @Test fun `point 4 - single moments from today on become pages Ingepland, unless one holds them, every event goes`() {
        val today = LocalDate.of(2026, 12, 15)
        fun ms(day: Int, h: Int) = Dates.at(LocalDate.of(2026, 12, day), h * 60, zone)
        val events = listOf(
            RoutineMove.FoundEvent("g@x", "e1", "aaaa-bbbb", ms(15, 8), ms(15, 9), false),
            RoutineMove.FoundEvent("g@x", "e1", "aaaa-bbbb", ms(15, 8), ms(15, 9), false),
            RoutineMove.FoundEvent("g@x", "e2", "aaaa-bbbb", ms(14, 8), ms(14, 9), false),
            RoutineMove.FoundEvent("g@x", "e3", "cccc", ms(17, 0), ms(18, 0), true, startDate = "2026-12-17"),
            RoutineMove.FoundEvent("g@x", "e4", "cccc", ms(16, 10), ms(16, 11), false),
            RoutineMove.FoundEvent("g@x", "s1", "cccc", ms(1, 8), ms(1, 9), false, series = true),
        )
        // A page Ingepland already holds Wednesday 10:00; a page done at that moment doesn't count.
        val logs = listOf(RoutineLog("p1", "cccc", "2026-12-16", "10:00", "planned"), RoutineLog("p2", "aaaabbbb", "2026-12-15", "08:00", "done"))
        val pages = RoutineMove.pagesFromEvents(events, logs, today, zone)
        assertEquals(
            listOf(
                RoutineLog("", "aaaabbbb", "2026-12-15", "08:00", "planned", 1, minutes = 60),
                RoutineLog("", "cccc", "2026-12-17", null, "planned", 1),
            ),
            pages,
        )
        assertEquals(listOf("g@x" to "e1", "g@x" to "e2", "g@x" to "e3", "g@x" to "e4", "g@x" to "s1"), RoutineMove.toDelete(events))
        // Run again with those pages made: nothing more.
        assertEquals(emptyList<RoutineLog>(), RoutineMove.pagesFromEvents(events, logs + pages, today, zone))
        assertEquals(setOf("def@x", "g@x", "p@x"), RoutineMove.eventCalendars(before))
    }

    @Test fun `point 5 - colours snapped, the old keys gone, v 2`() {
        val s = before.copy(
            projects = before.projects + Project("x", "X", "#123456"),
            cal = mapOf("c" to CalendarPref(color = "#4285f4"), "d" to CalendarPref(color = "#010203")),
        )
        assertTrue(RoutineMove.pending(s))
        val done = RoutineMove.finish(s)
        assertFalse(RoutineMove.pending(done))
        assertEquals(listOf("#E67C73", GoogleColors.snap("#123456")), done.projects.map { it.color })
        assertEquals("#4285F4", done.cal.getValue("c").color)
        assertTrue(done.cal.getValue("d").color in SettingsCodec.CALENDAR_COLORS.map { it.color })
        val doc = SettingsCodec.encode(done)
        assertEquals(2, doc.i("v"))
        assertNull(doc["routineCatOrder"])
        assertNull((doc["routines"] as JsonObject)["cats"])
        assertNull((doc["notify"] as JsonObject)["routinesMuted"])
        // Read back: the move is done.
        assertTrue(SettingsCodec.decode(doc).routinesMoved)
    }

    @Test fun `a project's routine length is 5 to 240 minutes`() {
        assertEquals(5, RoutineMove.clampMinutes(1))
        assertEquals(240, RoutineMove.clampMinutes(600))
        assertEquals(45, RoutineMove.clampMinutes(45))
        assertNull(RoutineMove.clampMinutes(0))
        assertNull(RoutineMove.clampMinutes(null))
        val s = settings("""{"projects":[{"id":"p","name":"P","color":"#039BE5","routineMinutes":3}]}""")
        assertEquals(5, s.projects.single().routineMinutes)
    }

    @Test fun `colours snap to Google's, in Google's spelling, and no colour stays as it is`() {
        assertEquals("#E67C73", GoogleColors.snap("#e67c73"))
        assertEquals("#D50000", GoogleColors.snap("#ff0000"))
        assertEquals("#4285F4", GoogleColors.snap("#4285f4", calendar = true))
        assertNull(GoogleColors.snap("nope"))
        val s = before.copy(projects = before.projects + Project("x", "X", "nope"))
        assertEquals("nope", RoutineMove.finish(s).projects.last().color)
    }
}
