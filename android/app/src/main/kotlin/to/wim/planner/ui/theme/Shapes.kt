package to.wim.planner.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** App-level containers on top of Material's shape scale. */
object AppShapes {
    /** Banners and grouped content. */
    val Group = RoundedCornerShape(24.dp)

    /** Tiles and highlighted rows. */
    val Item = RoundedCornerShape(20.dp)

    /** A group of tiles: the outer corners of its first and last row. */
    val Tiles = RoundedCornerShape(20.dp)

    /** One tile inside a group: the small corners where two rows meet. */
    val Tile = RoundedCornerShape(4.dp)

    /** Blocks in the calendar grid: small corners, so a 15-minute block still reads as a block. */
    val Block = RoundedCornerShape(6.dp)
}

/**
 * A tile's corners by its place in a list of [count] rows: large where the group begins and
 * ends, small where two rows meet.
 */
fun tileShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index <= 0) 20.dp else 4.dp
    val bottom = if (index >= count - 1) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
