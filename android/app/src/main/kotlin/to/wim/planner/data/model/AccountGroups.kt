package to.wim.planner.data.model

/**
 * Several accounts per connection (spec section 3, "Connections"): which Google account a calendar
 * belongs to, and the grouping of pickers and calendar lists per account. Plain, so it is unit
 * tested.
 */
object AccountGroups {
    /** The main Google account's id (as [to.wim.planner.data.auth.Accounts.MAIN]). */
    const val MAIN = "main"

    /**
     * Each Google account's calendarList, the main account first: a calendar belongs to the first
     * account that lists it (and is read and written with that account), in that order.
     */
    fun mergeCalendars(lists: List<Pair<String, List<CalendarInfo>>>): List<CalendarInfo> {
        val seen = HashSet<String>()
        val all = lists.flatMap { (_, calendars) -> calendars }
        return lists.flatMap { (acct, calendars) -> calendars.filter { seen.add(it.id) }.map { it.copy(acct = acct) } }.map { c ->
            // A calendar in several accounts: Google keeps its colour per account; the owner's is the one people change.
            val colorFrom = all.filter { it.id == c.id }.minByOrNull(::colorRank)
            if (colorFrom != null && colorFrom.color != null) c.copy(color = colorFrom.color) else c
        }
    }

    /** Which listing of a calendar gives its colour: its own account's (primary), then an owner's, then the first. */
    private fun colorRank(c: CalendarInfo) = when {
        c.primary -> 0
        c.accessRole == "owner" -> 1
        else -> 2
    }

    /**
     * [items] grouped per account in the order of [order] (the connected accounts); items of an
     * account that is not in [order] come last, in a group of their own. Empty groups are left out.
     */
    fun <T> group(items: List<T>, order: List<String>, acctOf: (T) -> String): List<Pair<String, List<T>>> {
        val byAcct = items.groupBy(acctOf)
        val known = order.mapNotNull { a -> byAcct[a]?.let { a to it } }
        val rest = byAcct.filterKeys { it !in order }.toList()
        return known + rest
    }
}
