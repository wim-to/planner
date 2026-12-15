package to.wim.planner.ui.routines

import to.wim.planner.R

/** The names of Health Connect's kinds, groups and training types ([to.wim.planner.data.model.HealthLinks]). */
object HealthNames {
    private val TYPES: Map<String, Int> = mapOf(
        "running" to R.string.hc_type_running,
        "running_treadmill" to R.string.hc_type_running_treadmill,
        "walking" to R.string.hc_type_walking,
        "hiking" to R.string.hc_type_hiking,
        "biking" to R.string.hc_type_biking,
        "biking_stationary" to R.string.hc_type_biking_stationary,
        "swimming_pool" to R.string.hc_type_swimming_pool,
        "swimming_open_water" to R.string.hc_type_swimming_open_water,
        "rowing" to R.string.hc_type_rowing,
        "rowing_machine" to R.string.hc_type_rowing_machine,
        "elliptical" to R.string.hc_type_elliptical,
        "stair_climbing" to R.string.hc_type_stair_climbing,
        "stair_climbing_machine" to R.string.hc_type_stair_climbing_machine,
        "skating" to R.string.hc_type_skating,
        "ice_skating" to R.string.hc_type_ice_skating,
        "paddling" to R.string.hc_type_paddling,
        "wheelchair" to R.string.hc_type_wheelchair,
        "strength_training" to R.string.hc_type_strength_training,
        "weightlifting" to R.string.hc_type_weightlifting,
        "calisthenics" to R.string.hc_type_calisthenics,
        "high_intensity_interval_training" to R.string.hc_type_high_intensity_interval_training,
        "boot_camp" to R.string.hc_type_boot_camp,
        "exercise_class" to R.string.hc_type_exercise_class,
        "gymnastics" to R.string.hc_type_gymnastics,
        "yoga" to R.string.hc_type_yoga,
        "pilates" to R.string.hc_type_pilates,
        "stretching" to R.string.hc_type_stretching,
        "guided_breathing" to R.string.hc_type_guided_breathing,
        "dancing" to R.string.hc_type_dancing,
        "martial_arts" to R.string.hc_type_martial_arts,
        "boxing" to R.string.hc_type_boxing,
        "fencing" to R.string.hc_type_fencing,
        "soccer" to R.string.hc_type_soccer,
        "tennis" to R.string.hc_type_tennis,
        "badminton" to R.string.hc_type_badminton,
        "squash" to R.string.hc_type_squash,
        "racquetball" to R.string.hc_type_racquetball,
        "table_tennis" to R.string.hc_type_table_tennis,
        "basketball" to R.string.hc_type_basketball,
        "volleyball" to R.string.hc_type_volleyball,
        "handball" to R.string.hc_type_handball,
        "baseball" to R.string.hc_type_baseball,
        "softball" to R.string.hc_type_softball,
        "cricket" to R.string.hc_type_cricket,
        "rugby" to R.string.hc_type_rugby,
        "football_american" to R.string.hc_type_football_american,
        "football_australian" to R.string.hc_type_football_australian,
        "ice_hockey" to R.string.hc_type_ice_hockey,
        "roller_hockey" to R.string.hc_type_roller_hockey,
        "water_polo" to R.string.hc_type_water_polo,
        "golf" to R.string.hc_type_golf,
        "frisbee_disc" to R.string.hc_type_frisbee_disc,
        "rock_climbing" to R.string.hc_type_rock_climbing,
        "skiing" to R.string.hc_type_skiing,
        "snowboarding" to R.string.hc_type_snowboarding,
        "snowshoeing" to R.string.hc_type_snowshoeing,
        "surfing" to R.string.hc_type_surfing,
        "sailing" to R.string.hc_type_sailing,
        "scuba_diving" to R.string.hc_type_scuba_diving,
        "paragliding" to R.string.hc_type_paragliding,
        "other_workout" to R.string.hc_type_other_workout,
    )

    fun type(key: String?): Int = TYPES[key] ?: R.string.hc_type_other_workout

    fun kind(kind: String): Int = when (kind) {
        "steps" -> R.string.hc_kind_steps
        "water" -> R.string.hc_kind_water
        "mindfulness" -> R.string.hc_kind_mindfulness
        "sleep" -> R.string.hc_kind_sleep
        else -> R.string.hc_kind_exercise
    }

    fun group(group: String): Int = when (group) {
        "strength" -> R.string.hc_group_strength
        "mind" -> R.string.hc_group_mind
        "ball" -> R.string.hc_group_ball
        "outdoor" -> R.string.hc_group_outdoor
        "other" -> R.string.hc_group_other
        else -> R.string.hc_group_cardio
    }
}
