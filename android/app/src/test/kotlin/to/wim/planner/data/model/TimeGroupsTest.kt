package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeGroupsTest {
    private val min = Dates.MINUTE
    private val a = Project(id = "a", name = "A", color = "#111111")
    private val b = Project(id = "b", name = "B", color = "#222222")

    private fun e(id: String, project: String, startMin: Long, endMin: Long?) =
        TimeEntry(id, project, id, startMin * min, endMin?.let { it * min })

    @Test
    fun groupsFollowProjectOrderAndKeepEntryOrder() {
        val list = listOf(e("1", "b", 480, 540), e("2", "a", 540, 570), e("3", "b", 600, 615))
        val g = TimeGroups.byProject(list, listOf(a, b), 0)
        assertEquals(listOf("a", "b"), g.map { it.project?.id })
        assertEquals(listOf("1", "3"), g[1].entries.map { it.id })
        assertEquals(listOf(30L, 75L), g.map { it.minutes })
    }

    @Test
    fun entriesWithoutKnownProjectShareTheLastGroup() {
        val list = listOf(e("1", "", 480, 540), e("2", "a", 540, 570), e("3", "gone", 600, 615))
        val g = TimeGroups.byProject(list, listOf(a, b), 0)
        assertEquals(2, g.size)
        assertNull(g[1].project)
        assertEquals(listOf("1", "3"), g[1].entries.map { it.id })
        assertEquals(75L, g[1].minutes)
    }

    @Test
    fun runningEntryCountsUpToNowAndEmptyGivesNoGroups() {
        val g = TimeGroups.byProject(listOf(e("1", "a", 600, null)), listOf(a), 620 * min)
        assertEquals(20L, g[0].minutes)
        assertTrue(TimeGroups.byProject(emptyList(), listOf(a), 0).isEmpty())
    }
}
