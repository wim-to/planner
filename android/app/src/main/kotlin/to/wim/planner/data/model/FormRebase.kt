package to.wim.planner.data.model

/** An open form whose item changed elsewhere: only what was changed in the form itself stays. */
object FormRebase {
    /** [mine] when it was changed here (it differs from [was], the value the form started from), else [now]. */
    fun <T> field(mine: T, was: T, now: T): T = if (mine == was) now else mine

    /** [now] with what was added to and taken from [was] here. */
    fun <T> set(mine: Set<T>, was: Set<T>, now: Set<T>): Set<T> = now + (mine - was) - (was - mine)
}
