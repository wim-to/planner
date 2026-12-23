package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSettingsTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private val doc = """{"projects":[{"id":"p1","name":"A","color":"#039BE5",
        "sources":[{"type":"notion","db":"d1","title":"T","acct":"a0123456789","future":1},
                   {"type":"clickup","level":"list","id":"l1","title":"L"},
                   {"type":"gtasks","id":"g1","title":"G","acct":"a9876543210"},
                   {"type":"notion","db":"d2","title":"U","acct":"not an id"}],
        "time":{"db":"t1","title":"Uren","date":"Datum","acct":"a0123456789"},
        "toggl":{"workspaceId":5,"workspaceName":"W","scope":"workspace","acct":"abcdefghij0"}}]}"""

    @Test
    fun `the account of every source, time database and Toggl setup is read`() {
        val p = SettingsCodec.decode(json(doc)).projects.single()
        assertEquals(listOf("a0123456789", null, "a9876543210", null), p.sources.map { it.acct })
        assertEquals("a0123456789", p.time!!.acct)
        assertEquals("abcdefghij0", p.toggl!!.acct)
    }

    @Test
    fun `the account is written back and unknown keys are kept`() {
        val s = SettingsCodec.decode(json(doc))
        val out = SettingsCodec.encode(s).toString()
        assertTrue(out.contains("\"acct\":\"a0123456789\""))
        assertTrue(out.contains("\"future\":1"))
        val again = SettingsCodec.decode(SettingsCodec.encode(s))
        assertEquals(s.projects.single().sources.map { it.acct }, again.projects.single().sources.map { it.acct })
        assertEquals("abcdefghij0", again.projects.single().toggl!!.acct)

        // Back to account "0": the key is left out.
        val p = s.projects.single()
        val first = p.copy(toggl = p.toggl!!.copy(acct = null))
        val written = SettingsCodec.encode(s.copy(projects = listOf(first))).toString()
        assertFalse(written.contains("abcdefghij0"))
    }
}

class AccountGroupsTest {
    @Test
    fun `a calendar belongs to the first account that lists it, main first`() {
        val main = listOf(CalendarInfo("me@x.nl", "Ik"), CalendarInfo("shared", "Gedeeld"))
        val extra = listOf(CalendarInfo("work@x.nl", "Werk"), CalendarInfo("shared", "Gedeeld"))
        val out = AccountGroups.mergeCalendars(listOf("main" to main, "a0123456789" to extra))
        assertEquals(listOf("me@x.nl", "shared", "work@x.nl"), out.map { it.id })
        assertEquals(listOf("main", "main", "a0123456789"), out.map { it.acct })
    }

    @Test
    fun `a calendar in several accounts takes its colour from the account that owns it`() {
        val main = listOf(CalendarInfo("me@x.nl", "Ik", color = "#111111", accessRole = "owner", primary = true), CalendarInfo("home@x.nl", "Thuis", color = "#222222"))
        val extra = listOf(CalendarInfo("home@x.nl", "Thuis", color = "#333333", accessRole = "owner", primary = true), CalendarInfo("me@x.nl", "Ik", color = "#444444"))
        val out = AccountGroups.mergeCalendars(listOf("main" to main, "a0123456789" to extra))
        assertEquals(listOf("#111111", "#333333"), out.map { it.color })
        assertEquals(listOf("main", "a0123456789"), out.map { it.acct })
    }

    @Test
    fun `a calendar shared with several accounts goes with its owner, in its first place`() {
        val main = listOf(CalendarInfo("me@x.nl", "Ik", accessRole = "owner", primary = true), CalendarInfo("team@x.nl", "Team", accessRole = "reader"))
        val extra = listOf(CalendarInfo("work@y.nl", "Werk", accessRole = "owner", primary = true), CalendarInfo("team@x.nl", "Team", accessRole = "owner"))
        val out = AccountGroups.mergeCalendars(listOf("main" to main, "a0123456789" to extra))
        assertEquals(listOf("me@x.nl", "team@x.nl", "work@y.nl"), out.map { it.id })
        val team = out.single { it.id == "team@x.nl" }
        assertEquals("a0123456789", team.acct)
        assertEquals("owner", team.accessRole)
    }

    @Test
    fun `a calendar both accounts may manage goes with the account Google names as its owner`() {
        // Shared with "make changes and manage sharing": both listings have owner access; the
        // calendar list gives the real owner as dataOwner.
        val main = listOf(
            CalendarInfo("me@work.be", "Ik", accessRole = "owner", primary = true),
            CalendarInfo("savoie@group", "Savoie", color = "#111111", accessRole = "owner", dataOwner = "Me@Gmail.com"),
            CalendarInfo("team@group", "Team", accessRole = "owner", dataOwner = "me@work.be"),
        )
        val extra = listOf(
            CalendarInfo("me@gmail.com", "Ik", accessRole = "owner", primary = true),
            CalendarInfo("savoie@group", "Savoie", color = "#222222", accessRole = "owner", dataOwner = "me@gmail.com"),
            CalendarInfo("team@group", "Team", accessRole = "owner", dataOwner = "me@work.be"),
        )
        val out = AccountGroups.mergeCalendars(listOf("main" to main, "a1" to extra))
        val savoie = out.single { it.id == "savoie@group" }
        assertEquals("a1", savoie.acct)
        assertEquals("#222222", savoie.color)
        assertEquals(listOf("me@work.be", "savoie@group", "team@group"), out.take(3).map { it.id })
        assertEquals("main", out.single { it.id == "team@group" }.acct)
    }

