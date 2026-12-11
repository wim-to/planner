package to.wim.planner.data.model

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskOrderTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun t(title: String, deadline: String? = null, ps: String? = null) =
        Task(title, SourceKind.NOTION, "https://notion.so/$title", "p1", "notion:db1", title, deadline = deadline, ps = ps)

    @Test
    fun `tasks go by deadline, then planning, then title, without a date last`() {
        val tasks = listOf(
            t("Nothing"),
            t("Planned", ps = "2026-12-10"),
            t("Late", deadline = "2026-12-20"),
            t("A soon", deadline = "2026-12-12"),
            t("B soon", deadline = "2026-12-12", ps = "2026-12-11T15:00:00+01:00"),
            t("C soon", deadline = "2026-12-12", ps = "2026-12-11T09:00:00+01:00"),
        )
        assertEquals(listOf("C soon", "B soon", "A soon", "Late", "Planned", "Nothing"), TaskOrder.sorted(tasks, zone).map { it.title })
    }

    @Test
    fun `a deadline with a time sorts within its day, a whole day at its start`() {
        val tasks = listOf(t("Noon", deadline = "2026-12-12T12:00:00+01:00"), t("Day", deadline = "2026-12-12"))
        assertEquals(listOf("Day", "Noon"), TaskOrder.sorted(tasks, zone).map { it.title })
    }

    @Test
    fun `the tie-breaker goes before the title`() {
        val a = t("A", deadline = "2026-12-12")
        val b = t("B", deadline = "2026-12-12")
        val tie = compareBy<Task> { if (it.title == "B") 0 else 1 }
        assertEquals(listOf("B", "A"), listOf(a, b).sortedWith(TaskOrder.comparator(zone, tie)).map { it.title })
        assertEquals(listOf("A", "B"), TaskOrder.sorted(listOf(b, a), zone).map { it.title })
    }
}
