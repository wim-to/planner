package to.wim.planner.demo

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import to.wim.planner.widget.MonthWidgetReceiver
import to.wim.planner.widget.NextWidgetReceiver
import to.wim.planner.widget.OverviewWidgetReceiver
import to.wim.planner.widget.PlanningWidgetReceiver
import to.wim.planner.widget.ProjectWidgetReceiver
import to.wim.planner.widget.RoutinesWidgetReceiver
import to.wim.planner.widget.TasksWidgetReceiver
import to.wim.planner.widget.TimerWidgetReceiver
import to.wim.planner.widget.TodayWidgetReceiver
import to.wim.planner.widget.WeekWidgetReceiver

/**
 * Debug builds only: asks the launcher to put a Planner widget on the home screen, so the
 * emulator tests can check what a real widget shows after the app is killed, the phone restarts
 * or the network is gone, and take a picture of every widget
 * (`adb shell am start -n <package>/to.wim.planner.demo.PinWidgetActivity [--es widget week]`).
 * Without `widget` it is the Dag widget. Redesign step 5: `today` is Vandaag (Agenda en taken's
 * receiver), `overview` Overzicht (Tijd's receiver; `time` still names it), `project` Project.
 */
class PinWidgetActivity : Activity() {
    // Android only lets an app ask to pin while it is in the foreground: onCreate can be too early
    // (the emulator's widget gallery crashed there once), so the request waits for onResume.
    override fun onResume() {
        super.onResume()
        val receiver = when (intent.getStringExtra("widget")) {
            "planning" -> PlanningWidgetReceiver::class.java
            "today" -> OverviewWidgetReceiver::class.java
            "tasks" -> TasksWidgetReceiver::class.java
            "now" -> NextWidgetReceiver::class.java
            "week" -> WeekWidgetReceiver::class.java
            "overview", "time" -> TimerWidgetReceiver::class.java
            "month" -> MonthWidgetReceiver::class.java
            "routines" -> RoutinesWidgetReceiver::class.java
            "project" -> ProjectWidgetReceiver::class.java
            else -> TodayWidgetReceiver::class.java
        }
        val manager = getSystemService(AppWidgetManager::class.java)
        if (manager?.isRequestPinAppWidgetSupported == true) {
            manager.requestPinAppWidget(ComponentName(this, receiver), null, null)
        }
        finish()
    }
}
