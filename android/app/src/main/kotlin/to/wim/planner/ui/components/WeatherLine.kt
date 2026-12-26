package to.wim.planner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FilterDrama
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import to.wim.planner.R
import to.wim.planner.data.model.Weather
import to.wim.planner.data.model.WeatherInfo
import to.wim.planner.viewmodel.PlannerViewModel

/** The icon and the name of each kind the server answers (worker/src/weather.js, kindOf); null: one this app doesn't know. */
private fun weatherIcon(kind: String, day: Boolean): Pair<ImageVector, Int>? = when (kind) {
    "clear" -> (if (day) Icons.Outlined.WbSunny else Icons.Outlined.Bedtime) to R.string.weather_clear
    "partly" -> (if (day) Icons.Outlined.FilterDrama else Icons.Outlined.NightsStay) to R.string.weather_partly
    "cloudy" -> Icons.Outlined.Cloud to R.string.weather_cloudy
    "fog" -> Icons.Outlined.BlurOn to R.string.weather_fog
    "rain" -> Icons.Outlined.Umbrella to R.string.weather_rain
    "snow" -> Icons.Outlined.AcUnit to R.string.weather_snow
    "storm" -> Icons.Outlined.Thunderstorm to R.string.weather_storm
    else -> null
}

/**
 * The weather of an opened event, project time or planned routine, one row of its date tile: icon,
 * temperature, chance of rain and the place ([Weather]). Without an answer there is no row at all.
 * Windows: WeatherLine.jsx.
 */
@Composable
fun WeatherLine(vm: PlannerViewModel, item: Weather.Item?, home: String) {
    val search = vm.repo.weather ?: return
    val now by vm.minute.collectAsState()
    val context = LocalContext.current
    val query = item?.let { Weather.query(it, home, now, ZoneId.systemDefault()) }
    val first = remember { query }
    // The answer with the question it belongs to: never the weather of the time or place before a change.
    var answer by remember { mutableStateOf<Pair<JsonObject, WeatherInfo?>?>(null) }
    LaunchedEffect(query) {
        if (query == null) return@LaunchedEffect
        if (query != first) delay(Weather.SETTLE_MS)
        answer = query to search.get(query)
    }
    val w = answer?.takeIf { it.first == query }?.second ?: return
    val (icon, name) = weatherIcon(w.kind, w.day) ?: return
    val rain = w.rain?.let { stringResource(if (w.kind == "snow") R.string.weather_snow_chance else R.string.weather_rain_chance, it) }
    FormRow(null, leading = { Icon(icon, stringResource(name), tint = MaterialTheme.colorScheme.onSurfaceVariant) }) {
        Text(listOfNotNull("${w.temp}°", rain, w.place.ifEmpty { null }).joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        // Open-Meteo's licence (CC BY 4.0) asks for its name with a link beside the data.
        Text(
            "Open-Meteo",
            Modifier.clickable(role = Role.Button) { context.openWeb("https://open-meteo.com/") }.minimumInteractiveComponentSize().wrapContentHeight(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
