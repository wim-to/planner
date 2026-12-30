package to.wim.planner.demo

import android.content.Context
import android.content.pm.ApplicationInfo
import kotlinx.coroutines.runBlocking
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.DataFiles
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.repo.DemoMode
import to.wim.planner.data.repo.DemoServer
import to.wim.planner.data.repo.DevicePrefs
import to.wim.planner.data.repo.SyncState
import to.wim.planner.viewmodel.PlannerViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Turns on demo mode for the emulator tests (docs/testing.md, "Emulator tests"). Debug builds
 * only: this file is in src/debug, the release build has a DemoSetup that always answers null.
 *
 * Demo mode is on while the file `files/demo` exists in the app's own folder. Only
 * `adb shell run-as to.wim.planner.debug` can create it (the app is debuggable), so a phone never
 * gets it by accident. The file may hold options, one `key=value` per line ([DemoOptions]).
 * The first start with a new file sets up the settings, the date and the view; delete
 * `files/demo.seeded` (or clear the app's data) to set them up again.
 */
object DemoSetup {
    fun load(context: Context): DemoMode? {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return null
        val options = DemoOptions.parse(runCatching { file.readText() }.getOrDefault(""))
        val today = LocalDate.now()
        val seed = DemoSeed(
            today = today,
            zone = ZoneId.systemDefault(),
            now = System.currentTimeMillis(),
            yearEnd = DemoSeed.defaultYearEnd(options.anchor ?: today),
            empty = options.empty,
            busy = options.busy,
        )
        val marker = File(context.filesDir, "$FILE.seeded")
        if (!marker.exists()) {
            runBlocking {
                // onboarding=new: an account that never used Planner (no projects) on its first start.
                val base = seed.settings(options.theme, options.lang, options.view)
                val settings = SettingsCodec.encode(if (options.onboarding == "new") base.copy(projects = emptyList()) else base)
                DataStoreSyncState.settings(context).save(SyncState(local = settings, base = null, baseUpdatedAt = 0))
                val device = DevicePrefs(context)
                // onboarding=new or back: the first start on this phone, with the setup steps or screen.
                device.set(PlannerViewModel.KEY_ONBOARDED, if (options.onboarding == null) "1" else null)
                // The one-time Meldingen question only with onboarding: other flows start on the calendar.
                device.set(PlannerViewModel.KEY_NOTIFY_ASKED, if (options.onboarding == null) "1" else null)
                device.set(PlannerViewModel.KEY_VIEW, options.view)
                device.set(PlannerViewModel.KEY_ANCHOR, options.anchor?.toString())
                // The app opens on today; a test that needs another day names it here.
                device.set(PlannerViewModel.KEY_OPEN_ON, options.anchor?.toString())
                // The list under the calendar starts shut on Taken, whatever the test before left open.
                device.set(PlannerViewModel.KEY_SIDE, null)
                device.set(PlannerViewModel.KEY_SHEET_OPEN, null)
            }
            File(context.noBackupFilesDir, DataFiles.CACHE).delete()
            marker.writeText(today.toString())
        }
        return DemoMode(
            http = OfflineTransport(),
            tokens = DemoTokenStore(DemoSeed.ME),
            docs = { LocalDocApi() },
            server = DemoServer(seed.data(), options.loadMs, offline = options.offline, routines = seed.routines()),
        )
    }

    private const val FILE = "demo"
}

/** The options in the demo file. Unknown keys and bad values are ignored. */
data class DemoOptions(
    val theme: String = "light",
    val lang: String = "nl",
    val view: String = "week",
    /** The date the app opens on; null = today. */
    val anchor: LocalDate? = null,
    val empty: Boolean = false,
    val loadMs: Long = 600,
    /** `network=off`: loads fail as offline (the app shows what it kept from the last start). */
    val offline: Boolean = false,
    /** `onboarding=new` or `onboarding=back`: the first start on this phone (new account, or one that used Planner). */
    val onboarding: String? = null,
    /** `busy=12`: that many more appointments on each of the coming two weeks' days (a full Planning widget). */
    val busy: Int = 0,
) {
    companion object {
        fun parse(text: String): DemoOptions {
            val map = text.lines().mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
            }.toMap()
            val d = DemoOptions()
            return DemoOptions(
                theme = map["theme"]?.takeIf { it in setOf("light", "dark", "system") } ?: d.theme,
                lang = map["lang"]?.takeIf { it.isNotEmpty() } ?: d.lang,
                view = map["view"]?.takeIf { it.isNotEmpty() } ?: d.view,
                anchor = map["anchor"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                empty = map["data"] == "empty",
                busy = map["busy"]?.toIntOrNull()?.coerceIn(0, 40) ?: d.busy,
                loadMs = map["load_ms"]?.toLongOrNull()?.coerceIn(0, 10_000) ?: d.loadMs,
                offline = map["network"] == "off",
                onboarding = map["onboarding"]?.takeIf { it == "new" || it == "back" },
            )
        }
    }
}
