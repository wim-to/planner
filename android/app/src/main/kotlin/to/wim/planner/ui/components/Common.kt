package to.wim.planner.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import to.wim.planner.R
import to.wim.planner.ui.Format
import to.wim.planner.ui.OptionSearch
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.ui.theme.Motion
import to.wim.planner.ui.theme.ReadableWidth
import to.wim.planner.ui.theme.readableWidth
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** "#RRGGBB" to a colour; [fallback] when it isn't one. */
fun hexColor(hex: String?, fallback: Color = Color(0xFF039BE5)): Color {
    val h = hex?.removePrefix("#") ?: return fallback
    return h.toLongOrNull(16)?.takeIf { h.length == 6 }?.let { Color(0xFF000000 or it) } ?: fallback
}

/** Where a setting's data lives (spec section 6): a small muted icon, its label is the place's name. */
enum class Place { GOOGLE, NOTION, CLICKUP, GTASKS, TOGGL, PLANNER }

@Composable
fun PlaceIcon(place: Place, modifier: Modifier = Modifier, glyph: Dp = 16.dp) {
    val label = stringResource(
        when (place) {
            Place.GOOGLE -> R.string.place_google
            Place.NOTION -> R.string.place_notion
            Place.CLICKUP -> R.string.place_clickup
            Place.GTASKS -> R.string.place_gtasks
            Place.TOGGL -> R.string.place_toggl
            Place.PLANNER -> R.string.place_planner
        },
    )
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.size(24.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        when (place) {
            Place.GOOGLE -> Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(glyph), tint = tint)
            Place.PLANNER -> Icon(Icons.Outlined.Cloud, null, Modifier.size(glyph), tint = tint)
            Place.NOTION -> Icon(painterResource(R.drawable.ic_place_notion), null, Modifier.size(glyph), tint = tint)
            Place.CLICKUP -> Icon(painterResource(R.drawable.ic_place_clickup), null, Modifier.size(glyph), tint = tint)
            Place.GTASKS -> Icon(Icons.Outlined.TaskAlt, null, Modifier.size(glyph), tint = tint)
            Place.TOGGL -> Icon(Icons.Outlined.Timer, null, Modifier.size(glyph), tint = tint)
        }
    }
}

/**
 * A [FullScreenDialog] page's scroll and its visible part ([viewport], in the window), for a row
 * dragged on the page that scrolls it on near the edges (the Volgorde pages, audit A-6).
 */
class PageScrollArea(val state: androidx.compose.foundation.ScrollState) {
    var viewport: androidx.compose.ui.layout.LayoutCoordinates? = null
}

/** The page a row sits on, inside a [FullScreenDialog]; null elsewhere. */
val LocalPageScrollArea = androidx.compose.runtime.staticCompositionLocalOf<PageScrollArea?> { null }

/**
 * Inside a [TileGroup] this is the tiles' colour, and every row draws itself as a tile on it;
 * outside one it is unspecified and a row stays flat.
 */
val LocalTileColor = compositionLocalOf { Color.Unspecified }

/** A row's own tile: the group's colour behind it, with the small corners where two tiles meet. */
fun Modifier.tile(color: Color): Modifier = if (color.isSpecified) clip(AppShapes.Tile).background(color) else this

/**
 * Rows that belong together, as one block of tiles: 16dp from the screen's edge, large outer
 * corners, a 2dp gap between rows. [SettingRow], [SwitchRow], [ChoiceRow], [FormRow] and
 * [CheckRow] turn into tiles by themselves in here; anything else goes in a [Tile].
 */
