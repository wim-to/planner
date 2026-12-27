package to.wim.planner.ui.components

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import to.wim.planner.R
import to.wim.planner.data.model.Weather
import to.wim.planner.data.model.WeatherInfo
import to.wim.planner.viewmodel.PlannerViewModel

private const val OPEN_METEO = "https://open-meteo.com/"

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
 * The weather of an opened event, project time or planned routine ([Weather]), asked again a moment after
 * its time or place changes; null while there is none to show. Windows: WeatherLine.jsx.
 */
@Composable
fun rememberWeather(vm: PlannerViewModel, item: Weather.Item?, home: String): WeatherInfo? {
    val search = vm.repo.weather ?: return null
    val now by vm.minute.collectAsState()
    val query = item?.let { Weather.query(it, home, now, ZoneId.systemDefault()) }
    val first = remember { query }
    // The answer with the question it belongs to: never the weather of the time or place before a change.
    var answer by remember { mutableStateOf<Pair<JsonObject, WeatherInfo?>?>(null) }
    LaunchedEffect(query) {
        if (query == null) return@LaunchedEffect
        if (query != first) delay(Weather.SETTLE_MS)
        answer = query to search.get(query)
    }
    return answer?.takeIf { it.first == query }?.second?.takeIf { weatherIcon(it.kind, it.day) != null }
}

@Composable
private fun rainText(w: WeatherInfo): String? = w.rain?.let { stringResource(if (w.kind == "snow") R.string.weather_snow_chance else R.string.weather_rain_chance, it) }

/** Opens the weather app where and when [shown] is for, else the website (openWeather). */
private fun Context.openWeather(shown: Collection<Pair<WeatherInfo, Weather.Item>>) {
    val ahead = Weather.dayAhead(shown.map { it.second }, System.currentTimeMillis(), ZoneId.systemDefault())
    openWeather(Weather.appLink(shown.map { it.first }, ahead), ahead, OPEN_METEO)
}

/** Opens Expressive Weather at the place and day of [w], or null on a phone without it: then the weather is only text (Wim, 2026-12-27). */
@Composable
private fun weatherTap(w: WeatherInfo, item: Weather.Item?): (() -> Unit)? {
    val context = LocalContext.current
    val installed = remember(context) { context.hasWeatherApp() }
    if (!installed || item == null) return null
    return { context.openWeather(listOf(w to item)) }
}

/** The weather at the end of a planned moment's row: "8° · 70%"; a screen reader hears it in words. A tap: [weatherTap]. */
@Composable
fun WeatherTag(w: WeatherInfo, item: Weather.Item?) {
    val (icon, name) = weatherIcon(w.kind, w.day) ?: return
    val words = listOfNotNull(stringResource(name), "${w.temp}°", rainText(w)).joinToString(", ")
    val tap = weatherTap(w, item)
    // As high as the day beside it, so it is easy to hit without opening the day.
    val open = if (tap == null) Modifier.padding(vertical = 4.dp) else Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = stringResource(R.string.open_in_weather_app), role = Role.Button, onClick = tap).heightIn(min = 48.dp).padding(horizontal = 8.dp)
    Row(open.clearAndSetSemantics { contentDescription = words }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(listOfNotNull("${w.temp}°", w.rain?.let { "$it%" }).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The weather of an event or project time, a row under its times: they already end their rows. A tap: [weatherTap]. */
@Composable
fun WeatherRow(w: WeatherInfo, item: Weather.Item?) {
    val (icon, name) = weatherIcon(w.kind, w.day) ?: return
    FormRow(null, leading = { Icon(icon, stringResource(name), tint = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = weatherTap(w, item), onClickLabel = stringResource(R.string.open_in_weather_app)) {
        Text(listOfNotNull("${w.temp}°", rainText(w)).joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Once under a card with weather ([shown], at least one): which place it is for, and Open-Meteo's name, as its licence asks (CC BY
 * 4.0). A tap opens the weather app there, at the day (openWeather), or Open-Meteo's website without it.
 */
@Composable
fun WeatherSource(shown: Collection<Pair<WeatherInfo, Weather.Item>>) {
    val context = LocalContext.current
    val place = shown.firstOrNull()?.first?.place.orEmpty()
    Text(
        (if (place.isEmpty()) "" else stringResource(R.string.weather_for, place) + " · ") + "Open-Meteo",
        Modifier.padding(horizontal = 32.dp).clickable(role = Role.Button) { context.openWeather(shown) }.minimumInteractiveComponentSize().wrapContentHeight(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