    @Test
    fun `items are grouped in the order of the accounts, unknown ones last`() {
        val items = listOf("x" to "b", "y" to "gone", "z" to "a", "w" to "b")
        val out = AccountGroups.group(items, listOf("a", "b", "c")) { it.second }
        assertEquals(listOf("a", "b", "gone"), out.map { it.first })
        assertEquals(listOf("x", "w"), out[1].second.map { it.first })
    }
}

class TogglEditTest {
    private val start = 1_764_403_200_000L // 2025-11-29T08:00:00Z

    @Test
    fun `a stopped entry is sent in UTC with whole seconds and its duration`() {
        val body = Toggl.editBody(TogglEdit("  Bouwen ", 10, start + 400, start + 5_400_999), running = false)
        assertEquals("\"Bouwen\"", body["description"].toString())
        assertEquals("10", body["project_id"].toString())
        assertEquals("\"2025-11-29T08:00:00Z\"", body["start"].toString())
        assertEquals("\"2025-11-29T09:30:00Z\"", body["stop"].toString())
        assertEquals("5400", body["duration"].toString())
    }

    @Test
    fun `an edit sends only what changed, so what changed in Toggl meanwhile stays`() {
        val was = TogglEdit("Mail", 3, start, start + 3_600_000, null, true)
        assertEquals(emptySet<String>(), Toggl.editBody(was, false, was).keys)
        assertEquals(setOf("description"), Toggl.editBody(was.copy(description = "Post"), false, was).keys)
        assertEquals(setOf("project_id", "task_id"), Toggl.editBody(was.copy(projectId = 4, taskId = 7), false, was).keys)
        assertEquals(setOf("start", "stop", "duration"), Toggl.editBody(was.copy(stop = start + 1_800_000), false, was).keys)
        assertEquals(setOf("description"), Toggl.editBody(was.copy(description = "Post"), true, was).keys)
        assertEquals(setOf("start"), Toggl.editBody(was.copy(start = start - 60_000), true, was).keys)
    }

    @Test
    fun `a running entry keeps running and no project is null`() {
        val body = Toggl.editBody(TogglEdit("x", null, start, start + 60_000), running = true)
        // Not named: it may have been stopped elsewhere since it was loaded.
        assertFalse("stop" in body)
        assertFalse("duration" in body)
        assertEquals("null", body["project_id"].toString())
        assertEquals("null", Toggl.editBody(TogglEdit("x", 0, start, start + 1000), false)["project_id"].toString())
    }

    @Test
    fun `a stopped entry needs an end after its start`() {
        assertTrue(Toggl.validEdit(TogglEdit("", null, start, start + 1000), false))
        assertFalse(Toggl.validEdit(TogglEdit("", null, start, start), false))
        assertFalse(Toggl.validEdit(TogglEdit("", null, start, null), false))
        assertTrue(Toggl.validEdit(TogglEdit("", null, start, null), true))
    }

    @Test
    fun `the answer replaces the entry and a deleted one is removed`() {
        val a = TogglRawEntry(1, 5, null, "a", start, start + 1000, false)
        val b = TogglRawEntry(2, 5, null, "b", start, start + 1000, false)
        val b2 = b.copy(description = "b2")
        assertEquals(listOf(a, b2), Toggl.replace(listOf(a, b), b2))
        assertEquals(listOf(a), Toggl.remove(listOf(a, b), 2))
        assertEquals(7L, Toggl.togglId("toggl:7"))
        assertNull(Toggl.togglId("notion:7"))
    }

    @Test
    fun `entries match only the Toggl account of the project and each account is asked once`() {
        val p1 = Project("p1", "A", "#039BE5", toggl = TogglConfig(5, "W", TogglConfig.WORKSPACE))
        val p2 = Project("p2", "B", "#039BE5", toggl = TogglConfig(5, "W", TogglConfig.WORKSPACE, acct = "a0123456789"))
        val raw = listOf(
            TogglRawEntry(1, 5, null, "first", start, start + 1000, false),
            TogglRawEntry(2, 5, 9, "second", start + 1, start + 1000, false, acct = "a0123456789"),
        )
        val out = Toggl.entries(raw, listOf(p1, p2), emptyMap())
        assertEquals(listOf("p1", "p2"), out.map { it.projectId })
        assertEquals("a0123456789", out[1].togglAcct)
        assertEquals(9L, out[1].togglProjectId)
        assertEquals(5L, out[1].togglWorkspaceId)
        assertEquals(listOf("0", "a0123456789"), Toggl.accounts(listOf(p1, p2, p1)))
        assertEquals("0", Toggl.accountOf(listOf(p1, p2), 5))
        assertEquals("0", Toggl.accountOf(listOf(p1, p2), 6))
    }

    @Test
    fun `an edit's answer is read with the account it was made with`() {
        val o = PlannerJson.parseToJsonElement(
            """{"id":7,"workspace_id":5,"project_id":10,"description":"x","start":"2025-11-29T08:00:00Z","stop":"2025-11-29T09:00:00Z","duration":3600}""",
        ).jsonObject
        assertEquals("a0123456789", Toggl.parseEntry(o, "a0123456789")!!.acct)
    }
}