@Composable
fun TileGroup(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalTileColor provides color) {
        Column(
            modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(AppShapes.Tiles),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/** A Material [androidx.compose.material3.ListItem]'s colours: the tile's inside a [TileGroup], Material's own outside one. */
@Composable
fun tileListItemColors(): androidx.compose.material3.ListItemColors {
    val tile = LocalTileColor.current
    return if (tile.isSpecified) androidx.compose.material3.ListItemDefaults.colors(containerColor = tile) else androidx.compose.material3.ListItemDefaults.colors()
}

/** A tile of a [TileGroup] for content that is not one of the rows: a field, chips, a few lines of text. */
@Composable
fun Tile(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().tile(LocalTileColor.current).padding(padding), content = content)
}

/**
 * The heading of a group that folds (Taken's projects, Routines' categories), as [SectionTitle] with
 * a chevron at its end: a tap folds the group shut ([folded]) or open, kept on this device
 * ([to.wim.planner.data.model.Fold]). [lead] goes before the text (a project's colour dot).
 */
@Composable
fun FoldTitle(
    text: String,
    folded: Boolean,
    onFold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    top: androidx.compose.ui.unit.Dp = 16.dp,
    lead: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    val state = stringResource(if (folded) R.string.state_collapsed else R.string.state_expanded)
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top)
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(if (folded) R.string.action_expand else R.string.action_collapse)) { onFold(!folded) }
            .padding(start = 16.dp, end = 8.dp)
            // TalkBack says whether the group is open, as aria-expanded on the PC (audit A-10).
            .semantics(mergeDescendants = true) { heading(); stateDescription = state },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) {
            lead()
            Spacer(Modifier.width(8.dp))
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (end != null) {
            Spacer(Modifier.width(8.dp))
            end()
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            if (folded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The sticky heading of a group in Taken, Routines and Tijd (one look on all three, audit S-2):
 * Title Small in the primary colour ([late]: the error colour) with [end] (a count or a total) on a
 * band of [color], the list's own colour, so it covers the rows scrolling under it. With [onFold] it
 * is a [FoldTitle]: a tap folds the group shut or open, a chevron at its end.
 */
@Composable
fun GroupHeading(
    title: String,
    color: Color,
    late: Boolean = false,
    dot: Color? = null,
    folded: Boolean = false,
    onFold: ((Boolean) -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    androidx.compose.material3.Surface(color = color, modifier = Modifier.fillMaxWidth()) {
        if (onFold != null) {
            FoldTitle(
                title, folded, onFold, Modifier.padding(bottom = 4.dp), top = 8.dp,
                lead = dot?.let { d -> { ColorDot(d, size = 10) } },
                end = end,
            )
        } else {
            Row(Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) {
                    ColorDot(dot, size = 10)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (end != null) {
                    Spacer(Modifier.width(8.dp))
                    end()
                }
            }
        }
    }
}

/** The number of items of a group, on a small pill ([late]: in the error colours). */
@Composable
fun GroupCount(count: Int, late: Boolean = false) {
    Text(
        count.toString(),
        style = MaterialTheme.typography.labelMedium,
        color = if (late) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(if (late) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/**
 * One row of a group in a lazy list, as a tile: 16dp from the edges, a 2dp gap to the next row, the
 * group's large corners on its first and last row ([index] of [count]). Rows that draw themselves
 * as a tile ([Modifier.tile]) take [color] from here, as inside a [TileGroup].
 */
@Composable
fun TileItem(index: Int, count: Int, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTileColor provides color) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(to.wim.planner.ui.theme.tileShape(index, count)).background(color)) { content() }
    }
}

/** Section heading in settings and dialogs (Title Small, primary), lined up with the text of the tiles under it, with an optional place icon on its right. [padding]: a screen with its own margins (onboarding) passes less. */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    place: Place? = null,
    padding: PaddingValues = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
) {
    Row(modifier.fillMaxWidth().padding(padding), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (place != null) {
            Spacer(Modifier.width(4.dp))
            PlaceIcon(place)
        }
    }
}

/**
 * Things linked to the item on this screen (a slot's or an event's tasks), the one look for all of
 * them (docs/design.md, "Linked lists"): the heading, then one block of tiles with the [rows] and, as
 * the last tile, [AddRow] with [addLabel]. Empty, the block holds only the add row: no "nothing yet"
 * line, the + row already says what can go here.
 */
@Composable
fun LinkedSection(title: String, addLabel: String, onAdd: () -> Unit, rows: @Composable ColumnScope.() -> Unit) {
    SectionTitle(title)
    TileGroup {
        rows()
        AddRow(addLabel, onAdd)
    }
}

/** The last tile of a [LinkedSection]: a list row led by a +, label and icon in the primary colour. */
@Composable
fun AddRow(label: String, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    androidx.compose.material3.ListItem(
        headlineContent = { Text(label, color = primary) },
        leadingContent = { Icon(Icons.Rounded.Add, null, tint = primary) },
        colors = tileListItemColors(),
        modifier = Modifier.fillMaxWidth().clip(AppShapes.Tile).clickable(role = Role.Button, onClick = onClick),
    )
}

/**
 * The one line under an item's title that says which project it belongs to and where it is kept
 * (docs/ui-rules.md): the project's dot and name, then the service's icon. The same on a task, a
 * time entry and a Toggl entry, and on the PC (`ProjectLine` in ui.jsx).
 */
@Composable
fun ProjectLine(color: Color, name: String, place: Place?, trailing: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // A task's status comes first, before its project (Wim, 2026-12-12).
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        ColorDot(color, size = 10)
        Spacer(Modifier.width(8.dp))
        Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (place != null) {
            Spacer(Modifier.width(8.dp))
            PlaceIcon(place)
        }
        // A running timer's state or an event's answer, after the project.
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** A project's or calendar's colour. A [hollow] dot (outlined) marks something free or unplanned, so it never depends on colour alone. */
@Composable
fun ColorDot(color: Color, modifier: Modifier = Modifier, size: Int = 12, hollow: Boolean = false) {
    Box(modifier.size(size.dp).then(if (hollow) Modifier.border(2.dp, color, CircleShape) else Modifier.background(color, CircleShape)))
}

/**
 * The one look of a choice in a form (Wim, 2026-12-05: every screen the same): the field's [label]
 * small above the chosen [value], a dropdown arrow at the end, and the whole row opens the menu of
 * options. [icon]: the field's icon in the form's icon column (a [FormRow] lines up with it).
 * [isError]: a required choice still empty: the label in the error colour. [groupOf]: a heading
 * above the options of each group (an account, when there are several). [hint]: a line under the
 * value. [optionEnabled]: false for an option that can't be picked now.
 */
@Composable
fun <T> ChoiceField(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable (T) -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    isError: Boolean = false,
    groupOf: ((T) -> String?)? = null,
    icon: ImageVector? = null,
    /** Options found only by typing in the menu's search ([OptionSearch.shown]). */
    more: List<T> = emptyList(),
    hint: String? = null,
    optionEnabled: (T) -> Boolean = { true },
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        ChoiceFace(label, value, enabled, isError, icon, trailing, contentPadding, hint) { open = true }
        val labels = options.map { optionLabel(it) }
        val moreLabels = more.map { optionLabel(it) }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = labels, more = more, moreLabels = moreLabels) { shown ->
            shown.forEachIndexed { i, o ->
                val group = groupOf?.invoke(o)
                if (group != null && (i == 0 || groupOf.invoke(shown[i - 1]) != group)) {
                    Text(
                        group,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    leadingIcon = leading?.let { { it(o) } },
                    enabled = optionEnabled(o),
                    onClick = {
                        open = false
                        onChoose(o)
                    },
                )
            }
        }
    }
}

/**
 * [ChoiceField] for a choice of several (a multi-select): the chosen values joined with ", ", and a
 * menu with a check box per option that stays open while they are ticked (Wim, 2026-12-05).
 */
@Composable
fun MultiChoiceField(
    label: String,
    value: String,
    options: List<String>,
    chosen: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    isError: Boolean = false,
    icon: ImageVector? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        ChoiceFace(label, value, true, isError, icon, null, contentPadding) { open = true }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = options) { shown ->
            shown.forEach { o ->
                val on = o in chosen
                DropdownMenuItem(
                    text = { Text(o) },
                    leadingIcon = { Checkbox(on, null) },
                    onClick = { onChange(if (on) chosen - o else chosen + o) },
                    modifier = Modifier.semantics {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(on)
                    },
                )
            }
        }
    }
}

/**
 * The menu of every dropdown (ChoiceField, MultiChoiceField, ChoiceRow, MenuRow): the options
 * [content] draws for the ones shown. A list of more than [OptionSearch.SEARCH_ABOVE] options gets
 * a search field on top (Wim, 2026-12-06), matched on [labels] (same order as [options]); the
 * same rule as the Windows app's Select.
 */
@Composable
fun <T> OptionsMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    options: List<T>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset(0.dp, 0.dp),
    more: List<T> = emptyList(),
    moreLabels: List<String> = emptyList(),
    content: @Composable ColumnScope.(shown: List<T>) -> Unit,
) {
    val search = OptionSearch.searchable(options.size) || more.isNotEmpty()
    var query by remember(expanded) { mutableStateOf("") }
    DropdownMenu(expanded, onDismissRequest = onDismissRequest, modifier = modifier, offset = offset) {
        if (search) {
            Row(
                Modifier.widthIn(min = 240.dp).padding(start = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                PlainField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.search),
                    modifier = Modifier.weight(1f),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                )
            }
        }
        val shown = OptionSearch.shown(options, labels, more, moreLabels, query, search)
        if (search && shown.isEmpty()) {
            Text(
                stringResource(R.string.search_no_results),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
        content(shown)
    }
}

/** What [ChoiceField] and [MultiChoiceField] show: the name small over the value, and the arrow. One tap target, read as "name: value". */
@Composable
private fun ChoiceFace(
    label: String,
    value: String,
    enabled: Boolean,
    isError: Boolean,
    icon: ImageVector?,
    trailing: (@Composable () -> Unit)?,
    contentPadding: PaddingValues,
    hint: String? = null,
    onOpen: () -> Unit,
) {
    val faded = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        Modifier
            .fillMaxWidth()
            .tile(LocalTileColor.current)
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.DropdownList, onClick = onOpen)
            .padding(contentPadding)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        isError -> MaterialTheme.colorScheme.error
                        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> faded
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                trailing?.invoke()
            }
            Text(value, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else faded, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (enabled) Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A full-screen dialog (M3 pattern for editing an item on a phone): close, title, confirm action.
 * [large] gives a large top app bar that collapses on scroll (settings); [back] shows a back
 * arrow instead of close, for a child page that saves as it goes. The content stays at most
 * 640dp wide on a wide window. [dirty]: closing asks before it throws the changes away.
 * [saving]: the confirm action is busy (no second tap). Messages show over the form.
 * [pageKey]: the page shown, for a dialog with pages (settings): a new page starts at its top.
 * [confirm] ("Opslaan", "Maken") sits at the bottom of the screen in the [PanelActions], with
 * [onDelete] ("Verwijderen", or [deleteLabel]) next to it (Wim, 2026-12-05), as the side panel's
 * footer on the PC.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenDialog(
    title: String,
    confirm: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    large: Boolean = false,
    back: Boolean = false,
    dirty: Boolean = false,
    saving: Boolean = false,
    actions: @Composable () -> Unit = {},
    pageKey: Any? = null,
    onDelete: (() -> Unit)? = null,
    deleteLabel: String? = null,
    /** A second action between delete and [confirm] (the task screen's "Voltooien"). */
    secondary: PanelAction? = null,
    content: @Composable () -> Unit,
) {
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val close = { if (dirty && !saving) askDiscard = true else onDismiss() }
    ReportDirty(dirty)
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogBarsFollowTheme()
        // On a wide window the content is a centred column; a large title at the window's edge would sit apart from it.
        val large = large && with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } <= ReadableWidth + 96.dp
        val barState = rememberTopAppBarState()
        val scroll = if (large) TopAppBarDefaults.exitUntilCollapsedScrollBehavior(barState) else TopAppBarDefaults.pinnedScrollBehavior(barState)
        val scrollState = rememberScrollState()
        // A page opened forward starts at its top; back on a page returns to where it was scrolled to
        // (PageScroll); after a rotation the same page keeps its place.
        var shownPage by rememberSaveable { mutableStateOf(pageKey?.toString()) }
        var behind by rememberSaveable { mutableStateOf(listOf<String>()) }
        LaunchedEffect(pageKey) {
            val to = pageKey?.toString()
            if (to == shownPage) return@LaunchedEffect
            val left = PageScroll.Spot(shownPage.orEmpty(), scrollState.value, barState.heightOffset, barState.contentOffset)
            val (stack, open) = PageScroll.move(behind.mapNotNull(PageScroll::decode), left, to.orEmpty())
            behind = stack.map(PageScroll::encode)
            shownPage = to
            // The page's content is measured over the next frames: wait until it is tall enough.
            repeat(30) { if (scrollState.maxValue >= open.pos) return@repeat; withFrameNanos { } }
            scrollState.scrollTo(open.pos)
            barState.heightOffset = open.barHeight
            barState.contentOffset = open.barContent
        }
        // The bar keeps the screen's colour when the content scrolls under it: the tiles are the tinted layer.
        val barColors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface)
        val nav: @Composable () -> Unit = {
            FilledTonalIconButton(
                onClick = close,
                modifier = Modifier.padding(start = 8.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                if (back) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                } else {
                    Icon(Icons.Rounded.Close, stringResource(R.string.action_close))
                }
            }
        }
        val barActions: @Composable RowScope.() -> Unit = { actions() }
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding().nestedScroll(scroll.nestedScrollConnection),
            snackbarHost = { FormSnackbarHost() },
            topBar = {
                if (large) {
                    LargeTopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = nav, actions = barActions, colors = barColors, scrollBehavior = scroll)
                } else {
                    TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = nav, actions = barActions, colors = barColors, scrollBehavior = scroll)
                }
            },
            bottomBar = {
                if (confirm != null || onDelete != null || secondary != null) {
                    PanelActions(
                        primary = confirm?.let { PanelAction(it, enabled = confirmEnabled, busy = saving, onClick = onConfirm) },
                        secondary = secondary,
                        destructive = onDelete?.let { PanelAction(deleteLabel ?: stringResource(R.string.action_delete), enabled = !saving, onClick = it) },
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            },
        ) { pad ->
            val area = remember(scrollState) { PageScrollArea(scrollState) }
            Column(Modifier.padding(pad).fillMaxSize().onGloballyPositioned { area.viewport = it }.verticalScroll(scrollState).padding(bottom = 32.dp)) {
                // A dialog opened from inside a tile starts flat again.
                CompositionLocalProvider(LocalTileColor provides Color.Unspecified, LocalPageScrollArea provides area) {
                    Column(Modifier.readableWidth()) { content() }
                }
            }
        }
    }
    if (askDiscard) DiscardDialog(onDiscard = { askDiscard = false; onDismiss() }, onKeep = { askDiscard = false })
}

