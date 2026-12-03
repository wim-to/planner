package to.wim.planner.demo

import android.content.Context
import to.wim.planner.data.repo.DemoMode

/** Release builds have no demo mode (the debug build's DemoSetup is in src/debug). */
object DemoSetup {
    fun load(context: Context): DemoMode? = null
}
