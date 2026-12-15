package to.wim.planner.data.model

/**
 * The names of the routines and log databases in Notion (docs/planner-spec.md, "Routines"): the
 * columns, the select options and the day names, in each of the app's languages. A new database is
 * made in the app's language; a chosen one is read and written in the language its columns are in,
 * so a database made in Dutch keeps working when the app speaks English. Options are read in any
 * language. The same table is in windows/src/lib/routineNames.js (its test compares the two).
 */
data class RoutineCols(
    val name: String,
    val icon: String,
    val times: String,
    val repeat: String,
    val days: String,
    val every: String,
    val from: String,
    val count: String,
    val period: String,
    val always: String,
    val remind: String,
    val keep: String,
    val paused: String,
    /** Optional: the Health Connect link ([HealthLinks]). Added to the database when a routine first gets one. */
    val hc: String,
    /**
     * The routine's project (a select holding the project's name; redesign step 3, 2026-12-15). The
     * one-time move renames the old Categorie column to it ([RoutineMove]); added when the first
     * value is written.
     */
    val project: String,
    /** Optional, the routine's supply (Voorraad): added to the database when a routine first gets one. */
    val stock: String,
    val unit: String,
    val per: String,
    val pack: String,
    val warnLeft: String,
    val warnDays: String,
    /** Optional: how long a planned moment lasts in the calendar (minutes). Added when a routine first gets one. */
    val minutes: String,
) {
    val all get() = listOf(name, icon, times, repeat, days, every, from, count, period, always, remind, keep, paused, hc, project, stock, unit, per, pack, warnLeft, warnDays, minutes)

    /** The supply columns. */
    val supply get() = listOf(stock, unit, per, pack, warnLeft, warnDays)
}

data class LogCols(val name: String, val routine: String, val moment: String, val status: String, val count: String, val hc: String) {
    val all get() = listOf(name, routine, moment, status, count, hc)
}

data class RoutineVocab(
    val props: RoutineCols,
    val log: LogCols,
    val repeat: Map<String, String>,
    val period: Map<String, String>,
    val state: Map<String, String>,
    val days: List<String>,
)

