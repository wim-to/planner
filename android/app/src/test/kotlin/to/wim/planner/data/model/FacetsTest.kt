package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Property filters of Taken and Tijd: the same cases as Windows' facets.test.js. */
class FacetsTest {
    private fun task(id: String, kind: SourceKind, projectId: String = "p", status: String? = null, priority: String? = null, tags: List<String> = emptyList(), people: List<Person> = emptyList(), deadline: String? = null, ps: String? = null, title: String = "T", propFacets: List<Facet> = emptyList()) =
        Task(id = id, kind = kind, url = "", projectId = projectId, sourceKey = "k", title = title, status = status, priority = priority, tags = tags, people = people, deadline = deadline, ps = ps, propFacets = propFacets)

    private fun f(vararg pairs: Pair<String, String>) = pairs.map { Facet(it.first, it.second) }

    @Test
    fun `facets of Notion, ClickUp and Google Tasks tasks`() {
        val props = PlannerJson.parseToJsonElement(
            """{"Naam":{"type":"title","title":[]},"Status":{"type":"status","status":{"name":"Bezig"}},"Type":{"type":"select","select":{"name":"Bug"}},
              "Labels":{"type":"multi_select","multi_select":[{"name":"A"},{"name":"B"}]},"Wie":{"type":"people","people":[{"name":"Wim"}]},"Dringend":{"type":"checkbox","checkbox":true}}""",
        ).jsonObject
        val notion = task("n", SourceKind.NOTION, propFacets = Facets.notionFacets(props))
        assertEquals(
            f("src" to "notion", "status" to "Bezig", "prop:Type" to "Bug", "prop:Labels" to "A", "prop:Labels" to "B", "prop:Wie" to "Wim", "prop:Dringend" to "yes"),
            Facets.taskFacets(notion),
        )
        val cu = task("cu:1", SourceKind.CLICKUP, status = "open", priority = "high", tags = listOf("x"), people = listOf(Person("1", "an")))
        assertEquals(f("src" to "clickup", "status" to "open", "priority" to "high", "tags" to "x", "assignee" to "an"), Facets.taskFacets(cu))
        assertEquals(f("src" to "gtasks"), Facets.taskFacets(task("gtasks:1", SourceKind.GTASKS)))
    }

    @Test
    fun `complete tasks show only when the status filter picks their status`() {
        val gt = task("gtasks:1", SourceKind.GTASKS).copy(statusGroup = "complete")
        assertEquals(f("src" to "gtasks", "status" to Facets.DONE_VALUE), Facets.taskFacets(gt))
        assertFalse(Facets.doneChosen(gt, emptyMap()))
        assertFalse(Facets.doneChosen(gt, mapOf("src" to listOf("gtasks"))))
        assertTrue(Facets.doneChosen(gt, mapOf("status" to listOf(Facets.DONE_VALUE))))
        val cu = task("cu:1", SourceKind.CLICKUP, status = "closed").copy(statusGroup = "closed")
        assertTrue(Facets.doneChosen(cu, mapOf("status" to listOf("closed"))))
        assertFalse(Facets.doneChosen(cu, mapOf("status" to listOf("open"))))
    }

    @Test
    fun `a Notion time entry filters on its page properties too`() {
        val e = TimeEntry("abc", "p", "", 0, facets = f("prop:Soort" to "Overleg", "prop:Factureerbaar" to "yes"))
        assertEquals(f("src" to "notion", "prop:Soort" to "Overleg", "prop:Factureerbaar" to "yes"), Facets.entryFacets(e))
        assertTrue(Facets.passes(e, mapOf("prop:Soort" to listOf("Overleg"))) { Facets.entryFacets(it) })
    }

    @Test
    fun `notion facets leave out the properties asked to skip`() {
        val props = PlannerJson.parseToJsonElement(
            """{"Status":{"type":"status","status":{"name":"Gestopt"}},"Soort":{"type":"select","select":{"name":"Overleg"}}}""",
        ).jsonObject
        assertEquals(f("prop:Soort" to "Overleg"), Facets.notionFacets(props, listOf("Status")))
    }

