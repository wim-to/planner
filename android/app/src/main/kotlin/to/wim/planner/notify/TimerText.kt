package to.wim.planner.notify

/** The texts of the running-timer notification, laid out as in Time Tracker. Plain, so it is unit tested. */
object TimerText {
    /**
     * "Project – description", "Project" without a description, else the description alone. No ⏱ in
     * front: the notification's own icon is the timer (as the watch's title).
     */
    fun title(projectName: String?, description: String, fallback: String): String {
        val project = projectName?.takeIf { it.isNotBlank() }
        return when {
            project != null && description.isNotBlank() -> "$project – $description"
            project != null -> project
            description.isNotBlank() -> description
            else -> fallback
        }
    }

    /** Elapsed time as 00:12:34 (hours keep counting past 99). */
    fun elapsed(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, (s % 3600) / 60, s % 60)
    }

    /** The line under the title: the elapsed time, followed by a problem when stopping did not work. */
    fun text(seconds: Long, problem: String?): String =
        if (problem.isNullOrBlank()) elapsed(seconds) else elapsed(seconds) + " · " + problem
}
