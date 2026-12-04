package to.wim.planner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Chips that wrap onto more rows, 8dp apart both ways (Material 3). A 32dp chip normally takes a
 * 48dp touch area, which put 24dp between wrapped rows; here the touch area is 40dp, so the rows
 * touch areas meet and the chips themselves sit 8dp apart.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
        FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