    @Test
    fun `facets of time entries, Toggl tags billable and project, Notion extra fields without ids`() {
        val toggl = TimeEntry("toggl:5", "p", "", 0, readOnly = true, tags = listOf("klant"), billable = true, togglProjectName = "Site")
        assertEquals(f("src" to "toggl", "tags" to "klant", "billable" to "yes", "prop:Toggl" to "Site"), Facets.entryFacets(toggl))
        val types = mapOf("Soort" to "select", "Opdracht" to "relation", "Fact" to "checkbox", "Tags" to "multi_select", "Uren" to "number")
        val notion = TimeEntry(
            "abc", "p", "", 0,
            extraValues = linkedMapOf("Soort" to "Overleg", "Opdracht" to "0d5b0a6e-8a3c-4e0f-9b1c-2a3b4c5d6e7f", "Fact" to "true", "Tags" to "a", "Uren" to "3"),
        )
        assertEquals(f("src" to "notion", "prop:Soort" to "Overleg", "prop:Fact" to "yes", "prop:Tags" to "a"), Facets.entryFacets(notion, { _, n -> types[n] }))
    }

    @Test
    fun `choices list facets with two or more values, and a filter keeps matching items`() {
        val items = listOf(
            task("cu:1", SourceKind.CLICKUP, status = "open", priority = "high"),
            task("cu:2", SourceKind.CLICKUP, status = "done", priority = "high"),
            task("gtasks:1", SourceKind.GTASKS),
        )
        val choices = Facets.choices(items, Facets::taskFacets)
        assertEquals(listOf("src", "status"), choices.map { it.id })
        assertEquals(listOf("clickup" to 2, "gtasks" to 1), choices[0].values)
        // A chosen facet stays even when only one value is left.
        assertEquals(listOf("src", "status", "priority"), Facets.choices(items, Facets::taskFacets, mapOf("priority" to listOf("high"))).map { it.id })
        assertTrue(Facets.passes(items[0], mapOf("status" to listOf("open")), Facets::taskFacets))
        assertEquals(false, Facets.passes(items[1], mapOf("status" to listOf("open")), Facets::taskFacets))
        assertEquals(false, Facets.passes(items[2], mapOf("status" to listOf("open"), "src" to listOf("gtasks")), Facets::taskFacets))
        assertTrue(Facets.passes(items[2], emptyMap(), Facets::taskFacets))
        assertEquals(false, TaskGrouping.inPanel(items[1], emptySet(), mapOf("status" to listOf("open"))))
    }

    @Test
    fun `the stored filter is cleaned, and values switch on and off`() {
        assertEquals(mapOf("a" to listOf("x")), Facets.normalize(PlannerJson.parseToJsonElement("""{"a":["x",1],"b":[],"c":"y"}""")))
        assertEquals(emptyMap<String, List<String>>(), Facets.normalize(null))
        assertEquals(emptyMap<String, List<String>>(), Facets.decode("not json"))
        val on = Facets.toggle(emptyMap(), "status", "open", true)
        assertEquals(mapOf("status" to listOf("open")), on)
        assertTrue(Facets.on(on))
        assertEquals(on, Facets.decode(Facets.encode(on)))
        assertEquals(emptyMap<String, List<String>>(), Facets.toggle(on, "status", "open", false))
        assertEquals(null, Facets.encode(emptyMap()))
    }

    @Test
    fun `tasks by project, in time order, undated last`() {
        val projects = listOf(Project("a", "A", "#000000"), Project("b", "B", "#000000"))
        val tasks = listOf(
            task("1", SourceKind.NOTION, projectId = "a", title = "Z"),
            task("2", SourceKind.NOTION, projectId = "a", title = "Y", deadline = "2026-12-10"),
            task("3", SourceKind.NOTION, projectId = "a", title = "X", ps = "2026-12-05T09:00:00.000Z"),
            task("4", SourceKind.NOTION, projectId = "gone", title = "W"),
        )
        val g = Facets.tasksByProject(tasks, projects)
        assertEquals(listOf("a", null), g.map { it.projectId })
        assertEquals(listOf("3", "2", "1"), g[0].tasks.map { it.id })
    }

