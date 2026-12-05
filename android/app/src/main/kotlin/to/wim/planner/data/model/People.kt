package to.wim.planner.data.model

/**
 * The names of people on tasks. Notion's list of users holds only the workspace's members, so a
 * guest or someone who left is known only by the name on the page itself (Wim, 2026-12-05).
 * A person is never shown by their id: without a name they are "Onbekend".
 */
object People {
    /** [listed] (the service's users) first, then the people only [seen] on tasks, each once and with a name. */
    fun merge(listed: List<Person>, seen: List<Person>): List<Person> {
        val out = LinkedHashMap<String, Person>()
        listed.forEach { p -> if (p.id !in out || out[p.id]?.name.isNullOrBlank()) out[p.id] = p }
        seen.forEach { p ->
            val had = out[p.id]
            if (p.name.isNotBlank() && (had == null || had.name.isBlank())) out[p.id] = had?.copy(name = p.name) ?: p
        }
        return out.values.filter { it.name.isNotBlank() || !it.email.isNullOrBlank() }
    }

    /** The name of the person with [id] among [people] (their email when the name is empty), or null when unknown. */
    fun name(id: String, people: List<Person>): String? =
        people.firstOrNull { it.id == id }?.let { p -> p.name.ifBlank { p.email.orEmpty() } }?.takeIf { it.isNotBlank() }

    /** The names of [ids], [unknown] for each one that has none, joined with ", ". */
    fun names(ids: List<String>, people: List<Person>, unknown: String): String =
        ids.joinToString(", ") { name(it, people) ?: unknown }
}
