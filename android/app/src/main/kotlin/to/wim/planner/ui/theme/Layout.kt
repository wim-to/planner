package to.wim.planner.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Lists, forms, settings and text stay at most this wide on a wide window. */
val ReadableWidth = 640.dp

/** Centres the content and keeps it at most [ReadableWidth] wide. */
fun Modifier.readableWidth(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = ReadableWidth)