/**
 * "Taak voltooien?": asked before every tick-off (Wim, 2026-12-06), on the task screen, Taken and
 * the widgets alike; [title] is the task's. With [choices] (a Notion database whose Complete group
 * has several statuses and none chosen yet) it asks which one, once: the choice is kept for the
 * database (Wim, 2026-12-11), and Voltooien waits for it.
 */
@Composable
fun CompleteTaskDialog(title: String, onConfirm: (String?) -> Unit, onDismiss: () -> Unit, choices: List<String> = emptyList()) {
    if (choices.isEmpty()) {
        ConfirmDialog(
            title = stringResource(R.string.task_complete_title),
            text = title,
            confirm = stringResource(R.string.action_complete),
            onConfirm = { onConfirm(null) },
            onDismiss = onDismiss,
        )
        return
    }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.task_complete_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(title)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.task_complete_pick), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                choices.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = picked == c, role = Role.RadioButton) { picked = c },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = picked == c, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(c)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picked?.let(onConfirm) }, shapes = ButtonDefaults.shapes(), enabled = picked != null) { Text(stringResource(R.string.action_complete)) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** "Wijzigingen weggooien?": asked when a form with unsaved changes is closed. */
@Composable
fun DiscardDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.discard_title),
        text = null,
        confirm = stringResource(R.string.discard_confirm),
        onConfirm = onDiscard,
        onDismiss = onKeep,
        dismiss = stringResource(R.string.discard_keep),
        destructive = true,
    )
}

