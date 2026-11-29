package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.Format
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate

/**
 * The month that folds out under the title, as in Google Calendar (Wim, 2026-11-29): a tap on a
 * day goes there, the arrows show another month. Six weeks, so it never changes height.
 */
@Composable
fun MiniMonth(selected: LocalDate, today: LocalDate, weekStart: Int, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var month by remember(selected) { mutableStateOf(selected.withDayOfMonth(1)) }
    val days = CalendarRange.days(CalView.MONTH, month, weekStart)
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 420.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Format.monthYear(month), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.previous)) }
                IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.next)) }
            }
            Row(Modifier.fillMaxWidth()) {
                days.take(7).forEach { d ->
                    Text(
                        Format.dayShort(d).take(1).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    )
                }
            }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { d ->
                        val isSelected = d == selected
                        val inMonth = d.month == month.month
                        Box(Modifier.weight(1f).height(40.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(36.dp)
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            d == today -> MaterialTheme.colorScheme.primaryContainer
                                            else -> Color.Transparent
                                        },
                                        CircleShape,
                                    )
                                    .clickable(role = Role.Button) { onPick(d) }
                                    .semantics {
                                        contentDescription = Format.dayLong(d)
                                        this.selected = isSelected
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    d.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (d == today) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        isSelected -> MaterialTheme.colorScheme.onPrimary
                                        d == today -> MaterialTheme.colorScheme.onPrimaryContainer
                                        inMonth -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
