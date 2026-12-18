package to.wim.planner.data.model

import to.wim.planner.data.auth.AccountStatus

/** The first-run setup, the same rule as Windows and the website (`windows/src/lib/onboarding.js`). */
object FirstRun {
    /** This account already used Planner: its synced settings hold a project. */
    fun returningUser(settings: PlannerSettings): Boolean = settings.projects.isNotEmpty()

    /**
     * True when the setup can end on its own: Google is connected while still on the first step and
     * the synced settings show a returning user. Halfway through a new setup, it doesn't.
     */
    fun skipSetup(googleConnected: Boolean, stepsTaken: Int, settings: PlannerSettings): Boolean =
        googleConnected && stepsTaken == 0 && returningUser(settings)

    /** The rows of the setup screen ("Planner klaarzetten" / "Welkom terug"), in this order. */
    enum class Item { SETTINGS, GOOGLE, NOTION, CLICKUP, TOGGL, CALENDAR, TASKS, ROUTINES, TIME }

    enum class State { DONE, BUSY, FAILED, EXPIRED }

    /** One row: [count] is the projects (settings) or the accounts (services, only when more than one). */
    data class Row(val item: Item, val state: State, val count: Int? = null)

    /** What a part of the first load came to: not needed (no row), still loading, loaded or failed. */
    enum class Part { NONE, BUSY, DONE, FAILED }

    /**
     * What the setup screen reads. [accounts] holds every account's status per service (Google:
     * the main one first); [calendar], [tasks], [routines] and [time] are the parts of the first load.
     */
    data class Input(
        val projects: Int,
        val google: List<AccountStatus>,
        val notion: List<AccountStatus>,
        val clickup: List<AccountStatus>,
        val toggl: List<AccountStatus>,
        val calendar: Part,
        val tasks: Part,
        val routines: Part,
        val time: Part,
    )

    /**
     * Every row: a service only when it has an account, a part of the load only when a project needs it.
     * An account that has to sign in again is EXPIRED (the row offers the sign-in); it holds nothing up.
     */
    fun rows(input: Input): List<Row> {
        val rows = mutableListOf(Row(Item.SETTINGS, State.DONE, input.projects))
        fun service(item: Item, list: List<AccountStatus>) {
            if (list.isEmpty()) return
            val state = if (list.any { it == AccountStatus.EXPIRED }) State.EXPIRED else State.DONE
            rows += Row(item, state, list.size.takeIf { it > 1 })
        }
        service(Item.GOOGLE, input.google)
        service(Item.NOTION, input.notion)
        service(Item.CLICKUP, input.clickup)
        service(Item.TOGGL, input.toggl)
        fun part(item: Item, part: Part) {
            when (part) {
                Part.NONE -> Unit
                Part.BUSY -> rows += Row(item, State.BUSY)
                Part.DONE -> rows += Row(item, State.DONE)
                Part.FAILED -> rows += Row(item, State.FAILED)
            }
        }
        part(Item.CALENDAR, input.calendar)
        part(Item.TASKS, input.tasks)
        part(Item.ROUTINES, input.routines)
        part(Item.TIME, input.time)
        return rows
    }

    /** Nothing is loading any more: the setup screen can make way for the app. */
    fun finished(rows: List<Row>): Boolean = rows.none { it.state == State.BUSY }

    /** How far along the load is, 0..1, for the progress bar. */
    fun progress(rows: List<Row>): Float = if (rows.isEmpty()) 1f else rows.count { it.state != State.BUSY }.toFloat() / rows.size
}