/** A list or form that failed to load: what went wrong, read out as it appears, and a way to try again. */
@Composable
fun LoadFailed(text: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_retry)) }
    }
}

/** A field's error under it, in the error colour with an icon, read out as it appears. */
@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(6.dp))
        Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * A form in a bottom sheet. On Android every input is in a sheet like this or on a full screen,
 * never in a pop-up: pop-ups (AlertDialog) are only for a yes / no / OK question. The title, the
 * fields, then the [PanelActions]: [primary], [secondary] (Annuleren unless given or [cancel] is
 * false), [destructive] and [tertiary] (a text button at the row's start, such as a filter's
 * Opslaan als standaard). A sheet never builds its own buttons (docs/ui-rules.md,
 * PanelActionsRuleTest). [dirty]: swiping it down, Back or a tap outside asks before the changes
 * are thrown away (Cancel is that answer already). Messages show in the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputSheet(
    title: String,
    onDismiss: () -> Unit,
    primary: PanelAction? = null,
    secondary: PanelAction? = null,
    destructive: PanelAction? = null,
    cancel: Boolean = true,
    dirty: Boolean = false,
    tertiary: PanelAction? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val unsaved by rememberUpdatedState(dirty)
    ReportDirty(dirty)
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // A sheet with changes stays up and asks first.
        confirmValueChange = { to ->
            if (to == SheetValue.Hidden && unsaved) {
                askDiscard = true
                false
            } else {
                true
            }
        },
    )
    // Every sheet ends with a way out next to its action, as a dialog's buttons (Annuleren by default).
    val cancelLabel = stringResource(R.string.action_cancel)
    val way = secondary ?: if (cancel) PanelAction(cancelLabel, onClick = onDismiss) else null
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        // The sheet stops under the status bar. Left to itself, Material's sheet pads its content for
        // the status bar only while its top edge lies under it, so a sheet just tall enough to reach
        // it grew, went back down, lost the padding and grew again: it jumped up and down without end.
        // Kept out of the status bar from the start, the sheet's height no longer depends on where it is.
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
    ) {
        // The fields scroll; the buttons stay under them, always in sight on a tall sheet (audit S-8).
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
                CompositionLocalProvider(LocalTileColor provides Color.Unspecified) { content() }
            }
            PanelActions(primary = primary, secondary = way, destructive = destructive, tertiary = tertiary, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp))
            FormSnackbarHost()
        }
    }
    // After the sheet, so the question lies over it.
    if (askDiscard) DiscardDialog(onDiscard = { askDiscard = false; onDismiss() }, onKeep = { askDiscard = false })
}

