package to.wim.planner.notify

import to.wim.planner.data.model.ReminderKind

/**
 * Which bundle a reminder goes in (Wim, 2026-12-07, issue #175): Android bundles an app's
 * notifications into one stack, so events and tasks ended up together. Each kind gets its own
 * group, with a summary of its own, so the shade keeps them apart.
 */
object NotifyGroups {
    enum class Group(val key: String, val summaryId: Int) {
        EVENTS("planner.events", 0x5ee1),
        BIRTHDAYS("planner.birthdays", 0x5ee2),
        TASKS("planner.tasks", 0x5ee3),
        TIMER("planner.timer_alerts", 0x5ee4),
    }

    fun of(kind: ReminderKind): Group = when (kind) {
        ReminderKind.EVENT -> Group.EVENTS
        ReminderKind.BIRTHDAY -> Group.BIRTHDAYS
        ReminderKind.PLANNING, ReminderKind.OVERDUE, ReminderKind.DEADLINE -> Group.TASKS
        ReminderKind.LONG_RUNNING -> Group.TIMER
    }
}
