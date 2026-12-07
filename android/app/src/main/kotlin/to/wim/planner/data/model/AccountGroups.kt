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
     * Each Google account's calendarList, the main account first, in the order a calendar first
     * shows up. A calendar in several accounts belongs to the account that owns it (its primary
     * calendar, or the account Google names as its `dataOwner`, else an `owner` listing, which
     * someone who may "make changes and manage sharing" also has; Wim, 2026-12-07, #172): it shows
     * under that account in Settings and is read and written with it. Owned by none of them, it
     * belongs to the first account that lists it.
     */
    fun mergeCalendars(lists: List<Pair<String, List<CalendarInfo>>>): List<CalendarInfo> {
        val emails = lists.mapNotNull { (acct, calendars) -> calendars.firstOrNull { it.primary }?.let { acct to it.id.lowercase() } }.toMap()
        fun rank(c: CalendarInfo) = when {
            c.primary -> 0
            c.dataOwner != null && c.dataOwner.lowercase() == emails[c.acct] -> 0
            c.accessRole == "owner" -> 1
            else -> 2
        }
        val all = lists.flatMap { (acct, calendars) -> calendars.map { it.copy(acct = acct) } }
        val order = all.map { it.id }.distinct()
        return order.map { id ->
            // minBy keeps the first of equal ranks: the main account first.
            val listings = all.filter { it.id == id }
            val best = listings.minBy(::rank)
            if (best.color != null) best else best.copy(color = listings.firstNotNullOfOrNull { it.color })
        }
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