/** One button of a panel's action row: its label, whether it can be pressed now, a spinner while [busy], and what it does. */
data class PanelAction(val label: String, val enabled: Boolean = true, val busy: Boolean = false, val onClick: () -> Unit)

/**
 * The one action row of every panel, sheet and full-screen form, on the right (docs/ui-rules.md,
 * Wim 2026-12-05): [destructive] (Verwijderen, Weggooien) outlined in the error colour, then
 * [secondary] (Annuleren, Wissen, Terug) outlined, then [primary] (Maken, Opslaan, Starten,
 * Stoppen, Klaar) filled. [tertiary], an action beside the panel's purpose (a filter's Opslaan als
 * standaard, Wim 2026-12-17), is a text button at the row's start, as Material puts a dialog's
 * third action apart from its confirming pair. Screens pass actions, never buttons, so they all look the same.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelActions(primary: PanelAction?, secondary: PanelAction? = null, destructive: PanelAction? = null, modifier: Modifier = Modifier, tertiary: PanelAction? = null) {
    if (primary == null && secondary == null && destructive == null && tertiary == null) return
    // Buttons that don't fit on one line (large text, a long word, a small phone) go to a second
    // line, whole: a label is never broken inside a word ("Abb/rec/hen") or pushed off screen.
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        tertiary?.let { a ->
            TextButton(onClick = a.onClick, shapes = ButtonDefaults.shapes(), enabled = a.enabled && !a.busy) { Text(a.label, maxLines = 1, softWrap = false) }
            // Pushes the confirming buttons to the end of the line.
            Spacer(Modifier.weight(1f))
        }
        destructive?.let { a ->
            OutlinedButton(
                onClick = a.onClick,
                shapes = ButtonDefaults.shapes(),
                enabled = a.enabled && !a.busy,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(a.label, maxLines = 1, softWrap = false) }
        }
        secondary?.let { a ->
            OutlinedButton(onClick = a.onClick, shapes = ButtonDefaults.shapes(), enabled = a.enabled && !a.busy) { Text(a.label, maxLines = 1, softWrap = false) }
        }
        primary?.let { a ->
            Button(onClick = a.onClick, shapes = ButtonDefaults.shapes(), enabled = a.enabled && !a.busy) {
                if (a.busy) {
                    CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), color = LocalContentColor.current, strokeWidth = 2.dp)
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                }
                Text(a.label, maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * A row of an [InputSheet] led by an icon in a 24dp column, as the event editor's [FormRow]: the
 * field (outlined, with its own label) fills the rest. [icon] null keeps the column empty.
 * [top] keeps the icon at the first line of a field of several lines.
 */
@Composable
fun SheetRow(icon: ImageVector?, top: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = if (top) Alignment.Top else Alignment.CenterVertically) {
        Box(Modifier.padding(top = if (top) 16.dp else 0.dp).size(24.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        content()
    }
}

/** A dialog's own window: status and navigation bar icons follow the app's theme, not the system's. */
@Composable
fun DialogBarsFollowTheme() {
    val view = LocalView.current
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, dismiss: String = stringResource(R.string.action_cancel), destructive: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(dismiss) } },
    )
}

/** The first day of the week from the settings (1 = Monday … 7 = Sunday), for the date pickers. */
val LocalWeekStart = staticCompositionLocalOf { 1 }

internal val FIRST_WEEKDAY = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

/**
 * Closes the keyboard as a picker opens: a title typed just before would otherwise keep it open
 * over the picker's OK and Cancel (AI testers, 2026-12-19).
 */
@Composable
internal fun HideKeyboard() {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.clearFocus()
        keyboard?.hide()
    }
}

/**
 * Closes the keyboard right in the tap that opens a picker, before the picker's window exists: the
 * effect in [HideKeyboard] alone came too late on the phone (AI testers, 2026-12-19, round 6).
 */
@Composable
internal fun rememberHideKeyboard(): () -> Unit {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    return remember(focus, keyboard) { { keyboard?.hide(); focus.clearFocus() } }
}

/** Material's date picker in a dialog, the dates as UTC midnight as the picker expects. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialogFor(day: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, onClear: (() -> Unit)? = null) {
    HideKeyboard()
    // The picker takes its first weekday from the locale; the "fw" keyword sets Planner's own.
    val base = LocalConfiguration.current.locales[0]
    val weekStart = LocalWeekStart.current
    val locale = remember(base, weekStart) {
        Locale.Builder().setLocale(base).setUnicodeLocaleKeyword("fw", FIRST_WEEKDAY[(weekStart - 1).coerceIn(0, 6)]).build()
    }
    // The day tapped and the month shown stay when the phone is turned.
    val opened = (day ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    var picked by rememberSaveable { mutableStateOf<Long?>(opened) }
    var month by rememberSaveable { mutableStateOf<Long?>(null) }
    val state = remember(locale) {
        DatePickerState(locale = locale, initialSelectedDateMillis = picked, initialDisplayedMonthMillis = month ?: picked ?: opened)
    }
    LaunchedEffect(state) { snapshotFlow { state.selectedDateMillis to state.displayedMonthMillis }.collect { (d, m) -> picked = d; month = m } }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { ClearAndCancel(onClear, onDismiss) },
    ) { DatePicker(state, colors = dayMarkColors(state)) }
}

/** Tighter than Material's icon-button padding so date, start and end fit on one line on a small phone. */
private val PickerPadding = PaddingValues(start = 12.dp, end = 16.dp)

