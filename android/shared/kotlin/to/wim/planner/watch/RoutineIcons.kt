package to.wim.planner.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Bed
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Recycling
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The icons a routine can take (the keys of Routines.ICONS, the same on Windows: components/Routines.jsx),
 * on the phone and on the watch.
 */
object RoutineIcons {
    private val ALL: Map<String, ImageVector> = mapOf(
        "pill" to Icons.Outlined.Medication,
        "drop" to Icons.Outlined.WaterDrop,
        "health" to Icons.Outlined.MedicalServices,
        "fitness" to Icons.Outlined.FitnessCenter,
        "run" to Icons.AutoMirrored.Outlined.DirectionsRun,
        "food" to Icons.Outlined.Restaurant,
        "bed" to Icons.Outlined.Bed,
        "moon" to Icons.Outlined.Bedtime,
        "plant" to Icons.Outlined.LocalFlorist,
        "leaf" to Icons.Outlined.Eco,
        "pets" to Icons.Outlined.Pets,
        "broom" to Icons.Outlined.CleaningServices,
        "trash" to Icons.Outlined.Delete,
        "recycle" to Icons.Outlined.Recycling,
        "book" to Icons.AutoMirrored.Outlined.MenuBook,
        "money" to Icons.Outlined.Payments,
        "save" to Icons.Outlined.Backup,
        "car" to Icons.Outlined.DirectionsCar,
        "heart" to Icons.Outlined.FavoriteBorder,
        "star" to Icons.Outlined.StarOutline,
        "people" to Icons.Outlined.Groups,
        "music" to Icons.Outlined.MusicNote,
        "repeat" to Icons.Outlined.Repeat,
        "event" to Icons.Outlined.Event,
    )

    /** The keys in the order the icon picker shows them. */
    val KEYS: List<String> = ALL.keys.toList()

    /** The icon of [key]; the repeat arrows for none or an unknown one. */
    fun of(key: String?): ImageVector = ALL[key] ?: Icons.Outlined.Repeat
}
