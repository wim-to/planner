package to.wim.planner.viewmodel

/**
 * Lets one action per key run at a time: a second tap while the first still runs is ignored.
 * A double tap on ▶ starts one timer, a double tap on +1 writes one count after the other
 * instead of updating a log that has no real id yet (audit 2026-12-16; Windows: lib/oneAtATime.js).
 */
class OneAtATime {
    private val busy = mutableSetOf<String>()

    /** True when [key] was free and is now taken; false while it still runs. */
    @Synchronized
    fun take(key: String): Boolean = busy.add(key)

    @Synchronized
    fun release(key: String) {
        busy.remove(key)
    }
}