@Composable
fun DatePickerButton(label: String, day: LocalDate?, text: String, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val hide = rememberHideKeyboard()
    OutlinedButton(
        onClick = { hide(); open = true },
        shapes = ButtonDefaults.shapes(),
        contentPadding = PickerPadding,
        modifier = modifier.semantics { contentDescription = "$label: $text" },
    ) {
        Icon(Icons.Outlined.Event, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(text)
    }
    if (open) DatePickerDialogFor(day, onPick, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerButton(label: String, minute: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, text: String = Format.minuteLabel(minute)) {
    var open by remember { mutableStateOf(false) }
    val hide = rememberHideKeyboard()
    OutlinedButton(
        onClick = { hide(); open = true },
        shapes = ButtonDefaults.shapes(),
        contentPadding = PickerPadding,
        modifier = modifier.semantics { contentDescription = "$label: $text" },
    ) {
        Icon(Icons.Outlined.Schedule, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(text)
    }
    if (open) TimePickerDialogFor(label, minute, onPick, onDismiss = { open = false })
}

/** Material's time picker in a dialog (24 hours, or AM/PM with the 12h time format). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialogFor(label: String, minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, onClear: (() -> Unit)? = null) {
    HideKeyboard()
    val state = rememberTimePickerState(minute / 60, minute % 60, is24Hour = Format.timeFormat != "12h")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        // The dial below the fields, also in landscape: the side-by-side layout did not fit the dialog (AI testers, 2026-12-11).
        text = { TimePicker(state, Modifier.verticalScroll(rememberScrollState()), layoutType = TimePickerLayoutType.Vertical) },
        confirmButton = {
            TextButton(onClick = {
                onPick(state.hour * 60 + state.minute)
                onDismiss()
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { ClearAndCancel(onClear, onDismiss) },
    )
}

/**
 * Cancel, and Wissen before it when the field may be empty: a value is cleared only in its own
 * picker, never with a ✕ beside it, so it can't happen by accident (Wim, 2026-12-16).
 */
@Composable
private fun ClearAndCancel(onClear: (() -> Unit)?, onDismiss: () -> Unit) {
    Row {
        if (onClear != null) TextButton(onClick = { onClear(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_clear)) }
        TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) }
    }
}

/**
 * A row of a form in Google Calendar's style: an icon (or [leading], such as a colour dot) in a
 * 24dp column on the left, the content lined up after it. Rows are separated by dividers, not
 * by outlined boxes.
 */
@Composable
fun FormRow(
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    top: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .tile(LocalTileColor.current)
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 16.dp, end = 16.dp),
        verticalAlignment = if (top) Alignment.Top else Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(top = if (top) 16.dp else 0.dp).size(24.dp), contentAlignment = Alignment.Center) {
            when {
                leading != null -> leading()
                icon != null -> Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        content()
    }
}

/**
 * "Google Maps" under places shown without a map, as Google's terms ask: 12sp, regular weight, gray
 * (#5E5E5E) or white on a dark background, never translated. Not a help text.
 */
@Composable
fun GoogleMapsAttribution(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Text(
        "Google Maps",
        modifier,
        color = if (dark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color(0xFF5E5E5E),
        style = MaterialTheme.typography.bodySmall,
        textAlign = androidx.compose.ui.text.style.TextAlign.End,
        maxLines = 1,
    )
}

/** The content start of a [FormRow] (16dp padding, 24dp icon, 16dp gap), for text lined up with it. */
val FormIndent = 56.dp

/**
 * A required field's name: an asterisk after it, the same on every form (Wim, 2026-12-06;
 * Material 3 text fields). RequiredFieldsRuleTest keeps forms from marking it any other way.
 */
fun requiredLabel(label: String, required: Boolean = true): String = if (required) "$label *" else label

/** A text field without a box or underline, with [placeholder] while empty (the title and notes of a form); [label]: its name for a screen reader when the placeholder isn't that. */
@Composable
fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    label: String = placeholder,
    /** The room around the text, part of what can be tapped. */
    inset: PaddingValues = PaddingValues(vertical = 16.dp),
) {
    val color = MaterialTheme.colorScheme.onSurface
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        textStyle = style.copy(color = color),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.semantics { contentDescription = label },
        decorationBox = { inner ->
            Box(Modifier.padding(inset)) {
                if (value.isEmpty()) Text(placeholder, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        },
    )
}

/** [PlainField] for a text whose cursor the caller sets (multi-line, as a long text). */
@Composable
fun PlainTextField(
    value: androidx.compose.ui.text.input.TextFieldValue,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
) {
    val style = MaterialTheme.typography.bodyLarge
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = false,
        minLines = minLines,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Box(Modifier.padding(vertical = 16.dp)) {
                if (value.text.isEmpty()) Text(placeholder, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        },
    )
}

/** A date as text that opens the date picker (a form row's date; [end]: at the end of the row after its label). Every date in a form looks like this, never a button. */
@Composable
fun DateText(label: String, day: LocalDate?, text: String, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, end: Boolean = false, onOpen: () -> Unit = {}, onClear: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val hide = rememberHideKeyboard()
    Box(
        modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClickLabel = label) { hide(); onOpen(); open = true }.then(if (end) Modifier.padding(horizontal = 8.dp) else Modifier).semantics { contentDescription = "$label: $text" },
        contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Text(text, style = MaterialTheme.typography.bodyLarge, color = if (day == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface) }
    if (open) DatePickerDialogFor(day, onPick, onDismiss = { open = false }, onClear = if (day != null) onClear else null)
}

/** A time as text that opens the time picker (a form row's time). */
@Composable
fun TimeText(label: String, minute: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, onOpen: () -> Unit = {}, onClear: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val hide = rememberHideKeyboard()
    val text = Format.minuteLabel(minute)
    Box(
        modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClickLabel = label) { hide(); onOpen(); open = true }.padding(horizontal = 8.dp).semantics { contentDescription = "$label: $text" },
        contentAlignment = Alignment.CenterEnd,
    ) { Text(text, style = MaterialTheme.typography.bodyLarge) }
    if (open) TimePickerDialogFor(label, minute, onPick, onDismiss = { open = false }, onClear = onClear)
}

/** A list row of a label and a trailing control in settings (ListItem paddings). */
@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = {},
) {
    val tile = LocalTileColor.current
    Row(
        Modifier
            .fillMaxWidth()
            .tile(tile)
            .heightIn(min = if (subtitle != null) 72.dp else 56.dp)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Material's disabled content: 38 % of the text colour.
        val content = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        if (icon != null) Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else content)
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = rowTitleStyle(tile), color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/**
 * Fields that belong to the field above them (a status field's values, an extra field's default):
 * indented so they read as part of it. Every panel uses this for such fields; the rule test in
 * DependentFieldsRuleTest checks the project panel.
 */
@Composable
fun Nested(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = NestedIndent), content = content)
}

