# Planner: audit of user-visible text (copy)

Read-only audit, 2026-12-14, HEAD 43c6bfc. Sources: `windows/src/locales/{en-GB,nl-BE,de,fr,es,it}.js` (1133 keys each),
`android/app/src/main/res/values{,-nl,-de,-fr,-es,-it}/strings.xml`. Rules: CLAUDE.md (Shared wording, help text,
subtext), `docs/ui-rules.md`, skills `design:ux-copy` and `menselijk-schrijven`.
Scripts: `/tmp/auditscripts/keys.mjs`, `akeys.py`, `qw.py`, `qw.mjs`, `shared.mjs`, `dump.mjs`.

## Mechanical checks (clean)

- PC: all six locale files have the same 1133 keys; no `{placeholder}` mismatches.
- Android: no missing or extra string names in any `values-xx` (`nl, de, fr, es, it`); the `%n$` "mismatches" the
  script reports for fr/es/it are the extra `many` plural item, not errors.
- Untranslated English: only names, brands, colour names and sport names (Yoga, HIIT, Mindfulness…), plus one real
  case (C1). No hard-coded UI strings found in `windows/src/components` (JSX text, aria-label/title/placeholder) or
  Android `ui/` (`Text("…")`, `contentDescription = "…"`). `SLOT_HEADER = 'Tijdslot van de Planner'`
  (`windows/src/lib/planning.js:12`) is Dutch-only in Google event descriptions, but it is a data marker that every
  device matches on: leave it (synced format).
- Recent PRs (#316–#325): the removed "where it's stored" texts and question labels (Hoe vaak, Wat telt, Wie, Wat
  Planner mag lezen) are fixed in all six languages on both apps. New strings (Zoom herstellen, Moment toevoegen,
  stats.*) are consistent across both apps.

## Findings

Severity: High = breaks an explicit owner rule (CLAUDE.md / ui-rules) the owner sees; Medium = inconsistency or
parity gap a user notices; Low = polish.

### C1 English left in Dutch: snooze action (High)
- `action_snooze` (values-nl). Now: "Snooze 15 min" (en: same).
- Proposal: en "Snooze 15 min" · nl "15 min later" · de "15 Min. später" (keep) · fr "Rappel dans 15 min" (keep) ·
  es "Posponer 15 min" (keep) · it "Posticipa 15 min" (keep).
- Reason: untranslated English on a notification button the owner sees daily; "15 min later" mirrors de.

### C2 Question words as headings: onboarding (High)
- PC `onboarding.calendarsTitle`, `onboarding.tasksTitle`; Android `onboarding_calendars`, `onboarding_sources`.
  Now nl "Welke agenda’s wil je zien?" / "Welke agenda's?" and "Waar staan je taken?" (same pattern in every language).
- Proposal (both apps): calendars → en "Your calendars" · nl "Je agenda’s" · de "Deine Kalender" · fr "Vos agendas" ·
  es "Tus calendarios" · it "I tuoi calendari". Tasks → en "Your tasks" · nl "Je taken" · de "Deine Aufgaben" ·
  fr "Vos tâches" · es "Tus tareas" · it "Le tue attività".
- Reason: ui-rules "No question words as labels or headings (Wanneer, Waar, Wie, Wat, in any language)". Also makes
  the two apps say the same (PC and Android differ today).

### C3 Question word as label: ClickUp breadcrumb (Medium)
- `clickup.path` (aria-label of the breadcrumb nav, `Settings.jsx:1344`). Now nl "Waar je bent in ClickUp".
- Proposal: en "ClickUp location" · nl "Locatie in ClickUp" · de "Ort in ClickUp" · fr "Emplacement dans ClickUp" ·
  es "Ubicación en ClickUp" · it "Posizione in ClickUp".
- Reason: same rule; screen readers read it as a label.

### C4 Help text that says where data is stored (High)
- `backup.body` (PC). Now nl "Je instellingen staan al online bij je Google-account. Een bestand is handig als extra kopie."
  Proposal: en "A file is useful as an extra copy." · nl "Handig als extra kopie." · de "Praktisch als zusätzliche Kopie." ·
  fr "Pratique comme copie supplémentaire." · es "Útil como copia adicional." · it "Utile come copia in più."