object RoutineNames {
    /** Dutch first: the names before 2026-12-14 were Dutch only, so a tie reads as Dutch. */
    val VOCABS: Map<String, RoutineVocab> = linkedMapOf(
        "nl" to RoutineVocab(
            props = RoutineCols("Naam", "Icoon", "Tijden", "Herhalen", "Dagen", "Om de", "Vanaf", "Aantal", "Periode", "Altijd inplannen", "Herinneren", "Blijven herinneren", "Gepauzeerd", "Health Connect", "Project", "Voorraad", "Eenheid", "Per keer", "Verpakking", "Waarschuwen bij", "Waarschuwen dagen", "Duur"),
            log = LogCols("Naam", "Routine", "Moment", "Status", "Aantal", "Health Connect"),
            repeat = mapOf("daily" to "Elke dag", "days" to "Bepaalde dagen", "every" to "Om de X dagen", "count" to "X keer per periode"),
            period = mapOf("day" to "Dag", "week" to "Week", "month" to "Maand"),
            state = mapOf("done" to "Gedaan", "planned" to "Ingepland", "skipped" to "Overgeslagen"),
            days = listOf("Ma", "Di", "Wo", "Do", "Vr", "Za", "Zo"),
        ),
        "en" to RoutineVocab(
            props = RoutineCols("Name", "Icon", "Times", "Repeat", "Days", "Every", "From", "Count", "Period", "Always plan", "Remind", "Keep reminding", "Paused", "Health Connect", "Project", "Stock", "Unit", "Per time", "Pack size", "Warn at", "Warn days", "Duration"),
            log = LogCols("Name", "Routine", "Moment", "Status", "Count", "Health Connect"),
            repeat = mapOf("daily" to "Every day", "days" to "Certain days", "every" to "Every X days", "count" to "X times per period"),
            period = mapOf("day" to "Day", "week" to "Week", "month" to "Month"),
            state = mapOf("done" to "Done", "planned" to "Planned", "skipped" to "Skipped"),
            days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        ),
        "fr" to RoutineVocab(
            props = RoutineCols("Nom", "Icône", "Heures", "Répétition", "Jours", "Tous les", "À partir du", "Nombre de fois", "Période", "Toujours planifier", "Rappel", "Rappeler encore", "En pause", "Health Connect", "Projet", "Stock", "Unité", "Par prise", "Conditionnement", "Alerte à", "Alerte jours", "Durée"),
            log = LogCols("Nom", "Routine", "Moment", "Statut", "Nombre", "Health Connect"),
            repeat = mapOf("daily" to "Tous les jours", "days" to "Certains jours", "every" to "Tous les X jours", "count" to "X fois par période"),
            period = mapOf("day" to "Jour", "week" to "Semaine", "month" to "Mois"),
            state = mapOf("done" to "Fait", "planned" to "Planifié", "skipped" to "Ignoré"),
            days = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"),
        ),
        "de" to RoutineVocab(
            props = RoutineCols("Name", "Symbol", "Uhrzeiten", "Wiederholen", "Tage", "Alle", "Ab", "Anzahl", "Zeitraum", "Immer einplanen", "Erinnern", "Weiter erinnern", "Pausiert", "Health Connect", "Projekt", "Vorrat", "Einheit", "Pro Mal", "Packungsgröße", "Warnen bei", "Warnen Tage", "Dauer"),
            log = LogCols("Name", "Routine", "Zeitpunkt", "Status", "Anzahl", "Health Connect"),
            repeat = mapOf("daily" to "Jeden Tag", "days" to "Bestimmte Tage", "every" to "Alle X Tage", "count" to "X-mal pro Zeitraum"),
            period = mapOf("day" to "Tag", "week" to "Woche", "month" to "Monat"),
            state = mapOf("done" to "Erledigt", "planned" to "Eingeplant", "skipped" to "Übersprungen"),
            days = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"),
        ),
        "es" to RoutineVocab(
            props = RoutineCols("Nombre", "Icono", "Horas", "Repetir", "Días", "Cada", "Desde", "Veces", "Periodo", "Planificar siempre", "Recordar", "Seguir recordando", "En pausa", "Health Connect", "Proyecto", "Existencias", "Unidad", "Por vez", "Envase", "Avisar con", "Avisar días", "Duración"),
            log = LogCols("Nombre", "Rutina", "Momento", "Estado", "Cantidad", "Health Connect"),
            repeat = mapOf("daily" to "Cada día", "days" to "Ciertos días", "every" to "Cada X días", "count" to "X veces por periodo"),
            period = mapOf("day" to "Día", "week" to "Semana", "month" to "Mes"),
            state = mapOf("done" to "Hecho", "planned" to "Planificado", "skipped" to "Omitido"),
            days = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom"),
        ),
        "it" to RoutineVocab(
            props = RoutineCols("Nome", "Icona", "Orari", "Ripeti", "Giorni", "Ogni", "Dal", "Volte", "Periodo", "Pianifica sempre", "Ricorda", "Continua a ricordare", "In pausa", "Health Connect", "Progetto", "Scorta", "Unità", "Per volta", "Confezione", "Avvisa a", "Avvisa giorni", "Durata"),
            log = LogCols("Nome", "Routine", "Momento", "Stato", "Quantità", "Health Connect"),
            repeat = mapOf("daily" to "Ogni giorno", "days" to "Alcuni giorni", "every" to "Ogni X giorni", "count" to "X volte per periodo"),
            period = mapOf("day" to "Giorno", "week" to "Settimana", "month" to "Mese"),
            state = mapOf("done" to "Fatto", "planned" to "Pianificato", "skipped" to "Saltato"),
            days = listOf("Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom"),
        ),

    )

    val NL: RoutineVocab = VOCABS.getValue("nl")

    /**
     * The name the routines database's select column had before routine categories became projects,
     * in each language (Categorie, Category, ...): still read until the one-time move renames it
     * ([RoutineMove.columnRename]).
     */
    val OLD_CATEGORY: List<String> = listOf("Categorie", "Category", "Catégorie", "Kategorie", "Categoría", "Categoria")

    /** The names in [lang] (a bundled language such as "en"); Dutch for any other value. */
    fun forLang(lang: String?): RoutineVocab = VOCABS[lang] ?: NL

    /**
     * The names a database uses: the language whose columns of the routines ([log] false) or log
     * database it has the most of, by [names] (its column names); [fallback] when none match.
     */
    fun detect(log: Boolean, names: Collection<String>, fallback: RoutineVocab = NL): RoutineVocab {
        val have = names.toSet()
        var best: RoutineVocab? = null
        var score = 0
        for (v in VOCABS.values) {
            val n = (if (log) v.log.all else v.props.all).count { it in have }
            if (n > score) {
                best = v
                score = n
            }
        }
        return best ?: fallback
    }

    /** The key of an option [name] read in any language; [fallback] when unknown. */
    fun optionKey(field: (RoutineVocab) -> Map<String, String>, name: String?, fallback: String): String =
        VOCABS.values.firstNotNullOfOrNull { v -> field(v).entries.firstOrNull { it.value == name }?.key } ?: fallback

    /** ISO day 1-7 of a day [name] in any language; 0 when unknown. */
    fun dayNumber(name: String?): Int = VOCABS.values.firstNotNullOfOrNull { v -> v.days.indexOf(name).takeIf { it >= 0 }?.plus(1) } ?: 0
}
