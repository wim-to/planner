package to.wim.planner.demo

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import to.wim.planner.widget.MonthWidgetReceiver
import to.wim.planner.widget.NextWidgetReceiver
import to.wim.planner.widget.OverviewWidgetReceiver
import to.wim.planner.widget.PlanningWidgetReceiver
import to.wim.planner.widget.TasksWidgetReceiver
import to.wim.planner.widget.TimerWidgetReceiver
import to.wim.planner.widget.TodayWidgetReceiver
import to.wim.planner.widget.WeekWidgetReceiver

/**
 * Debug builds only: asks the launcher to put a Planner widget on the home screen, so the
 * emulator tests can check what a real widget shows after the app is killed, the phone restarts
 * or the network is gone, and take a picture of every widget
 * (`adb shell am start -n <package>/to.wim.planner.demo.PinWidgetActivity [--es widget week]`).
 * Without `widget` it is the Vandaag widget.
 */
class PinWidgetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val receiver = when (intent.getStringExtra("widget")) {
            "planning" -> PlanningWidgetReceiver::class.java
            "overview" -> OverviewWidgetReceiver::class.java
            "tasks" -> TasksWidgetReceiver::class.java
            "now" -> NextWidgetReceiver::class.java
            "week" -> WeekWidgetReceiver::class.java
            "time" -> TimerWidgetReceiver::class.java
            "month" -> MonthWidgetReceiver::class.java
            else -> TodayWidgetReceiver::class.java
        }
        val manager = getSystemService(AppWidgetManager::class.java)
        if (manager?.isRequestPinAppWidgetSupported == true) {
            manager.requestPinAppWidget(ComponentName(this, receiver), null, null)
        }
        finish()
    }
}