- `settings.datesDeadlineOnly` / `source_dates_deadline_only` (both apps). Now nl "Planner bewaart de planning zelf. De taken staan in Taken volgens hun deadline."
  Proposal: en "The tasks show in Tasks by their deadline." · nl "De taken staan in Taken volgens hun deadline." ·
  de "Die Aufgaben stehen in Aufgaben nach ihrer Frist." · fr "Les tâches apparaissent dans Tâches selon leur échéance." ·
  es "Las tareas aparecen en Tareas según su fecha límite." · it "Le attività compaiono in Attività in base alla scadenza."
- `account.mainHint` (PC). Now nl "Je hoofdaccount is het Google-account waarmee Planner je instellingen bewaart."
  Low; keep only if "Hoofdaccount" needs a definition, else remove. If kept: en "The Google account you signed in with first." ·
  nl "Het Google-account waarmee je je eerst aanmeldde." · de "Das Google-Konto, mit dem du dich zuerst angemeldet hast." ·
  fr "Le compte Google avec lequel vous vous êtes connecté en premier." · es "La cuenta de Google con la que iniciaste sesión primero." ·
  it "L’account Google con cui hai effettuato l’accesso per primo." (verify that this is true before using it).
- Reason: owner rule from PR #318 (removed "Alleen in je eigen Notion…", "nooit in Google Agenda"); these three survived.
  Keep `gtt.warning` (security warning) and "…blijven in de bron staan" consequences.

### C5 Shared wording table not followed (High)
| Meaning | Key(s) | Now | Should be (table) |
| --- | --- | --- | --- |
| Retry | PC `common.retry`, `cal.retry`; Android `action_retry` | en "Try again", de "Erneut versuchen" | en "Retry", de "Wiederholen" (nl/fr/es/it ok) |
| Settings section | PC `settings.display`; Android `settings_display` | en "Display", fr "Affichage", es "Visualización" | en "Appearance", fr "Apparence", es "Apariencia" (nl "Weergave", de "Darstellung", it "Aspetto" ok) |
| Go to settings | PC `settings.go`; Android `time_open_settings` | en "Go to settings", es "Ir a ajustes" | en "Open settings", es "Abrir ajustes" |
| Clear | Android `action_clear` (de) | "Leeren" (PC: "Löschen") | de "Löschen" |
| Move up / down | PC `slot.up`/`slot.down`, `settings.moveUp`/`moveDown` (nl) | "Hoger"/"Lager", "{name} hoger" | nl "Omhoog"/"Omlaag", "{name} omhoog"/"{name} omlaag" (Android already uses Omhoog) |
| Reorder handle | Android `drag_to_reorder` (screen-reader label of the drag handle) | en "Drag to reorder", nl "Sleep om de volgorde te wijzigen", de "Ziehen zum Neuordnen", fr "Faire glisser pour réorganiser", es "Arrastra para reordenar", it "Trascina per riordinare" | en "Reorder" · nl "Volgorde wijzigen" · de "Neu anordnen" · fr "Réorganiser" · es "Reordenar" · it "Riordina" |
| Dynamic color supporting text | Android `dynamic_color_help` | "… (alleen op dit toestel)" in every language | exactly the table: en "Use colors from your wallpaper" · nl "Kleuren van je achtergrond gebruiken" · de "Farben deines Hintergrundbilds verwenden" · fr "Utiliser les couleurs du fond d’écran" · es "Usar los colores del fondo de pantalla" · it "Usa i colori dello sfondo" |

Note the move-up/down rows of the shared table also hold for the PC's `slot.up` ("Hoger") in a time slot.

### C6 "Bewaard" vs "Opslaan" (Medium)
- nl only, both apps: `toast.saveFailed` "Niet bewaard", `undo.eventSaved`/`notice_event_saved` "Afspraak bewaard",
  `undo.taskSaved`/`notice_task_saved` "Taak bewaard", `undo.entrySaved`/`notice_timer_saved` "Tijdregistratie bewaard",
  `offline.synced(1)`/`notice_offline_sent` "… bewaard", `offline.conflict`/`offline.gone` (+ Android) "… niet bewaard",
  `calsync.notSaved`, `timer.pageGoneBody`/`page_gone_body` "kon niet worden bewaard", `gtt.writeFailed` "niet bewaard".
  But `routines.saved` "Routine opgeslagen" and the button is "Opslaan".
