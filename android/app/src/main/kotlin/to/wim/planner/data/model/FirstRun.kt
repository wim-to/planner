package to.wim.planner.data.model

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
}