    @Test
    fun `a time entry filters on the status and properties of the Notion task it is logged on`() {
        val t = task("aaaa-bbbb", SourceKind.NOTION, propFacets = f("status" to "Klaar", "prop:Prioriteit" to "Hoog"))
        val linked = Facets.linkedMap(listOf(t), mapOf(Facets.pageKey("cccc-dddd") to f("status" to "Bezig")))
        val e1 = TimeEntry("e1", "p", "", 0, taskIds = listOf("AAAAbbbb"), facets = f("prop:Soort" to "Overleg"))
        val e2 = TimeEntry("e2", "p", "", 0, taskIds = listOf("ccccdddd"))
        val e3 = TimeEntry("e3", "p", "", 0, taskIds = listOf("eeee"))
        assertEquals(f("src" to "notion", "prop:Soort" to "Overleg", "status" to "Klaar", "prop:Prioriteit" to "Hoog"), Facets.entryFacets(e1, linked = linked))
        assertTrue(Facets.passes(e1, mapOf("status" to listOf("Klaar"))) { Facets.entryFacets(it, linked = linked) })
        assertFalse(Facets.passes(e2, mapOf("status" to listOf("Klaar"))) { Facets.entryFacets(it, linked = linked) })
        assertTrue(Facets.passes(e2, mapOf("status" to listOf("Bezig"))) { Facets.entryFacets(it, linked = linked) })
        assertEquals(f("src" to "notion"), Facets.entryFacets(e3, linked = linked))
        val toggl = TimeEntry("toggl:5", "p", "", 0, readOnly = true, taskIds = listOf("x"))
        assertEquals(listOf("eeee"), Facets.missingLinked(listOf(e1, e2, e3, toggl), linked))
    }

    @Test
    fun `a Notion relation is a filter on the related pages, by key`() {
        val props = PlannerJson.parseToJsonElement(
            """{"Klant":{"type":"relation","relation":[{"id":"AAAA-bbbb"},{"id":"cccc"}]},"Leeg":{"type":"relation","relation":[]}}""",
        ).jsonObject
        assertEquals(f("rel:Klant" to "aaaabbbb", "rel:Klant" to "cccc"), Facets.notionFacets(props))
        val t = task("t1", SourceKind.NOTION, propFacets = Facets.notionFacets(props))
        val keys = Facets.relationKeys(listOf(t), Facets::taskFacets) { "2" }
        assertEquals(mapOf<String, String?>("aaaabbbb" to "2", "cccc" to "2"), keys)
        assertTrue(Facets.passes(t, mapOf("rel:Klant" to listOf("cccc")), Facets::taskFacets))
        assertFalse(Facets.passes(t, mapOf("rel:Klant" to listOf("zzzz")), Facets::taskFacets))
    }

    @Test
    fun `relation values are sorted by the page title, unnamed ones as an ellipsis`() {
        val a = task("a", SourceKind.NOTION, propFacets = f("rel:Klant" to "k1", "prop:Type" to "Z"))
        val b = task("b", SourceKind.NOTION, propFacets = f("rel:Klant" to "k2", "prop:Type" to "A"))
        val choices = Facets.choices(listOf(a, b), Facets::taskFacets)
        val sorted = Facets.sortRelations(choices, mapOf("k1" to "Zeta", "k2" to "alfa"))
        assertEquals(listOf("k2", "k1"), sorted.first { it.id == "rel:Klant" }.values.map { it.first })
        // Other facets stay as they were.
        assertEquals(choices.first { it.id == "prop:Type" }, sorted.first { it.id == "prop:Type" })
    }

    @Test
    fun `only the titles not known or asked yet are read, at most 60`() {
        val keys = (1..70).associate { "k$it" to "1" as String? }
        assertEquals(60, Facets.missingTitles(keys, emptySet(), emptySet()).size)
        assertEquals(mapOf<String, String?>("k3" to "1"), Facets.missingTitles(mapOf("k1" to "1", "k2" to "1", "k3" to "1"), setOf("k1"), setOf("k2")))
    }

    @Test
    fun `a page title is the plain text of its title property`() {
        val page = PlannerJson.parseToJsonElement(
            """{"properties":{"Tags":{"type":"multi_select","multi_select":[]},"Naam":{"type":"title","title":[{"plain_text":"Klant "},{"plain_text":"A"}]}}}""",
        ).jsonObject
        assertEquals("Klant A", NotionProps.pageTitle(page))
        assertEquals("", NotionProps.pageTitle(null))
    }
}