- Proposal nl: "bewaard" → "opgeslagen" in all of these ("Afspraak opgeslagen", "Niet opgeslagen: {error}",
  "Je offline wijziging is niet opgeslagen.", "kon niet opgeslagen worden"). Other languages already use one verb.
- Reason: ui-rules "Opslaan (never Bewaren)"; the same action should have one word.

### C7 Begin/Einde rule: "start" and Van/Tot (Medium)
- `timer.nextDayTitle` (PC). Now nl "Einde ligt voor de start", Android `timer_next_day_title` "Het einde ligt voor het begin".
  Proposal (PC = Android): en "The end is before the start" · nl "Het einde ligt voor het begin" · de "Das Ende liegt vor dem Beginn" ·
  fr "La fin est avant le début" · es "El fin es anterior al inicio" · it "La fine è prima dell’inizio".
- `event.endBeforeStart` (PC) nl "Het einde moet na het begin liggen." vs Android `error_end_before_start` "Het einde ligt voor het begin." Pick one, e.g. Android's, in all six (values above + period).
- `period.from`/`period.to` / `period_from`/`period_to` nl "Van" / "Tot en met" (aria-labels of the period date fields).
  ui-rules: "Begin and Einde (never Starttijd / Eindtijd / Van / Tot)". Proposal: en "Start"/"End" · nl "Begin"/"Einde" ·
  de "Beginn"/"Ende" · fr "Début"/"Fin" · es "Inicio"/"Fin" · it "Inizio"/"Fine". Low if the owner sees a period as an exception.

### C8 Same concept, different words (Medium)
- Overdue: `bucket.overdue`/`group_late` "Te laat", `stats.overdue` "{n} te laat", `deadline.lateDays` "te laat", but
  date filter `filter.rangeOverdue`/`filter_range_overdue` "Voorbij" (en "Past"). Proposal: en "Overdue" · nl "Te laat" ·
  de "Überfällig" · fr "En retard" · es "Atrasadas" · it "In ritardo".
- Planned: "Ingepland" is the app's word (Niet ingepland, Alle taken zijn ingepland, routine state), but notifications say
  `notifyMsg.planning` "Gepland om {time}" and `notifyMsg.overdue`/`notify_overdue_text` "Gepland op {date}".
  Proposal nl: "Ingepland om {time}", "Ingepland op {date}" (other languages fine). "Niets gepland" (empty state) can stay.
- Done: `slot.completed`/`slot_task_completed` and `bucket.done`/`group_done` "Voltooid", `slot.progress`
  "{done} van {n} taken klaar", `stats.doneOf` "{a} van {b} afgerond", `stats.done` "gedaan", `settings.openOnly`
  "Alleen onvoltooide taken" vs `tasks.empty` "Geen open taken". Proposal nl for tasks: "voltooid" everywhere a task is
  ticked off: `slot.progress` "{done} van {n} taken voltooid", `stats.doneOf` "{a} van {b} voltooid"; routines keep "gedaan".
  `settings.openOnly`/`source_open_only` → "Alleen open taken" (en "Only open tasks", de "Nur offene Aufgaben",
  fr "Seulement les tâches ouvertes", es "Solo tareas abiertas", it "Solo attività aperte").
- Guests: `notify.title`/`notify_guests_title` "Gasten verwittigen?" + "Verwittigen"/"Niet verwittigen", but
  `invite.title` and `event.deleteNotify` "Gasten mailen". Both dialogs are about Google emailing the guests.
  Proposal nl: "Gasten mailen?" with buttons "Mailen" / "Niet mailen" (en "Email guests?" / "Email" / "Don’t email";
  de "Gäste per E-Mail benachrichtigen?" / "Benachrichtigen" / "Nicht benachrichtigen" (keep); fr/es/it keep, they
  already name e-mail in the body). Low-medium.
- Disconnect: `account.disconnect`/`action_disconnect` "Loskoppelen", `hc_disconnect` "Verbinding verbreken",
  `gtt.disconnectTitle` "… verbreken?", `note.unlink` "ontkoppelen". Proposal nl: `hc_disconnect` → "Loskoppelen",
  `gtt.disconnectTitle`/`gtt_disconnect_title` → "Google Tasks (geavanceerd) loskoppelen?" (en "Disconnect", already).
