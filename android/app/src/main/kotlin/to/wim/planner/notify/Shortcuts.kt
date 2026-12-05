package to.wim.planner.notify

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import to.wim.planner.MainActivity
import to.wim.planner.R
import to.wim.planner.data.model.AppShortcuts

/** Publishes the launcher's shortcuts (data/model/AppShortcuts.kt); only when they change, as Android limits updates. */
object Shortcuts {
    @Volatile private var shown: List<AppShortcuts.Kind>? = null

    fun update(ctx: Context, running: Boolean, canTime: Boolean) {
        val kinds = AppShortcuts.list(running, canTime)
        if (kinds == shown) return
        val list = kinds.mapIndexed { rank, kind ->
            ShortcutInfoCompat.Builder(ctx, kind.id)
                .setShortLabel(ctx.getString(label(kind)))
                .setIcon(IconCompat.createWithResource(ctx, icon(kind)))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction("open:${kind.target}").putExtra(Notifications.EXTRA_OPEN, kind.target))
                .setRank(rank)
                .build()
        }
        if (runCatching { ShortcutManagerCompat.setDynamicShortcuts(ctx, list) }.getOrDefault(false)) shown = kinds
    }

    private fun label(kind: AppShortcuts.Kind) = when (kind) {
        AppShortcuts.Kind.NEW_EVENT -> R.string.shortcut_new_event
        AppShortcuts.Kind.NEW_TASK -> R.string.shortcut_new_task
        AppShortcuts.Kind.TIMER_START -> R.string.timer_start
        AppShortcuts.Kind.TIMER_STOP -> R.string.shortcut_timer_stop
        AppShortcuts.Kind.TASKS -> R.string.tasks
    }

    private fun icon(kind: AppShortcuts.Kind) = when (kind) {
        AppShortcuts.Kind.NEW_EVENT -> R.drawable.ic_shortcut_event
        AppShortcuts.Kind.NEW_TASK -> R.drawable.ic_shortcut_task
        AppShortcuts.Kind.TIMER_START -> R.drawable.ic_shortcut_timer
        AppShortcuts.Kind.TIMER_STOP -> R.drawable.ic_shortcut_stop
        AppShortcuts.Kind.TASKS -> R.drawable.ic_shortcut_tasks
    }
}
