package to.wim.planner.widget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import kotlinx.coroutines.launch
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.Task
import to.wim.planner.ui.components.CompleteTaskDialog
import to.wim.planner.ui.theme.PlannerTheme

/**
 * A widget's tick circle (Wim, 2026-12-06: ticking off from a widget, as long as it asks first):
 * only "Taak voltooien?" over the home screen. Voltooien ticks the task off in its service
 * ([to.wim.planner.data.repo.PlannerRepository.completeTask]) and redraws the widgets; Annuleren,
 * Back or a tap outside leaves it as it was.
 */
class CompleteTaskActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_TASK)
        val app = application as PlannerApp
        app.appScope.launch {
            app.ensureStarted()
            val repo = app.repository
            val task = repo.state.value.data.tasks.firstOrNull { it.id == id }?.takeIf(repo::canComplete)
            if (task == null) {
                // Gone or already done since the widget was drawn: draw it again, ask nothing.
                Widgets.updateAll(applicationContext)
                finish()
                return@launch
            }
            show(task)
        }
    }

    private fun show(task: Task) {
        if (isFinishing || isDestroyed) return
        val app = application as PlannerApp
        val theme = app.repository.settings.value.theme
        setContent {
            PlannerTheme(theme) {
                CompleteTaskDialog(
                    task.title,
                    onConfirm = {
                        val ctx = applicationContext
                        // The write outlives this window: it closes at once, the widgets follow.
                        app.appScope.launch {
                            val ok = app.repository.completeTask(task)
                            if (ok) Toast.makeText(ctx, ctx.getString(R.string.notice_task_completed), Toast.LENGTH_SHORT).show()
                            Widgets.updateAll(ctx)
                        }
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_TASK = "task"

        fun intent(ctx: Context, taskId: String): Intent =
            Intent(ctx, CompleteTaskActivity::class.java)
                .putExtra(EXTRA_TASK, taskId)
                // One per task, so two circles never share a pending intent.
                .setAction("complete:$taskId")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
