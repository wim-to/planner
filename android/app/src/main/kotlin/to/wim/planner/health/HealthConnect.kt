package to.wim.planner.health

import android.content.Context
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.feature.ExperimentalMindfulnessSessionApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MindfulnessSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import to.wim.planner.data.model.HcData
import to.wim.planner.data.model.HcSession
import to.wim.planner.data.model.HealthLinks
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * Health Connect on this phone (docs/planner-spec.md, "Routines", "Automatisch afvinken"): whether
 * it is there, which read permissions Planner has, and what it logged. Planner only reads; it
 * never writes to Health Connect.
 */
@OptIn(ExperimentalMindfulnessSessionApi::class)
object HealthConnect {
    /** Not on this phone ([UNAVAILABLE]), needs an update from the Play Store ([UPDATE]) or ready ([AVAILABLE]). */
    enum class Status { UNAVAILABLE, UPDATE, AVAILABLE }

    fun status(ctx: Context): Status = when (runCatching { HealthConnectClient.getSdkStatus(ctx) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)) {
        HealthConnectClient.SDK_AVAILABLE -> Status.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Status.UPDATE
        else -> Status.UNAVAILABLE
    }

    fun client(ctx: Context): HealthConnectClient = HealthConnectClient.getOrCreate(ctx)

    private val RECORDS: Map<String, KClass<out Record>> = mapOf(
        "exercise" to ExerciseSessionRecord::class,
        "steps" to StepsRecord::class,
        "water" to HydrationRecord::class,
        "mindfulness" to MindfulnessSessionRecord::class,
        "sleep" to SleepSessionRecord::class,
    )

    /** The read permission of each kind of link ([HealthLinks.KINDS]). */
    fun permission(kind: String): String = HealthPermission.getReadPermission(RECORDS.getValue(kind))

    /** Reading while Planner is not on screen (the refresh about every 15 minutes). */
    const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    /** Reading what was logged more than 30 days before Planner first got a permission ("Geschiedenis ophalen"). */
    const val HISTORY = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    /** What to ask for [kinds]: their read permissions and, where Health Connect has them, reading in the background and the history. */
    fun permissionsFor(ctx: Context, kinds: Collection<String>): Set<String> =
        kinds.filter { it in RECORDS && supports(ctx, it) }.map(::permission).toSet() +
            (if (backgroundSupported(ctx)) setOf(BACKGROUND) else emptySet()) +
            (if (historySupported(ctx)) setOf(HISTORY) else emptySet())

    /** Every permission Planner reads with: all its kinds at once, the background and the history (Wim, 2026-12-16). */
    fun allPermissions(ctx: Context): Set<String> = permissionsFor(ctx, HealthLinks.KINDS)