/** How far [Nested] fields sit in, the same on Windows and the website (`.nested` in index.css). */
val NestedIndent = 16.dp

/** A row that is one switch: tapping anywhere on it toggles, and the change applies at once. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true, leading: (@Composable () -> Unit)? = null, mark: (@Composable () -> Unit)? = null) {
    val tile = LocalTileColor.current
    Row(
        Modifier
            .fillMaxWidth()
            .tile(tile)
            .heightIn(min = if (subtitle != null) 72.dp else 56.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = rowTitleStyle(tile), color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        mark?.invoke()
        CheckSwitch(checked, enabled)
    }
}

/** A switch whose thumb shows a check while on, so on and off differ by more than colour. The row around it takes the tap. */
@Composable
fun CheckSwitch(checked: Boolean, enabled: Boolean = true) {
    Switch(
        checked,
        onCheckedChange = null,
        enabled = enabled,
        thumbContent = if (checked) {
            { Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** A row's title: a step heavier on a tile, where the tile and not a divider separates the rows. */
@Composable
private fun rowTitleStyle(tile: Color) = if (tile.isSpecified) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge

/** The height of [MainSwitchRow] with one line of text. */
private val MainSwitchHeight = 72.dp

/**
 * The one switch a page is about (notifications for events), on a coloured pill of its own above
 * the rest: tapping anywhere on it toggles.
 */
@Composable
fun MainSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, mark: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (checked) scheme.primaryContainer else scheme.surfaceContainerHigh, Motion.fadeSpec(), label = "mainSwitch")
    val content = if (checked) scheme.onPrimaryContainer else scheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            // A pill at its normal height; taller with large text or a long subtitle, the corners
            // stay that round instead of the whole row turning into an oval that cuts the text
            // off (AI testers, 2026-12-11).
            .clip(RoundedCornerShape(MainSwitchHeight / 2))
            .background(container)
            .heightIn(min = MainSwitchHeight)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(start = 28.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = content)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = content)
        }
        mark?.invoke()
        CheckSwitch(checked)
    }
}

/**
 * A setting with a handful of options, as a row: the chosen option under the title, and a tap
 * opens the options in a menu. [selected] gets a check in that menu.
 */
