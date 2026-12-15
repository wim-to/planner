package to.wim.planner.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Recycling
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The icons a compact calendar can take (the keys of DayLabels.ICONS, the same on Windows:
 * components/compactIcons.jsx), on the phone and on the watch.
 */
object CompactIcons {
    private val ALL: Map<String, ImageVector> = mapOf(
        "cake" to Icons.Outlined.Cake,
        "flag" to Icons.Outlined.Flag,
        "celebration" to Icons.Outlined.Celebration,
        "gift" to Icons.Outlined.Redeem,
        "school" to Icons.Outlined.School,
        "beach" to Icons.Outlined.BeachAccess,
        "recycle" to Icons.Outlined.Recycling,
        "trash" to Icons.Outlined.Delete,
        "sport" to Icons.Outlined.SportsSoccer,
        "fitness" to Icons.Outlined.FitnessCenter,
        "music" to Icons.Outlined.MusicNote,
        "ticket" to Icons.Outlined.ConfirmationNumber,
        "star" to Icons.Outlined.StarOutline,
        "heart" to Icons.Outlined.FavoriteBorder,
        "pets" to Icons.Outlined.Pets,
        "people" to Icons.Outlined.Groups,
        "health" to Icons.Outlined.MedicalServices,
        "money" to Icons.Outlined.Payments,
        "food" to Icons.Outlined.Restaurant,
        "leaf" to Icons.Outlined.Eco,
        "tree" to Icons.Outlined.Park,
        "car" to Icons.Outlined.DirectionsCar,
        "luggage" to Icons.Outlined.Luggage,
        "event" to Icons.Outlined.Event,
    )

    /** The keys in the order the icon picker shows them. */
    val KEYS: List<String> = ALL.keys.toList()

    /** The icon of [key]; the calendar icon for an unknown one. */
    fun of(key: String?): ImageVector = ALL[key] ?: Icons.Outlined.Event
}