- Ahead of time: `reminder.*` "van tevoren", `notifySet.daysBefore` "ervoor", `notifySet.lead`/`notify_lead` "Vooraf",
  `routines.warnDays`/`routine_warn_days` "Dagen op voorhand". Proposal nl: "Dagen vooraf" (others fine).
- Remove: `routines.removeTime`/`removeMoment`, `routines.hc.remove` "weghalen" vs "verwijderen" everywhere else
  (reminder, guests, melding). Proposal nl: "Tijd verwijderen", "Moment verwijderen", "{name} verwijderen". Low.
- Settings path: `timer.noConfig` "Stel ze in bij Instellingen, Projecten." vs "Instellingen › Projecten" elsewhere.
  Proposal: "… in Instellingen › Projecten." (en "Settings › Projects", de "Einstellungen › Projekte", fr "Paramètres › Projets",
  es "Ajustes › Proyectos", it "Impostazioni › Progetti"; check each file's existing word for Settings). Low.
- Grouping options mix prepositions: `filter.groupDeadline` "Op deadline", `filter.groupDate` "Op datum",
  `filter.groupProject` "Per project", `filter.groupPeriod` "Per periode", `filter.groupCategory` "Per categorie"
  (both apps). Under the label "Groeperen" the preposition only restates it. Proposal (all five, both apps):
  en "Deadline/Date/Project/Period/Category" · nl "Deadline/Datum/Project/Periode/Categorie" ·
  de "Frist/Datum/Projekt/Zeitraum/Kategorie" · fr "Échéance/Date/Projet/Période/Catégorie" ·
  es "Fecha límite/Fecha/Proyecto/Periodo/Categoría" · it "Scadenza/Data/Progetto/Periodo/Categoria". Low.

### C9 Android out of date: Google Tasks and Toggl missing (Medium, parity)
- `onboarding_welcome_body`, `onboarding_sources_body`, `onboarding_project_body`, `tasks_no_source`,
  `quick_add_no_source`, `sources_connect_first`, `time_not_set_up`, `sign_out_body` name only Notion/ClickUp
  (and only Notion for time), while the phone supports Google Tasks (`source_add_gtasks`) and Toggl.
- Proposal: reuse the PC texts (`onboarding.intro`, `onboarding.tasksBody`, `onboarding.projectBody`, `tasks.noSources`,
  `quickAdd.noTarget`, `time.notSetUp`) in all six languages, e.g. nl `tasks_no_source` "Voeg een Notion-database,
  ClickUp-lijst of Google Tasks-lijst toe aan een project om je taken hier te zien." and `onboarding_welcome_body`
  "Planner zet je taken uit Notion, ClickUp en Google Tasks in je Google Agenda en houdt je tijd bij in Notion of Toggl Track. Begin met je Google-account."
  `sign_out_body` nl: "Je komt terug op het startscherm. Je taken en afspraken blijven in hun eigen dienst staan." (en "… stay in their own service.",
  de "… bleiben in ihrem eigenen Dienst.", fr "… restent dans leur propre service.", es "… siguen en su propio servicio.", it "… restano nel loro servizio.").

### C10 Same setting, different label on PC and phone (Medium, parity)
nl shown; apply the PC wording on Android (or the reverse) in all six languages.
| Setting | PC | Android |
| --- | --- | --- |
| Discard timer | `timer.discard` "Timer verwijderen" | `timer_discard` "Timer weggooien" (en both "Discard timer") → nl PC "Timer weggooien" |
| Turn off time tracking | `settings.timeOff` "Tijdregistratie uitzetten" | `time_tracking_remove` "Tijdregistratie verwijderen" → "uitzetten" (en "Turn off time tracking") |
| Planning property | `settings.planningProp` "Planning" | `field_planning_property` "Planningsveld" (also Deadlineveld, Datumveld, Statusveld vs Deadline, Datum, Status) |
| Task relation | `settings.timeTaskProp` "Koppeling met de taak" | `time_task_relation` "Relatie naar taak" |
| Status while running | `settings.timeRunning` "Status tijdens de timer" | `time_running_option` "Status terwijl de timer loopt"; "Status na stoppen" vs "Status na het stoppen" |
| Rounding | `settings.rounding` "Afronden" | `time_rounding` "Afronden op" |
| Long-running timer | `notifySet.longRunning` "Melding als een timer langer loopt dan" | `notify_long_running` "Herinnering na" |
| All-day notification time | `notifySet.allDay` "Om … bij een hele dag" | `notify_all_day_at` "Melding voor hele dagen om" |
| Add ClickUp | `settings.addClickUp` "ClickUp toevoegen" | `source_add_clickup` "ClickUp-locatie toevoegen" |
| Not a time database | `settings.notTimeDb` "… kan dus geen tijd bijhouden." | `time_not_time_db` "… kan dus geen tijden bevatten." |
Proposals for the two notification labels (C11) below.

### C11 Stilted or unclear Dutch (Medium/Low)
- `notifySet.allDay` "Om … bij een hele dag" (Medium): placeholder ellipsis as label. Proposal (both apps):
  en "All-day items at" · nl "Hele dag: melding om" · de "Ganztägig: Meldung um" · fr "Journée entière : rappel à" ·
  es "Todo el día: aviso a las" · it "Tutto il giorno: avviso alle".
- `notifySet.longRunning` / `notify_long_running` (Medium): proposal en "Long-running timer after" · nl "Lang lopende timer na" ·
  de "Lang laufender Timer nach" · fr "Minuteur long après" · es "Temporizador largo tras" · it "Timer lungo dopo"
  (matches the channel name `channel_timer_alert` "Lang lopende timer").
- `routines.catCalDefault` / `routine_cat_cal_default` "Zoals Geen categorie" (Medium, every language "As No category"):
  ui-rules say an empty value shows the value it falls back to. Proposal: show the fallback calendar's name in the
  placeholder colour; text fallback en "Default" · nl "Standaard" · de "Standard" · fr "Par défaut" · es "Predeterminado" · it "Predefinito".
- `settings.timeInvoiceOnStop` / `time_invoice_on_stop` "Voltooide registraties meteen als gefactureerd markeren" (Low, "als … markeren" rule):
  en "Invoice entries when stopped" · nl "Meteen gefactureerd bij stoppen" · de "Beim Stoppen gleich abgerechnet" ·
  fr "Facturé dès l’arrêt" · es "Facturado al detener" · it "Fatturato all’arresto".
- `routines.repeat.every` / `routine_repeat_every` "Om de X dagen" and `routines.repeat.count` "X keer per dag, week of maand" (Low): a literal X;
  fine as a choice name, but "Om de paar dagen" / "Een aantal keer per dag, week of maand" reads more natural in nl.
- `account.add` "+ Account toevoegen" (Low, PC): the "+" belongs in an icon; Android has "Account toevoegen".

### C12 Rows: dates not lowercase (Low)
- `deadline.today`/`deadline.tomorrow` and `deadline_today`/`deadline_tomorrow` give "Vandaag, 10:00" / "Morgen" in Taken
  rows and chips (`windows/src/lib/deadlineLabel.js`, `DateChips.kt`), next to "za 5 dec" in lowercase. Spec line 553:
  "lowercase like every date in a row or chip". Proposal: separate row keys en "today/tomorrow" · nl "vandaag/morgen" ·
  de "heute/morgen" · fr "aujourd’hui/demain" · es "hoy/mañana" · it "oggi/domani", used only in rows and chips.

### C13 Other languages: rule slips (Low)
- English American spelling: Android `notice_organizer_only` "Only the organiser can change this event." → "organizer".
- French "vous": Android `menu_convert_hint` (fr) "dans ton agenda" → "dans votre agenda" (PC already has "votre").
- German: `extra.missing` / `extra_missing` "…angezeigt werden: Sie wurden…" reads as formal "Sie"; → "…: sie wurden…".
- Straight vs curly apostrophes: Android nl `Agenda\'s`, `Pagina\'s kiezen` vs PC "Agenda’s"; Android fr/it use `\'` in some strings. Use ’.
- `show_notion_link` (Android) uses straight quotes "Openen in Notion" vs PC “ ”.

## Not findings (checked)
- "Kalender" (tab, view) vs "Agenda" (Google calendars) is deliberate (decisions.md 2026-12-03).
- `gtt.warning`, `settings.removeSourceBody`, `settings.deleteProjectBody`: consequences / where data goes for safety; allowed.
- `event.going` "Ga je?" is an RSVP prompt, not a question-word label.
- Android warning lines ("Tik om ze toe te laten…") are allowed by the subtext rule 4.
