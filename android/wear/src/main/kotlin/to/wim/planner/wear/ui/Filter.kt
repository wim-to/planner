package to.wim.planner.wear.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch
import to.wim.planner.watch.WatchFilter
import to.wim.planner.watch.WatchOption
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore

/**
 * "Filter" at the foot of Kalender and Taken (Wim, 2026-12-14): opens [FilterScreen], with how many
 * calendars, projects and routine categories are shown. Only when the phone sent something to choose from.
 */
internal fun TransformingLazyColumnScope.filterButton(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    if (snapshot == null || !snapshot.signedIn || snapshot.filterCalendars.isEmpty() && snapshot.filterProjects.isEmpty() && snapshot.filterCategories.isEmpty()) return
    item {
        val context = LocalContext.current
        val filter by WatchStore.filter(context).collectAsState()
        val (shown, total) = filter.count(snapshot)
        Button(
            onClick = { open(Routes.FILTER) },
            modifier = fit(),
            transformation = morph(),
            colors = ButtonDefaults.filledTonalButtonColors(),
            icon = { Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
            secondaryLabel = { Text(stringResource(R.string.filter_count, shown, total), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            label = { Text(stringResource(R.string.filter), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/**
 * The watch's own calendars and projects, as a widget's on the phone: one list of switches. A change
 * is kept on the watch and handed to the phone, which sends what is still shown ([WatchFilter]).
 */
@Composable
fun FilterScreen(snapshot: WatchSnapshot?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val filter by WatchStore.filter(context).collectAsState()
    fun set(next: WatchFilter) {
        scope.launch { WatchStore.setFilter(context, next) }
    }
    ListScreen {
        val calendars = snapshot?.filterCalendars.orEmpty()
        val projects = snapshot?.filterProjects.orEmpty()
        if (calendars.isNotEmpty()) {
            sectionHeader { stringResource(R.string.filter_calendars) }
            calendars.forEach { c -> item { OptionSwitch(c, filter.calShown(c.id)) { set(filter.withCal(c.id, it)) } } }
        }
        if (projects.isNotEmpty()) {
            sectionHeader { stringResource(R.string.filter_projects) }
            projects.forEach { p -> item { OptionSwitch(p, filter.projectShown(p.id)) { set(filter.withProject(p.id, it)) } } }
        }
        // The Routines page's categories (no colour of their own).
        val categories = snapshot?.filterCategories.orEmpty()
        if (categories.isNotEmpty()) {
            sectionHeader { stringResource(R.string.filter_categories) }
            categories.forEach { c -> item { OptionSwitch(c, filter.categoryShown(c.id), dot = false) { set(filter.withCategory(c.id, it)) } } }
        }
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.OptionSwitch(option: WatchOption, shown: Boolean, dot: Boolean = true, onChange: (Boolean) -> Unit) {
    SwitchButton(
        checked = shown,
        onCheckedChange = onChange,
        modifier = fit(),
        transformation = morph(),
        icon = if (dot) ({ DotIcon(option.color) }) else null,
        label = { Text(option.name.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}
