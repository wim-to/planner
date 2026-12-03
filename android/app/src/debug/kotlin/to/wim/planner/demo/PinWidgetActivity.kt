package to.wim.planner.demo

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import to.wim.planner.widget.TodayWidgetReceiver

/**
 * Debug builds only: asks the launcher to put the Vandaag widget on the home screen, so the
 * emulator tests can check what a real widget shows after the app is killed, the phone restarts
 * or the network is gone (`adb shell am start -n <package>/to.wim.planner.demo.PinWidgetActivity`).
 */
class PinWidgetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(AppWidgetManager::class.java)
        if (manager?.isRequestPinAppWidgetSupported == true) {
            manager.requestPinAppWidget(ComponentName(this, TodayWidgetReceiver::class.java), null, null)
        }
        finish()
    }
}