    /** The permissions Planner has; empty when Health Connect is not there. */
    suspend fun granted(ctx: Context): Set<String> =
        if (status(ctx) != Status.AVAILABLE) emptySet() else runCatching { client(ctx).permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    private fun feature(ctx: Context, f: Int): Boolean =
        status(ctx) == Status.AVAILABLE && runCatching { client(ctx).features.getFeatureStatus(f) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE }.getOrDefault(false)

    fun backgroundSupported(ctx: Context): Boolean = feature(ctx, HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)

    fun historySupported(ctx: Context): Boolean = feature(ctx, HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)

    /** Mindfulness sessions are newer than the rest: only where this phone's Health Connect has them. */
    fun supports(ctx: Context, kind: String): Boolean = kind != "mindfulness" || feature(ctx, HealthConnectFeatures.FEATURE_MINDFULNESS_SESSION)

    /** Takes every permission back ("Verbinding verbreken"). */
    suspend fun revokeAll(ctx: Context) {
        if (status(ctx) == Status.AVAILABLE) runCatching { client(ctx).permissionController.revokeAllPermissions() }
    }

    /** Health Connect's own screen, where its permissions for Planner can be changed. */
    fun settingsIntent(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

    /** Health Connect's training types by key ([HealthLinks.EXERCISE_TYPES]). */
    val EXERCISE_TYPES: Map<String, Int> = mapOf(
        "running" to ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        "running_treadmill" to ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL,
        "walking" to ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
        "hiking" to ExerciseSessionRecord.EXERCISE_TYPE_HIKING,
        "biking" to ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        "biking_stationary" to ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
        "swimming_pool" to ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        "swimming_open_water" to ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
        "rowing" to ExerciseSessionRecord.EXERCISE_TYPE_ROWING,
        "rowing_machine" to ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE,
        "elliptical" to ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL,
        "stair_climbing" to ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING,
        "stair_climbing_machine" to ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE,
        "skating" to ExerciseSessionRecord.EXERCISE_TYPE_SKATING,
        "ice_skating" to ExerciseSessionRecord.EXERCISE_TYPE_ICE_SKATING,
        "paddling" to ExerciseSessionRecord.EXERCISE_TYPE_PADDLING,
        "wheelchair" to ExerciseSessionRecord.EXERCISE_TYPE_WHEELCHAIR,
        "strength_training" to ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        "weightlifting" to ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
        "calisthenics" to ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
        "high_intensity_interval_training" to ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING,
        "boot_camp" to ExerciseSessionRecord.EXERCISE_TYPE_BOOT_CAMP,
        "exercise_class" to ExerciseSessionRecord.EXERCISE_TYPE_EXERCISE_CLASS,
        "gymnastics" to ExerciseSessionRecord.EXERCISE_TYPE_GYMNASTICS,
        "yoga" to ExerciseSessionRecord.EXERCISE_TYPE_YOGA,
        "pilates" to ExerciseSessionRecord.EXERCISE_TYPE_PILATES,
        "stretching" to ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING,
        "guided_breathing" to ExerciseSessionRecord.EXERCISE_TYPE_GUIDED_BREATHING,
        "dancing" to ExerciseSessionRecord.EXERCISE_TYPE_DANCING,
        "martial_arts" to ExerciseSessionRecord.EXERCISE_TYPE_MARTIAL_ARTS,
        "boxing" to ExerciseSessionRecord.EXERCISE_TYPE_BOXING,
        "fencing" to ExerciseSessionRecord.EXERCISE_TYPE_FENCING,
        "soccer" to ExerciseSessionRecord.EXERCISE_TYPE_SOCCER,
        "tennis" to ExerciseSessionRecord.EXERCISE_TYPE_TENNIS,
        "badminton" to ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON,
        "squash" to ExerciseSessionRecord.EXERCISE_TYPE_SQUASH,
        "racquetball" to ExerciseSessionRecord.EXERCISE_TYPE_RACQUETBALL,
        "table_tennis" to ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS,
        "basketball" to ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL,
        "volleyball" to ExerciseSessionRecord.EXERCISE_TYPE_VOLLEYBALL,
        "handball" to ExerciseSessionRecord.EXERCISE_TYPE_HANDBALL,
        "baseball" to ExerciseSessionRecord.EXERCISE_TYPE_BASEBALL,
        "softball" to ExerciseSessionRecord.EXERCISE_TYPE_SOFTBALL,
        "cricket" to ExerciseSessionRecord.EXERCISE_TYPE_CRICKET,
        "rugby" to ExerciseSessionRecord.EXERCISE_TYPE_RUGBY,
        "football_american" to ExerciseSessionRecord.EXERCISE_TYPE_FOOTBALL_AMERICAN,
        "football_australian" to ExerciseSessionRecord.EXERCISE_TYPE_FOOTBALL_AUSTRALIAN,
        "ice_hockey" to ExerciseSessionRecord.EXERCISE_TYPE_ICE_HOCKEY,
        "roller_hockey" to ExerciseSessionRecord.EXERCISE_TYPE_ROLLER_HOCKEY,
        "water_polo" to ExerciseSessionRecord.EXERCISE_TYPE_WATER_POLO,
        "golf" to ExerciseSessionRecord.EXERCISE_TYPE_GOLF,
        "frisbee_disc" to ExerciseSessionRecord.EXERCISE_TYPE_FRISBEE_DISC,
        "rock_climbing" to ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING,
        "skiing" to ExerciseSessionRecord.EXERCISE_TYPE_SKIING,
        "snowboarding" to ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING,
        "snowshoeing" to ExerciseSessionRecord.EXERCISE_TYPE_SNOWSHOEING,
        "surfing" to ExerciseSessionRecord.EXERCISE_TYPE_SURFING,
        "sailing" to ExerciseSessionRecord.EXERCISE_TYPE_SAILING,
        "scuba_diving" to ExerciseSessionRecord.EXERCISE_TYPE_SCUBA_DIVING,
        "paragliding" to ExerciseSessionRecord.EXERCISE_TYPE_PARAGLIDING,
        "other_workout" to ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT,
    )
    private val EXERCISE_KEYS: Map<Int, String> = EXERCISE_TYPES.entries.associate { (k, v) -> v to k }

    private fun local(i: Instant, zone: ZoneId): LocalDateTime = LocalDateTime.ofInstant(i, zone)

    private suspend fun <T : Record> all(c: HealthConnectClient, type: KClass<T>, filter: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val r = c.readRecords(ReadRecordsRequest(type, filter, pageToken = token))
            out += r.records
            token = r.pageToken
        } while (token != null && out.size < 2000)
        return out
    }

    /**
     * What Health Connect logged from [from] until now, for [kinds] whose permission is in
     * [granted] (the others stay empty). Steps and water are summed per day (Health Connect leaves
     * out what two apps both logged).
     */
    suspend fun read(ctx: Context, kinds: Set<String>, granted: Set<String>, from: LocalDate, zone: ZoneId): HcData {
        val c = client(ctx)
        val start = from.atStartOfDay()
        val end = LocalDateTime.now(zone).plusMinutes(1)
        val filter = TimeRangeFilter.between(start.atZone(zone).toInstant(), end.atZone(zone).toInstant())
        fun can(kind: String) = kind in kinds && permission(kind) in granted && supports(ctx, kind)
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(end.toLocalDate()) }.toList()
        suspend fun <T : Any> perDay(metric: AggregateMetric<T>, value: (T) -> Double): Map<LocalDate, Double> =
            days.associateWith { d ->
                val r = c.aggregate(AggregateRequest(setOf(metric), TimeRangeFilter.between(d.atStartOfDay(), d.plusDays(1).atStartOfDay())))
                r[metric]?.let(value) ?: 0.0
            }
        return HcData(
            exercise = if (can("exercise")) all(c, ExerciseSessionRecord::class, filter).map {
                HcSession(it.metadata.id, local(it.startTime, zone), local(it.endTime, zone), EXERCISE_KEYS[it.exerciseType] ?: "other_workout")
            } else emptyList(),
            mindfulness = if (can("mindfulness")) all(c, MindfulnessSessionRecord::class, filter).map { HcSession(it.metadata.id, local(it.startTime, zone), local(it.endTime, zone)) } else emptyList(),
            sleep = if (can("sleep")) all(c, SleepSessionRecord::class, filter).map { HcSession(it.metadata.id, local(it.startTime, zone), local(it.endTime, zone)) } else emptyList(),
            steps = if (can("steps")) perDay(StepsRecord.COUNT_TOTAL) { it.toDouble() }.mapValues { it.value.toLong() } else emptyMap(),
            water = if (can("water")) perDay(HydrationRecord.VOLUME_TOTAL) { it.inMilliliters } else emptyMap(),
        )
    }
}
