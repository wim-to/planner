# Emulator test results

50 of 233 checks passed.

| | Flow | Step | Detail | Screen |
|---|---|---|---|---|
| ✅ | start | opens | view = week | [start-opens.png](shots/start-opens.png) |
| ✅ | start | date | anchor = 2026-12-14 | [start-date.png](shots/start-date.png) |
| ✅ | start | tasks-sheet | shows Taken after 6 s | [start-tasks-sheet.png](shots/start-tasks-sheet.png) |
| ❌ | week-swipe | flick-to-2026-12-21-retried | anchor = 2026-12-14, expected 2026-12-21 | [week-swipe-flick-to-2026-12-21-retried.png](shots/week-swipe-flick-to-2026-12-21-retried.png) |
| ❌ | week-swipe | flick-to-2026-12-28-retried | anchor = 2026-12-14, expected 2026-12-28 | [week-swipe-flick-to-2026-12-28-retried.png](shots/week-swipe-flick-to-2026-12-28-retried.png) |
| ❌ | week-swipe | flick-to-2027-01-04-retried | anchor = 2026-12-14, expected 2027-01-04 | [week-swipe-flick-to-2027-01-04-retried.png](shots/week-swipe-flick-to-2027-01-04-retried.png) |
| ❌ | week-swipe | drag-back-to-2026-12-28-retried | anchor = 2026-12-14, expected 2026-12-28 | [week-swipe-drag-back-to-2026-12-28-retried.png](shots/week-swipe-drag-back-to-2026-12-28-retried.png) |
| ❌ | week-swipe | drag-back-to-2026-12-21-retried | anchor = 2026-12-14, expected 2026-12-21 | [week-swipe-drag-back-to-2026-12-21-retried.png](shots/week-swipe-drag-back-to-2026-12-21-retried.png) |
| ✅ | week-swipe | drag-back-to-2026-12-14 | anchor = 2026-12-14 | [week-swipe-drag-back-to-2026-12-14.png](shots/week-swipe-drag-back-to-2026-12-14.png) |
| ❌ | week-swipe | fast-to-2026-12-21-retried | anchor = 2026-12-14, expected 2026-12-21 | [week-swipe-fast-to-2026-12-21-retried.png](shots/week-swipe-fast-to-2026-12-21-retried.png) |
| ❌ | week-swipe | fast-to-2026-12-28-retried | anchor = 2026-12-14, expected 2026-12-28 | [week-swipe-fast-to-2026-12-28-retried.png](shots/week-swipe-fast-to-2026-12-28-retried.png) |
| ❌ | week-swipe | thumb-to-2027-01-04-retried | anchor = 2026-12-14, expected 2027-01-04 | [week-swipe-thumb-to-2027-01-04-retried.png](shots/week-swipe-thumb-to-2027-01-04-retried.png) |
| ❌ | week-swipe | thumb-to-2027-01-11-retried | anchor = 2026-12-14, expected 2027-01-11 | [week-swipe-thumb-to-2027-01-11-retried.png](shots/week-swipe-thumb-to-2027-01-11-retried.png) |
| ❌ | week-swipe | thumb-back-to-2027-01-04-retried | anchor = 2026-12-14, expected 2027-01-04 | [week-swipe-thumb-back-to-2027-01-04-retried.png](shots/week-swipe-thumb-back-to-2027-01-04-retried.png) |
| ❌ | week-swipe | thumb-back-to-2026-12-28-retried | anchor = 2026-12-14, expected 2026-12-28 | [week-swipe-thumb-back-to-2026-12-28-retried.png](shots/week-swipe-thumb-back-to-2026-12-28-retried.png) |
| ❌ | week-swipe | burst-forward | anchor = 2026-12-14, expected 2027-02-01 | [week-swipe-burst-forward.png](shots/week-swipe-burst-forward.png) |
| ❌ | week-swipe | burst-back | anchor = 2026-12-14, expected 2026-12-28 | [week-swipe-burst-back.png](shots/week-swipe-burst-back.png) |
| ❌ | week-swipe | busy-week | doesn't show Kerstvakantie within 5 s | [week-swipe-busy-week.png](shots/week-swipe-busy-week.png) |
| ❌ | views | view | not on screen: Weergave | [views-view-missing.png](shots/views-view-missing.png) |
| ❌ | views | day | not on screen: Dag | [views-day-missing.png](shots/views-day-missing.png) |
| ❌ | views | day-view | view = week, expected day | [views-day-view.png](shots/views-day-view.png) |
| ❌ | views | day-next | anchor = 2026-12-28, expected 2026-12-29 | [views-day-next.png](shots/views-day-next.png) |
| ❌ | views | view-2 | not on screen: Weergave | [views-view-2-missing.png](shots/views-view-2-missing.png) |
| ❌ | views | three-days | not on screen: 3 dagen | [views-three-days-missing.png](shots/views-three-days-missing.png) |
| ❌ | views | three-days-view | view = week, expected 3day | [views-three-days-view.png](shots/views-three-days-view.png) |
| ❌ | views | view-3 | not on screen: Weergave | [views-view-3-missing.png](shots/views-view-3-missing.png) |
| ❌ | views | month | not on screen: Maand | [views-month-missing.png](shots/views-month-missing.png) |
| ❌ | views | month-view | view = week, expected month | [views-month-view.png](shots/views-month-view.png) |
| ❌ | views | month-items | doesn't show Tweede kerstdag within 5 s | [views-month-items.png](shots/views-month-items.png) |
| ❌ | views | month-meeting | doesn't show Overleg 1/12 within 5 s | [views-month-meeting.png](shots/views-month-meeting.png) |
| ❌ | views | month-day | not on screen: 15 december | [views-month-day-missing.png](shots/views-month-day-missing.png) |
| ❌ | views | month-day-view | view = week, expected day | [views-month-day-view.png](shots/views-month-day-view.png) |
| ❌ | views | month-back | view = week, expected month | [views-month-back.png](shots/views-month-back.png) |
| ❌ | views | month-hold-day | not on screen: 15 december | [views-month-hold-day-missing.png](shots/views-month-hold-day-missing.png) |
| ❌ | views | month-hold-item | not on screen: Overleg 1/12 | [views-month-hold-item-missing.png](shots/views-month-hold-item-missing.png) |
| ❌ | views | month-hold-stays | view = week, expected month | [views-month-hold-stays.png](shots/views-month-hold-stays.png) |
| ❌ | views | month-pull | view = week, expected month | [views-month-pull.png](shots/views-month-pull.png) |
| ❌ | views | month-next-shows | doesn't show 31 januari within 8 s | [views-month-next-shows.png](shots/views-month-next-shows.png) |
| ❌ | views | month-next | anchor = 2026-12-28, expected 2027-01-01 | [views-month-next.png](shots/views-month-next.png) |
| ❌ | views | view-4 | not on screen: Weergave | [views-view-4-missing.png](shots/views-view-4-missing.png) |
| ❌ | views | schedule | not on screen: Planning | [views-schedule-missing.png](shots/views-schedule-missing.png) |
| ❌ | views | schedule-view | view = week, expected schedule | [views-schedule-view.png](shots/views-schedule-view.png) |
| ✅ | views | schedule-scroll | scrolled down | [views-schedule-scrolled.png](shots/views-schedule-scrolled.png) |
| ❌ | views | schedule-today | not on screen: Vandaag | [views-schedule-today-missing.png](shots/views-schedule-today-missing.png) |
| ❌ | views | schedule-today-shows | doesn't show Verjaardag Lies within 5 s | [views-schedule-today-shows.png](shots/views-schedule-today-shows.png) |
| ✅ | views | schedule-away | today scrolled out of view | [views-schedule-away.png](shots/views-schedule-away.png) |
| ❌ | views | schedule-today-2 | not on screen: Vandaag | [views-schedule-today-2-missing.png](shots/views-schedule-today-2-missing.png) |
| ❌ | views | schedule-today-back | doesn't show Verjaardag Lies within 5 s | [views-schedule-today-back.png](shots/views-schedule-today-back.png) |
| ❌ | views | view-5 | not on screen: Weergave | [views-view-5-missing.png](shots/views-view-5-missing.png) |
| ❌ | views | week | not on screen: Week | [views-week-missing.png](shots/views-week-missing.png) |
| ✅ | views | week-view | view = week | [views-week-view.png](shots/views-week-view.png) |
| ❌ | views | filter | not on screen: Agenda | [views-filter-missing.png](shots/views-filter-missing.png) |
| ❌ | views | filter-open | doesn't show Agenda’s within 5 s | [views-filter-open.png](shots/views-filter-open.png) |
| ❌ | views | today | not on screen: Vandaag | [views-today-missing.png](shots/views-today-missing.png) |
| ❌ | views | today-date | anchor = 2026-12-28, expected 2026-12-18 | [views-today-date.png](shots/views-today-date.png) |
| ❌ | items | open-event | not on screen: Stand-up | [items-open-event-missing.png](shots/items-open-event-missing.png) |
| ❌ | items | event-details | doesn't show Stand-up within 5 s | [items-event-details.png](shots/items-event-details.png) |
| ❌ | items | tasks | Taken did not open over the whole screen | [items-tasks.png](shots/items-tasks.png) |
| ❌ | items | tasks-list | doesn't show Offerte uitwerken within 5 s | [items-tasks-list.png](shots/items-tasks-list.png) |
| ❌ | items | open-task | not on screen: Facturen nakijken | [items-open-task-missing.png](shots/items-open-task-missing.png) |
| ❌ | items | task-details | doesn't show Status within 5 s | [items-task-details.png](shots/items-task-details.png) |
| ❌ | items | task-save | doesn't show Opslaan within 5 s | [items-task-save.png](shots/items-task-save.png) |
| ❌ | items | task-delete | doesn't show Verwijderen within 5 s | [items-task-delete.png](shots/items-task-delete.png) |
| ❌ | items | unplan-open | not on screen: Backup controleren | [items-unplan-open-missing.png](shots/items-unplan-open-missing.png) |
| ❌ | items | unplan-planned | doesn't show 15:00 within 5 s | [items-unplan-planned.png](shots/items-unplan-planned.png) |
| ❌ | items | unplan-picker | not on screen: 15:00–16:00 | [items-unplan-picker-missing.png](shots/items-unplan-picker-missing.png) |
| ❌ | items | unplan-clear | not on screen: Verwijderen | [items-unplan-clear-missing.png](shots/items-unplan-clear-missing.png) |
| ❌ | items | unplan-cleared | doesn't show Planning: Niet ingepland within 5 s | [items-unplan-cleared.png](shots/items-unplan-cleared.png) |
| ❌ | items | unplan-save | not on screen: Opslaan | [items-unplan-save-missing.png](shots/items-unplan-save-missing.png) |
| ❌ | items | unplan-toast | doesn't show staat terug in Taken within 5 s | [items-unplan-toast.png](shots/items-unplan-toast.png) |
| ❌ | items | unplan-reopen | not on screen: Backup controleren | [items-unplan-reopen-missing.png](shots/items-unplan-reopen-missing.png) |
| ❌ | items | unplan-stays | doesn't show Planning: Niet ingepland within 5 s | [items-unplan-stays.png](shots/items-unplan-stays.png) |
| ❌ | items | time | Tijd did not open as its own page | [items-time.png](shots/items-time.png) |
| ❌ | items | time-running | doesn't show Offerte uitwerken within 5 s | [items-time-running.png](shots/items-time-running.png) |
| ❌ | items | open-entry | not on screen: Offerte uitwerken | [items-open-entry-missing.png](shots/items-open-entry-missing.png) |
| ❌ | items | entry-task | doesn't show Taak within 5 s | [items-entry-task.png](shots/items-entry-task.png) |
| ❌ | items | entry-open-task | not on screen: Taak | [items-entry-open-task-missing.png](shots/items-entry-open-task-missing.png) |
| ❌ | items | entry-task-opened | doesn't show Status within 5 s | [items-entry-task-opened.png](shots/items-entry-task-opened.png) |
| ❌ | more | calendar | not on the calendar with its list shut | [more-calendar.png](shots/more-calendar.png) |
| ❌ | more | new | not on screen: Nieuw | [more-new-missing.png](shots/more-new-missing.png) |
| ❌ | more | search | not on screen: Zoeken | [more-search-missing.png](shots/more-search-missing.png) |
| ❌ | more | search-result | doesn't show Offerte uitwerken within 5 s | [more-search-result.png](shots/more-search-result.png) |
| ❌ | more | settings | not on screen: Instellingen | [more-settings-missing.png](shots/more-settings-missing.png) |
| ❌ | more | settings-open | doesn't show Accounts within 5 s | [more-settings-open.png](shots/more-settings-open.png) |
| ❌ | more | settings-accounts-page | not on screen: Accounts | [more-settings-accounts-page-missing.png](shots/more-settings-accounts-page-missing.png) |
| ❌ | more | settings-gtasktimes | doesn't show Google Tasks (geavanceerd) within 5 s | [more-settings-gtasktimes.png](shots/more-settings-gtasktimes.png) |
| ❌ | more | settings-projects-page | not on screen: Projecten | [more-settings-projects-page-missing.png](shots/more-settings-projects-page-missing.png) |
| ❌ | more | settings-projects | doesn't show Klant Delta within 5 s | [more-settings-projects.png](shots/more-settings-projects.png) |
| ❌ | more | settings-overview | doesn't show Meldingen within 5 s | [more-settings-overview.png](shots/more-settings-overview.png) |
| ❌ | settings-light | open | not on screen: Instellingen | [settings-light-open-missing.png](shots/settings-light-open-missing.png) |
| ❌ | settings-light | Agenda’s | not on screen: Agenda’s | [settings-light-Agenda’s-missing.png](shots/settings-light-Agenda’s-missing.png) |
| ❌ | settings-light | Projecten | not on screen: Projecten | [settings-light-Projecten-missing.png](shots/settings-light-Projecten-missing.png) |
| ❌ | settings-light | Accounts | not on screen: Accounts | [settings-light-Accounts-missing.png](shots/settings-light-Accounts-missing.png) |
| ❌ | settings-light | AI-assistenten | not on screen: AI-assistenten | [settings-light-AI-assistenten-missing.png](shots/settings-light-AI-assistenten-missing.png) |
| ❌ | settings-light | Meldingen | not on screen: Meldingen | [settings-light-Meldingen-missing.png](shots/settings-light-Meldingen-missing.png) |
| ❌ | settings-light | Weergave | not on screen: Weergave | [settings-light-Weergave-missing.png](shots/settings-light-Weergave-missing.png) |
| ❌ | settings-light | project | not on screen: Klant Delta | [settings-light-open.png](shots/settings-light-open.png) |
| ❌ | settings-dark | open | not on screen: Instellingen | [settings-dark-open-missing.png](shots/settings-dark-open-missing.png) |
| ❌ | settings-dark | Agenda’s | not on screen: Agenda’s | [settings-dark-Agenda’s-missing.png](shots/settings-dark-Agenda’s-missing.png) |
| ❌ | settings-dark | Projecten | not on screen: Projecten | [settings-dark-Projecten-missing.png](shots/settings-dark-Projecten-missing.png) |
| ❌ | settings-dark | Accounts | not on screen: Accounts | [settings-dark-Accounts-missing.png](shots/settings-dark-Accounts-missing.png) |
| ❌ | settings-dark | AI-assistenten | not on screen: AI-assistenten | [settings-dark-AI-assistenten-missing.png](shots/settings-dark-AI-assistenten-missing.png) |
| ❌ | settings-dark | Meldingen | not on screen: Meldingen | [settings-dark-Meldingen-missing.png](shots/settings-dark-Meldingen-missing.png) |
| ❌ | settings-dark | Weergave | not on screen: Weergave | [settings-dark-Weergave-missing.png](shots/settings-dark-Weergave-missing.png) |
| ❌ | settings-dark | project | not on screen: Klant Delta | [settings-dark-open.png](shots/settings-dark-open.png) |
| ❌ | advanced-switches | open | not on screen: Instellingen | [advanced-switches-open-missing.png](shots/advanced-switches-open-missing.png) |
| ❌ | advanced-switches | time-page | not on screen: Tijdregistratie | [advanced-switches-time-page-missing.png](shots/advanced-switches-time-page-missing.png) |
| ❌ | advanced-switches | invoicing-switch | doesn't show Facturatie bijhouden within 5 s | [advanced-switches-invoicing-switch.png](shots/advanced-switches-invoicing-switch.png) |
| ✅ | advanced-switches | invoicing-off | doesn't show Status na facturatie | [advanced-switches-invoicing-off.png](shots/advanced-switches-invoicing-off.png) |
| ❌ | advanced-switches | invoicing-on | not on screen: Facturatie bijhouden | [advanced-switches-invoicing-on-missing.png](shots/advanced-switches-invoicing-on-missing.png) |
| ❌ | advanced-switches | invoicing-fields | doesn't show Status na facturatie within 5 s | [advanced-switches-invoicing-fields.png](shots/advanced-switches-invoicing-fields.png) |
| ✅ | advanced-switches | task-link-off | doesn't show Koppeling met de taak | [advanced-switches-task-link-off.png](shots/advanced-switches-task-link-off.png) |
| ❌ | advanced-switches | task-link-on | not on screen: Timer aan taak koppelen | [advanced-switches-task-link-on-missing.png](shots/advanced-switches-task-link-on-missing.png) |
| ❌ | advanced-switches | task-link-fields | doesn't show Koppeling met de taak within 5 s | [advanced-switches-task-link-fields.png](shots/advanced-switches-task-link-fields.png) |
| ❌ | forms | new | not on screen: Nieuw | [forms-new-missing.png](shots/forms-new-missing.png) |
| ❌ | forms | new-event | not on screen: Afspraak | [forms-new-event-missing.png](shots/forms-new-event-missing.png) |
| ❌ | forms | title | not on screen: Titel toevoegen | [forms-title-missing.png](shots/forms-title-missing.png) |
| ❌ | forms | typed | doesn't show Rotatietest within 5 s | [forms-typed.png](shots/forms-typed.png) |
| ❌ | forms | kept-turned | doesn't show Rotatietest within 8 s | [forms-kept-turned.png](shots/forms-kept-turned.png) |
| ❌ | forms | kept-upright | doesn't show Rotatietest within 8 s | [forms-kept-upright.png](shots/forms-kept-upright.png) |
| ❌ | forms | close | not on screen: Sluiten | [forms-close-missing.png](shots/forms-close-missing.png) |
| ❌ | forms | discard-asks | doesn't show Wijzigingen weggooien? within 5 s | [forms-discard-asks.png](shots/forms-discard-asks.png) |
| ❌ | forms | keep | not on screen: Verder bewerken | [forms-keep-missing.png](shots/forms-keep-missing.png) |
| ❌ | forms | still-typed | doesn't show Rotatietest within 5 s | [forms-still-typed.png](shots/forms-still-typed.png) |
| ❌ | forms | close-again | not on screen: Sluiten | [forms-close-again-missing.png](shots/forms-close-again-missing.png) |
| ❌ | forms | discard | not on screen: Weggooien | [forms-discard-missing.png](shots/forms-discard-missing.png) |
| ❌ | forms | settings | not on screen: Instellingen | [forms-settings-missing.png](shots/forms-settings-missing.png) |
| ❌ | forms | accounts-page | not on screen: Accounts | [forms-accounts-page-missing.png](shots/forms-accounts-page-missing.png) |
| ❌ | forms | sign-out | not on screen: Uitloggen | [forms-sign-out-missing.png](shots/forms-sign-out-missing.png) |
| ❌ | forms | sign-out-asks | doesn't show Uitloggen bij Planner? within 5 s | [forms-sign-out-asks.png](shots/forms-sign-out-asks.png) |
| ❌ | forms | sign-out-cancel | not on screen: Annuleren | [forms-sign-out-cancel-missing.png](shots/forms-sign-out-cancel-missing.png) |
| ❌ | forms | still-signed-in | doesn't show Uitloggen within 5 s | [forms-still-signed-in.png](shots/forms-still-signed-in.png) |
| ❌ | block-menu | today | not on screen: Vandaag | [block-menu-today-missing.png](shots/block-menu-today-missing.png) |
| ❌ | block-menu | meeting | not on screen: Stand-up | [block-menu-meeting-missing.png](shots/block-menu-meeting-missing.png) |
| ❌ | block-menu | event | not on screen: Lunch met Sarah | [block-menu-event-missing.png](shots/block-menu-event-missing.png) |
| ✅ | block-menu | still-day | view = day | [block-menu-still-day.png](shots/block-menu-still-day.png) |
| ❌ | drag-all-day | setup | not on screen: Offerte uitwerken (no) or Verjaardag Lies (no) | [drag-all-day-missing.png](shots/drag-all-day-missing.png) |
| ❌ | offline | online | doesn't show Verjaardag Lies within 5 s | [offline-online.png](shots/offline-online.png) |
| ❌ | offline | kept | doesn't show Verjaardag Lies within 5 s | [offline-kept.png](shots/offline-kept.png) |
| ❌ | offline | cloud | doesn't show Offline within 8 s | [offline-cloud.png](shots/offline-cloud.png) |
| ❌ | offline | kept-again | doesn't show Verjaardag Lies within 5 s | [offline-kept-again.png](shots/offline-kept-again.png) |
| ✅ | widget | placed | the widget shows Verjaardag Lies after 8 s | [widget-placed.png](shots/widget-placed.png) |
| ✅ | widget | after-kill | the widget shows Verjaardag Lies after 11 s | [widget-after-kill.png](shots/widget-after-kill.png) |
| ✅ | widget | after-refresh | the widget shows Verjaardag Lies after 11 s | [widget-after-refresh.png](shots/widget-after-refresh.png) |
| ✅ | widget | offline-refresh | the widget shows Verjaardag Lies after 11 s | [widget-offline-refresh.png](shots/widget-offline-refresh.png) |
| ✅ | widget | after-doze | the widget shows Verjaardag Lies after 11 s | [widget-after-doze.png](shots/widget-after-doze.png) |
| ✅ | widget | after-reboot | the widget shows Verjaardag Lies after 13 s | [widget-after-reboot.png](shots/widget-after-reboot.png) |
| ✅ | widget | after-reboot-refresh | the widget shows Verjaardag Lies after 12 s | [widget-after-reboot-refresh.png](shots/widget-after-reboot-refresh.png) |
| ✅ | widget | online-again | the widget shows Verjaardag Lies after 12 s | [widget-online-again.png](shots/widget-online-again.png) |
| ✅ | widget | after-update | the widget shows Verjaardag Lies after 14 s | [widget-after-update.png](shots/widget-after-update.png) |
| ✅ | widget | after-reboot-rare | the widget shows Verjaardag Lies after 13 s | [widget-after-reboot-rare.png](shots/widget-after-reboot-rare.png) |
| ✅ | widget | after-update-rare | the widget shows Verjaardag Lies after 24 s | [widget-after-update-rare.png](shots/widget-after-update-rare.png) |
| ✅ | widget | after-reboot-restricted | the widget shows Verjaardag Lies after 11 s | [widget-after-reboot-restricted.png](shots/widget-after-reboot-restricted.png) |
| ✅ | widget | after-update-restricted | the widget shows Verjaardag Lies after 13 s | [widget-after-update-restricted.png](shots/widget-after-update-restricted.png) |
| ❌ | sheets | tasks | Taken did not open over the whole screen | [sheets-tasks.png](shots/sheets-tasks.png) |
| ❌ | sheets | tasks-filter | not on screen: Taken filteren | [sheets-tasks-filter-missing.png](shots/sheets-tasks-filter-missing.png) |
| ❌ | sheets | tasks-filter-still | not on screen (or never still): Klaar | [sheets-tasks-filter-still.png](shots/sheets-tasks-filter-still.png) |
| ❌ | sheets | new-task | not on screen: Nieuwe taak | [sheets-new-task-missing.png](shots/sheets-new-task-missing.png) |
| ❌ | sheets | new-task-still | not on screen (or never still): Annuleren | [sheets-new-task-still.png](shots/sheets-new-task-still.png) |
| ❌ | sheets | new-task-close | not on screen: Annuleren | [sheets-new-task-close-missing.png](shots/sheets-new-task-close-missing.png) |
| ❌ | sheets | time | Tijd did not open as its own page | [sheets-time.png](shots/sheets-time.png) |
| ❌ | sheets | time-filter | not on screen: Tijd filteren | [sheets-time-filter-missing.png](shots/sheets-time-filter-missing.png) |
| ❌ | sheets | time-filter-still | not on screen (or never still): Klaar | [sheets-time-filter-still.png](shots/sheets-time-filter-still.png) |
| ❌ | sheets | new-timer | not on screen: Timer starten | [sheets-new-timer-missing.png](shots/sheets-new-timer-missing.png) |
| ❌ | sheets | new-timer-still | not on screen (or never still): Annuleren | [sheets-new-timer-still.png](shots/sheets-new-timer-still.png) |
| ❌ | sheets | new-timer-when | not on screen: , 09: | [sheets-new-timer-when-missing.png](shots/sheets-new-timer-when-missing.png) |
| ❌ | sheets | new-timer-when-picker | doesn't show OK within 5 s | [sheets-new-timer-when-picker.png](shots/sheets-new-timer-when-picker.png) |
| ❌ | sheets | new-timer-when-closed | doesn't show Annuleren within 5 s | [sheets-new-timer-when-closed.png](shots/sheets-new-timer-when-closed.png) |
| ❌ | sheets | new-timer-cancel | not on screen: Annuleren | [sheets-new-timer-cancel-missing.png](shots/sheets-new-timer-cancel-missing.png) |
| ❌ | sheets | calendar | not on the calendar with its list shut | [sheets-calendar.png](shots/sheets-calendar.png) |
| ❌ | sheets | sheet-half | not on screen: Lijst openen | [sheets-sheet-half-missing.png](shots/sheets-sheet-half-missing.png) |
| ❌ | sheets | sheet-half-open | doesn't show Volledige lijst tonen within 5 s | [sheets-sheet-half-open.png](shots/sheets-sheet-half-open.png) |
| ✅ | sheets | sheet-half-plus | shows Nieuw after 5 s | [sheets-sheet-half-plus.png](shots/sheets-sheet-half-plus.png) |
| ❌ | sheets | sheet-shut | doesn't show Lijst openen within 5 s | [sheets-sheet-shut.png](shots/sheets-sheet-shut.png) |
| ❌ | sheets | sheet-routines | not on screen: Routines | [sheets-sheet-routines-missing.png](shots/sheets-sheet-routines-missing.png) |
| ❌ | sheets | sheet-routines-half | doesn't show Volledige lijst tonen within 5 s | [sheets-sheet-routines-half.png](shots/sheets-sheet-routines-half.png) |
| ❌ | sheets | sheet-routines-switch | doesn't show Categorie within 5 s | [sheets-sheet-routines-switch.png](shots/sheets-sheet-routines-switch.png) |
| ❌ | sheets | sheet-routines-full | not on screen: Routines | [sheets-sheet-routines-full-missing.png](shots/sheets-sheet-routines-full-missing.png) |
| ❌ | sheets | sheet-routines-opened | doesn't show Terug naar kalender within 5 s | [sheets-sheet-routines-opened.png](shots/sheets-sheet-routines-opened.png) |
| ❌ | sheets | sheet-back-half | doesn't show Volledige lijst tonen within 5 s | [sheets-sheet-back-half.png](shots/sheets-sheet-back-half.png) |
| ❌ | sheets | sheet-back-shut | doesn't show Lijst openen within 5 s | [sheets-sheet-back-shut.png](shots/sheets-sheet-back-shut.png) |
| ❌ | when | tasks-1.0 | Taken did not open over the whole screen | [when-tasks-1.0.png](shots/when-tasks-1.0.png) |
| ❌ | when | new-task-1.0 | not on screen: Nieuwe taak | [when-new-task-1.0-missing.png](shots/when-new-task-1.0-missing.png) |
| ❌ | when | planning-1.0 | not on screen: Planning: | [when-planning-1.0-missing.png](shots/when-planning-1.0-missing.png) |
| ❌ | when | start-1.0 | not on screen: Tijd toevoegen | [when-start-1.0-missing.png](shots/when-start-1.0-missing.png) |
| ❌ | when | all-day-action-1.0 | doesn't show Hele dag within 5 s | [when-all-day-action-1.0.png](shots/when-all-day-action-1.0.png) |
| ❌ | when | all-day-row-1.0 | Hele dag or Annuleren not on screen | [when-all-day-action-1.0.png](shots/when-all-day-action-1.0.png) |
| ❌ | when | all-day-1.0 | not on screen: Hele dag | [when-all-day-1.0-missing.png](shots/when-all-day-1.0-missing.png) |
| ❌ | when | day-tab-1.0 | doesn't show Tijd toevoegen within 5 s | [when-day-tab-1.0.png](shots/when-day-tab-1.0.png) |
| ❌ | when | cancel-1.0 | not on screen: Annuleren | [when-cancel-1.0-missing.png](shots/when-cancel-1.0-missing.png) |
| ❌ | when | close-1.0 | not on screen: Annuleren | [when-close-1.0-missing.png](shots/when-close-1.0-missing.png) |
| ❌ | when | tasks-2.0 | Taken did not open over the whole screen | [when-tasks-2.0.png](shots/when-tasks-2.0.png) |
| ❌ | when | new-task-2.0 | not on screen: Nieuwe taak | [when-new-task-2.0-missing.png](shots/when-new-task-2.0-missing.png) |
| ❌ | when | planning-2.0 | not on screen: Planning: | [when-planning-2.0-missing.png](shots/when-planning-2.0-missing.png) |
| ❌ | when | start-2.0 | not on screen: Tijd toevoegen | [when-start-2.0-missing.png](shots/when-start-2.0-missing.png) |
| ❌ | when | all-day-action-2.0 | doesn't show Hele dag within 5 s | [when-all-day-action-2.0.png](shots/when-all-day-action-2.0.png) |
| ❌ | when | all-day-row-2.0 | Hele dag or Annuleren not on screen | [when-all-day-action-2.0.png](shots/when-all-day-action-2.0.png) |
| ❌ | when | all-day-2.0 | not on screen: Hele dag | [when-all-day-2.0-missing.png](shots/when-all-day-2.0-missing.png) |
| ❌ | when | day-tab-2.0 | doesn't show Tijd toevoegen within 5 s | [when-day-tab-2.0.png](shots/when-day-tab-2.0.png) |
| ❌ | when | cancel-2.0 | not on screen: Annuleren | [when-cancel-2.0-missing.png](shots/when-cancel-2.0-missing.png) |
| ❌ | when | close-2.0 | not on screen: Annuleren | [when-close-2.0-missing.png](shots/when-close-2.0-missing.png) |
| ❌ | time-zone | brussels-24-december | doesn't show Kerstvakantie within 20 s | [time-zone-brussels-24-december.png](shots/time-zone-brussels-24-december.png) |
| ✅ | time-zone | brussels-24-december-no-kerstmis | doesn't show Kerstmis | [time-zone-brussels-24-december-no-kerstmis.png](shots/time-zone-brussels-24-december-no-kerstmis.png) |
| ✅ | time-zone | new-york-24-december-open | doesn't show Kerstmis | [time-zone-new-york-24-december-open.png](shots/time-zone-new-york-24-december-open.png) |
| ❌ | time-zone | new-york-24-december-restarted | doesn't show Kerstvakantie within 20 s | [time-zone-new-york-24-december-restarted.png](shots/time-zone-new-york-24-december-restarted.png) |
| ✅ | time-zone | new-york-24-december-restarted-no-kerstmis | doesn't show Kerstmis | [time-zone-new-york-24-december-restarted-no-kerstmis.png](shots/time-zone-new-york-24-december-restarted-no-kerstmis.png) |
| ❌ | time-zone | brussels-26-december | doesn't show Tweede kerstdag within 20 s | [time-zone-brussels-26-december.png](shots/time-zone-brussels-26-december.png) |
| ✅ | time-zone | tokyo-26-december-open | doesn't show Kerstmis | [time-zone-tokyo-26-december-open.png](shots/time-zone-tokyo-26-december-open.png) |
| ✅ | dark | week-of-28-december | anchor = 2026-12-28 | [dark-week-of-28-december.png](shots/dark-week-of-28-december.png) |
| ❌ | dark | all-day | doesn't show Oudejaarsavond within 5 s | [dark-all-day.png](shots/dark-all-day.png) |
| ✅ | empty | opens | view = week | [empty-opens.png](shots/empty-opens.png) |
| ✅ | onboarding-back | welcome-back | shows Welkom terug after 9 s | [onboarding-back-welcome-back.png](shots/onboarding-back-welcome-back.png) |
| ❌ | onboarding-back | permissions | doesn't show Toestaan within 20 s | [onboarding-back-permissions.png](shots/onboarding-back-permissions.png) |
| ❌ | onboarding-back | skip-permissions | not on screen: Overslaan | [onboarding-back-skip-permissions-missing.png](shots/onboarding-back-skip-permissions-missing.png) |
| ✅ | onboarding-new | calendars | shows Ander Google-account after 5 s | [onboarding-new-calendars.png](shots/onboarding-new-calendars.png) |
| ✅ | onboarding-new | tasks-and-time | tapped Volgende | [onboarding-new-tasks-and-time.png](shots/onboarding-new-tasks-and-time.png) |
| ✅ | onboarding-new | toggl | shows Toggl Track after 4 s | [onboarding-new-toggl.png](shots/onboarding-new-toggl.png) |
| ✅ | onboarding-new | project | tapped Volgende | [onboarding-new-project.png](shots/onboarding-new-project.png) |
| ✅ | onboarding-new | first-project | shows Project toevoegen after 5 s | [onboarding-new-first-project.png](shots/onboarding-new-first-project.png) |
| ✅ | onboarding-new | done | tapped Klaar | [onboarding-new-done.png](shots/onboarding-new-done.png) |
| ✅ | gallery | light-page-1 | picture | [gallery-light-page-1.png](shots/gallery-light-page-1.png) |
| ✅ | gallery | light-page-2 | picture | [gallery-light-page-2.png](shots/gallery-light-page-2.png) |
| ✅ | gallery | light-page-3 | picture | [gallery-light-page-3.png](shots/gallery-light-page-3.png) |
| ✅ | gallery | light-page-4 | picture | [gallery-light-page-4.png](shots/gallery-light-page-4.png) |
| ✅ | gallery | dark-page-1 | picture | [gallery-dark-page-1.png](shots/gallery-dark-page-1.png) |
| ✅ | gallery | dark-page-2 | picture | [gallery-dark-page-2.png](shots/gallery-dark-page-2.png) |
| ✅ | gallery | dark-page-3 | picture | [gallery-dark-page-3.png](shots/gallery-dark-page-3.png) |
| ✅ | gallery | dark-page-4 | picture | [gallery-dark-page-4.png](shots/gallery-dark-page-4.png) |
| ✅ | gallery | widgets | every widget pinned (pictures: gallery-light-page-*, gallery-dark-page-*) |  |
| ✅ | gallery | shortcuts | launcher shortcuts in Dutch: Timer stoppen\|Taken\|Nieuwe afspraak\|Nieuwe taak |  |
| ✅ | health | offline | no offline notice |  |
| ✅ | health | crashes | no crash or freeze in logcat |  |
| ✅ | health | running | the app still runs |  |