@Composable
fun <T> ChoiceRow(
    title: String,
    value: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    icon: ImageVector? = null,
    selected: T? = null,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingRow(title = title, subtitle = value, icon = icon, onClick = if (enabled) ({ open = true }) else null) {
            Icon(Icons.Outlined.UnfoldMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val labels = options.map { optionLabel(it) }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = labels, offset = androidx.compose.ui.unit.DpOffset(16.dp, 0.dp)) { shown ->
            shown.forEach { o ->
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    trailingIcon = if (o == selected) {
                        { Icon(Icons.Rounded.Check, null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onChoose(o)
                    },
                )
            }
        }
    }
}

/**
 * Two to four exclusive options side by side (theme, time format, the period on Time): Material 3
 * Expressive's connected button group (2026-12-05, owner's choice for all Android apps), separate
 * buttons with a small gap, the chosen one a full pill with a check, the others on a tonal fill so they read as buttons on a tile. Tapping the chosen one again
 * keeps it. [fill] spreads the buttons over the full width; without it they take the room they need.
 * A label is always one line (Wim, 2026-12-06: "Deze maand" broke over two lines next to its check):
 * [ConnectedFit] drops the check and then the padding, for every button alike, before a word could wrap.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    /** A tap on the option that is already chosen (the calendar sheet opens on it). */
    onReselect: ((T) -> Unit)? = null,
) {
    val labels = options.map { optionLabel(it) }
    val style = MaterialTheme.typography.labelLarge
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(if (fill) modifier.fillMaxWidth() else modifier) {
        val gaps = ButtonGroupDefaults.ConnectedSpaceBetween * (options.size - 1)
        val fit = if (!fill) {
            ConnectedFit.Fit(check = true, padding = ConnectedFit.Padding.FULL)
        } else {
            with(density) {
                val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }.toFloat()
                ConnectedFit.fit(
                    labelWidth = widest,
                    slotWidth = ((maxWidth - gaps) / options.size).toPx(),
                    iconWidth = (ToggleButtonDefaults.IconSize + ToggleButtonDefaults.IconSpacing).toPx(),
                    fullPadding = 2 * 24.dp.toPx(),
                    smallPadding = 2 * 8.dp.toPx(),
                )
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            options.forEachIndexed { i, o ->
                val on = o == selected
                ToggleButton(
                    checked = on,
                    onCheckedChange = { if (!on) onChoose(o) else onReselect?.invoke(o) },
                    modifier = if (fill) Modifier.weight(1f) else Modifier,
                    colors = connectedChoiceColors(),
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = when (fit.padding) {
                        ConnectedFit.Padding.FULL -> ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)
                        ConnectedFit.Padding.SMALL -> PaddingValues(horizontal = 8.dp)
                    },
                ) {
                    if (on && fit.check) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(ToggleButtonDefaults.IconSize))
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                    }
                    Text(labels[i], style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * A full-width connected button group whose buttons are as wide as their labels (the calendar's
 * views on a phone, Wim 2026-12-14). When the labels don't all fit, only the chosen option keeps
 * its label and the others show their icon (the same rule as the website, lib/viewRow.js).
 */
@Composable
fun <T> LabelOrIconChoice(
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    optionIcon: (T, Boolean) -> ImageVector,
    onChoose: (T) -> Unit,
    groupLabel: String,
    modifier: Modifier = Modifier,
) {
    val labels = options.map { optionLabel(it) }
    val style = MaterialTheme.typography.labelLarge
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    val pad = 8.dp
    val gap = ButtonGroupDefaults.ConnectedSpaceBetween
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widths = with(density) { labels.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toDp().value } }
        val all = ConnectedFit.labelsFit(widths, maxWidth.value, 2 * pad.value, gap.value)
        Row(
            Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = groupLabel },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            options.forEachIndexed { i, o ->
                val on = o == selected
                val text = all || on
                ToggleButton(
                    checked = on,
                    onCheckedChange = { if (!on) onChoose(o) },
                    modifier = if (text) Modifier.weight(widths[i] + 2 * pad.value) else Modifier.width(48.dp),
                    colors = connectedChoiceColors(),
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = pad),
                ) {
                    if (text) {
                        Text(labels[i], style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(optionIcon(o, on), labels[i], Modifier.size(ToggleButtonDefaults.IconSize))
                    }
                }
            }
        }
    }
}

/**
 * A setting with two or three options (docs/ui-rules.md, "Two or three options"): its name, led by
 * [icon] when the rows around it have one, over the connected buttons. The one look for Bezet /
 * Beschikbaar, Per dag / week / maand and the like in settings and forms; never a drop-down.
 */
@Composable
fun <T> ConnectedRow(
    title: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    icon: ImageVector? = null,
) {
    Tile {
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        ConnectedChoice(options, selected, optionLabel, onChoose)
    }
}

/** A row that is one checkbox, with a colour dot: tapping anywhere on it toggles. [padding] lines the box up with the fields around it. */
@Composable
fun CheckRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    Row(
        modifier
            .fillMaxWidth()
            .tile(LocalTileColor.current)
            .heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        if (color != null) ColorDot(color)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One section of a filter sheet (Kalender, Taken, Tijd): its heading sits nearer its own items
 * than the section above (Wim, 2026-12-05). [list] = rows of checkboxes, 48dp each with no gap;
 * otherwise chips or buttons 8dp apart.
 */
@Composable
fun FilterSection(title: String?, list: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 8.dp)) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        }
        content()
    }
}

/**
 * The unchosen buttons get the tonal secondary container. Material's default for them is
 * surfaceContainer, the same tone as the settings tiles, so on a tile they looked like plain text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun connectedChoiceColors() =
    ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

/**
 * Shows [label] in a plain tooltip on long press or hover over an icon-only button.
 * TooltipBox wraps the anchor in its own Box, so a parent-scope modifier such as align() goes on an outer Box.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconTooltip(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
            content = content,
        )
    }
}


/**
 * Up and down arrows at the end of a row: the one way to set an order in the app (Wim, 2026-12-16),
 * right where the list is, no order page and no drag handle. [up] or [down] null: the row is
 * already at that end, the arrow shows greyed out.
 */
@Composable
fun MoveArrows(up: (() -> Unit)?, down: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { up?.invoke() }, enabled = up != null) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up))
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { down?.invoke() }, enabled = down != null) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down))
        }
    }
}

/** [MoveArrows] for row [i] of [count], moving it with [onMove](from, to); nothing with one row. */
@Composable
fun MoveArrows(i: Int, count: Int, onMove: (Int, Int) -> Unit) {
    if (count < 2) return
    MoveArrows(up = if (i > 0) ({ onMove(i, i - 1) }) else null, down = if (i < count - 1) ({ onMove(i, i + 1) }) else null)
}
