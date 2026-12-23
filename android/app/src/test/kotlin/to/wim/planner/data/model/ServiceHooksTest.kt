package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.TogglClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class ServiceHooksTest {
    private val endpoint = "https://planner.wim.to/push/hook?s=clickup&t=sub.sig"

    @Test
    fun `targets come from every ClickUp source and Toggl project`() {
        val settings = PlannerSettings(
            projects = listOf(
                Project("a", "A", "#000", sources = listOf(ClickUpSource("list", "11", "L", team = "9", acct = "x"), ClickUpSource("workspace", "9", "W"))),
                Project("b", "B", "#000", toggl = TogglConfig(77, "WS", "workspace", acct = "t")),
                Project("c", "C", "#000", sources = listOf(ClickUpSource("space", "5", "S"))), // no team: skipped
            ),
        )
        assertEquals(
            listOf(ClickUpHookTarget("x", "9", "list", "11"), ClickUpHookTarget(null, "9", "workspace", "9"), TogglHookTarget("t", 77)),
            ServiceHooks.targets(settings),
        )
        // Chosen on the PC: the account's one workspace is where it is.
        assertEquals(setOf<String?>(null), ServiceHooks.withoutTeam(settings))
        assertTrue(ClickUpHookTarget(null, "9", "space", "5") in ServiceHooks.targets(settings) { "9" })
    }

    @Test
    fun `endpoint sits next to the calendar address and carries the token`() {
        assertEquals(
            "https://planner.wim.to/push/hook?s=toggl&t=a.b%2Bc",
            ServiceHooks.endpoint("https://planner.wim.to/push/calendar", "a.b+c", ServiceHooks.TOGGL),
        )
    }

    @Test
    fun `clickup plan makes missing hooks, switches suspended ones on and removes our leftovers`() {
        val list = ClickUpHookTarget(null, "9", "list", "11")
        val space = ClickUpHookTarget(null, "9", "space", "5")
        val have = listOf(
            CuHook("h1", endpoint, listId = "11", active = false),
            CuHook("h2", endpoint, folderId = "3"),
            CuHook("other", "https://example.com/hook", spaceId = "5"),
        )
        val plan = ServiceHooks.clickupPlan(listOf(list, space), have, endpoint)
        assertEquals(listOf(space), plan.create)
        assertEquals(listOf("h1"), plan.reactivate.map { it.id })
        assertEquals(listOf("h2"), plan.delete.map { it.id })
    }

    @Test
    fun `clickup location matches the source level`() {
        assertEquals("folder_id" to "3", ServiceHooks.location(ClickUpHookTarget(null, "9", "folder", "3")))
        assertNull(ServiceHooks.location(ClickUpHookTarget(null, "9", "workspace", "9")))
    }

    @Test
    fun `toggl plan makes one hook, enables and validates it, removes doubles`() {
        val url = "https://planner.wim.to/push/hook?s=toggl&t=x"
        assertTrue(ServiceHooks.togglPlan(listOf(TogglHook(1, "https://other", true, true)), url).create)
        val plan = ServiceHooks.togglPlan(listOf(TogglHook(1, url, false, false), TogglHook(2, url, true, true)), url)
        assertFalse(plan.create)
        assertEquals(1L, plan.enable?.id)
        assertEquals(1L, plan.validate?.id)
        assertEquals(listOf(2L), plan.delete.map { it.id })
    }

    @Test
    fun `signature changes with the targets and the token`() {
        val t = listOf(TogglHookTarget(null, 1))
        assertEquals(ServiceHooks.signature(t, "a"), ServiceHooks.signature(t, "a"))
        assertNotEquals(ServiceHooks.signature(t, "a"), ServiceHooks.signature(t, "b"))
        assertNotEquals(ServiceHooks.signature(t, "a"), ServiceHooks.signature(emptyList(), "a"))
    }

    @Test
    fun `clickup and toggl hooks are read and written in their formats`() {
        val hook = ClickUpClient.parseHook(PlannerJson.decodeFromString(JsonObject.serializer(), """{"id":"h","endpoint":"e","list_id":11,"health":{"status":"suspended","fail_count":100}}"""))
        assertEquals(CuHook("h", "e", listId = "11", active = false), hook)
        val body = ClickUpClient.hookBody("e", "list_id" to "11")
        assertEquals("11", body["list_id"]?.jsonPrimitive?.content)
        assertTrue(body["events"]!!.jsonArray.size == ServiceHooks.CLICKUP_EVENTS.size)

        val t = TogglClient.parseHook(PlannerJson.decodeFromString(JsonObject.serializer(), """{"subscription_id":4,"url_callback":"u","enabled":true,"validated_at":null}"""))
        assertEquals(TogglHook(4, "u", enabled = true, validated = false), t)
        val tb = TogglClient.hookBody("u", enabled = true)
        assertEquals(3, tb["event_filters"]!!.jsonArray.size)
        assertEquals("Planner", tb["description"]?.jsonPrimitive?.content)
    }
}
