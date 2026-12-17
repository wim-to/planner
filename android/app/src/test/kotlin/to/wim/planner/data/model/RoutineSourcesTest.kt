package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineSourcesTest {
    private val shared = RoutinesConf("0", "db", "log", "Routines", "Log", cats = mapOf("Medicatie" to RoutineCat(minutes = 5)))
    private val a = Project("a", "Werk", "#000000")
    private val b = Project("b", "Thuis", "#ffffff", routineCats = listOf("Medicatie"))

    @Test
    fun `without own sources the shared pair splits by category, the first project takes the rest`() {
        val s = PlannerSettings(projects = listOf(a, b), routines = shared)
        val all = RoutineSources.of(s)
        assertEquals(listOf("b" to listOf("Medicatie"), "a" to null), all.map { it.project.id to it.source.cats })
        assertEquals(listOf("db|log"), RoutineSources.pairs(s).map { "${it.db}|${it.log}" })
        assertEquals("b", RoutineSources.projectOf(all, "db|log", "Medicatie")?.id)
        assertEquals("a", RoutineSources.projectOf(all, "db|log", "Planten")?.id)
        assertNull(RoutineSources.projectOf(all, "other|pair", "Planten"))
        assertTrue(RoutineSources.any(s))
    }

    @Test
    fun `the first project holding categories gets the shared pair once`() {
        val first = b.copy(id = "f")
        val all = RoutineSources.of(PlannerSettings(projects = listOf(first, a), routines = shared))
        assertEquals(listOf("f" to null), all.map { it.project.id to it.source.cats })
        assertEquals("f", RoutineSources.projectOf(all, "db|log", "Medicatie")?.id)
    }

    @Test
    fun `only sources with categories - a routine in another category still shows in the first one's project`() {
        val all = RoutineSources.of(PlannerSettings(projects = listOf(b), routines = shared))
        assertEquals("b", RoutineSources.projectOf(all, "db|log", "Planten")?.id)
    }

    @Test
    fun `without projects the shared pair still loads, under no project`() {
        val all = RoutineSources.of(PlannerSettings(routines = shared))
        assertEquals(listOf(""), all.map { it.project.id })
        assertFalse(RoutineSources.any(PlannerSettings()))
    }

    @Test
    fun `own sources replace the shared pair and a project can have several`() {
        val s = PlannerSettings(
            projects = listOf(
                a.copy(routineSources = listOf(RoutineSource("0", "d1", "l1"), RoutineSource("0", "d2", "l2"))),
                b.copy(routineSources = listOf(RoutineSource("0", "d1", "l1", cats = listOf("Medicatie")))),
            ),
            routines = shared,
        )
        val all = RoutineSources.of(s)
        assertEquals(listOf("d1|l1", "d2|l2", "d1|l1"), all.map { it.source.key })
        assertEquals(listOf("d1|l1", "d2|l2"), RoutineSources.pairs(s).map { "${it.db}|${it.log}" })
        // The source that names the category wins over the one taking all.
        assertEquals("b", RoutineSources.projectOf(all, "d1|l1", "Medicatie")?.id)
        assertEquals("a", RoutineSources.projectOf(all, "d1|l1", "Planten")?.id)
    }

    @Test
    fun `adding writes every project's sources out and keeps the shared pair on one of them`() {
        val s = PlannerSettings(projects = listOf(a, b), routines = shared)
        val added = RoutineSources.add(s, "b", RoutineSource("1", "d2", "l2", "Thuis", "Thuislog"))
        assertEquals(listOf(RoutineSource("0", "db", "log", "Routines", "Log")), added.projects[0].routineSources)
        assertEquals(listOf("db|log", "d2|l2"), added.projects[1].routineSources!!.map { it.key })
        assertEquals("db", added.routines?.db)

        // A first source becomes the shared pair (the PC and the server still read it); categories stay.
        val fresh = RoutineSources.add(PlannerSettings(projects = listOf(a), routines = RoutinesConf(cats = shared.cats)), "a", RoutineSource("0", "d9", "l9", "R", "L"))
        assertEquals(RoutinesConf("0", "d9", "l9", "R", "L", shared.cats), fresh.routines)
    }

    @Test
    fun `removing moves the shared pair to a source still there, else clears it`() {
        val s = RoutineSources.add(PlannerSettings(projects = listOf(a, b), routines = shared), "b", RoutineSource("0", "d2", "l2"))
        val moved = RoutineSources.remove(RoutineSources.remove(s, "a", 0), "b", 0)
        assertEquals("d2", moved.routines?.db)
        assertEquals(shared.cats, moved.routines?.cats)
        val gone = RoutineSources.remove(moved, "b", 0)
        assertNull(gone.routines?.db)
        assertEquals(shared.cats, gone.routines?.cats)
        assertFalse(RoutineSources.any(gone))
    }

    @Test
    fun `a source's categories change in place`() {
        val s = RoutineSources.update(PlannerSettings(projects = listOf(a.copy(routineSources = listOf(RoutineSource("0", "d", "l"))))), "a", 0) { it.copy(cats = listOf("X")) }
        assertEquals(listOf("X"), s.projects[0].routineSources!![0].cats)
    }

    @Test
    fun `sources survive the synced settings and keep fields they don't know`() {
        val p = a.copy(routineSources = listOf(RoutineSource("1", "d", "l", "R", "L", cats = listOf("", "Medicatie"))))
        val doc = SettingsCodec.encode(PlannerSettings(projects = listOf(p)))
        val o = doc["projects"]!!.jsonArray[0].jsonObject["routineSources"]!!.jsonArray[0].jsonObject
        val back = SettingsCodec.decode(doc).projects[0].routineSources!!
        assertEquals(listOf(RoutineSource("1", "d", "l", "R", "L", listOf("", "Medicatie"), raw = o)), back)
        // A project that never had its own sources writes no key.
        assertNull(SettingsCodec.encode(PlannerSettings(projects = listOf(a))).let { it["projects"]!!.jsonArray[0].jsonObject["routineSources"] })
        val extra = RoutineSources.decode(JsonObject(o + ("future" to kotlinx.serialization.json.JsonPrimitive(1))))!!
        assertTrue("future" in RoutineSources.encode(extra))
    }

    @Test
    fun `a routine's own project wins over its category`() {
        val r = Routine(id = "x", name = "Pil", category = "Medicatie", projectId = "a")
        assertEquals("a", RoutineEvents.routineProject(r, listOf(a, b))?.id)
        assertEquals("b", RoutineEvents.routineProject(r.copy(projectId = null), listOf(a, b))?.id)
    }

    @Test
    fun `the task template has a title, a status and the two dates, and its source has them chosen`() {
        val n = TaskTemplate.Names("Naam", "Status", "Planning", "Deadline")
        val props = TaskTemplate.props(n)
        assertEquals(listOf("Naam", "Status", "Planning", "Deadline"), props.keys.toList())
        assertEquals(setOf("title"), props["Naam"]!!.jsonObject.keys)
        assertEquals(setOf("status"), props["Status"]!!.jsonObject.keys)
        assertEquals(NotionSource("db1", "Taken", planning = "Planning", deadline = "Deadline", acct = null, manual = true), TaskTemplate.source("db1", "Taken", n, null))
    }

    @Test
    fun `a project's sources move with the arrows`() {
        val s = RoutineSources.add(PlannerSettings(projects = listOf(a, b), routines = shared), "b", RoutineSource("0", "d2", "l2"))
        val before = s.projects[1].routineSources!!.map { it.key }
        val moved = RoutineSources.move(s, "b", 1, 0)
        assertEquals(before.reversed(), moved.projects[1].routineSources!!.map { it.key })
        assertEquals(s.projects[0].routineSources, moved.projects[0].routineSources)
    }
}
