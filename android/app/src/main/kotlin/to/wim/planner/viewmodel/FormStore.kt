package to.wim.planner.viewmodel

/**
 * What an open form holds (which panel is open, typed fields), kept by the ViewModel so a
 * rotation does not lose it. A form drops its values when it closes.
 */
class FormStore {
    private val values = HashMap<String, Any>()

    val size: Int get() = values.size

    /** The value kept under [key], made by [init] the first time. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String, init: () -> T): T = values.getOrPut(key, init) as T

    fun drop(key: String) {
        values.remove(key)
    }
}

/** The clock for everything but a running timer's seconds: [ms] at the start of its minute. */
fun minuteOf(ms: Long): Long = ms - Math.floorMod(ms, 60_000L)
