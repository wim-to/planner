Planner 1.52.0 is a design and polish release: one pass over the PC app, the website, the phone, the widgets and the watch, so they look and behave the same.

## What you will notice

**PC and website**
- **Nieuw shows its tabs again.** Afspraak, Tijdslot, Taak and Timer had shrunk to a thin line under the long appointment form, so "+" could only make an appointment.
  ![Nieuw before and after](https://github.com/wim-to/planner/blob/v1.52.0/docs/audit/img/ux1-new-tabs-pc.png?raw=true)
- **Taken and Tijd use the room they have.** With a few groups, titles now show whole instead of "Offerte uitwer…" next to an empty screen.
  ![Tijd before and after](https://github.com/wim-to/planner/blob/v1.52.0/docs/audit/img/ux5-time-board-pc.png?raw=true)
- **Starting a timer keeps your unsaved work.** A form you were filling in stays open; the tray and jump list ask "Wijzigingen weggooien?" first.
- **Moving a time slot leaves completed tasks alone**, as on the phone.
- Two names on a day line read "Vrije dag, Kerstmis" (the space was missing).

**Website**
- **Install it as an app.** In Chrome or Edge, click the install icon in the address bar. Planner gets its own window and the same four shortcuts as the phone and the PC: Taken, Timer starten, Nieuwe afspraak, Nieuwe taak.
- **On a phone** the welcome buttons fit the card, and the running timer in the top bar shows all its digits.
  ![Welcome before and after](https://github.com/wim-to/planner/blob/v1.52.0/docs/audit/img/ux2-welcome-phone.png?raw=true)
  ![Timer before and after](https://github.com/wim-to/planner/blob/v1.52.0/docs/audit/img/ux3-timer-phone.png?raw=true)

**Phone**
- **Launcher shortcuts and notifications speak the app's language.** On a phone set to another language they said "New task" and "Stop timer" next to a Dutch app. Now they follow Weergave → Taal, like the screens and widgets.
- The "Deelnemen" button of a meeting notification only opens secure (https) links, as on the PC.

**Widgets and watch**
- Every widget and every watch screen was checked in light and dark. Nothing needed fixing; they now get pictured on every test run.
  ![Widgets light and dark](https://github.com/wim-to/planner/blob/v1.52.0/docs/audit/img/ux7-widgets-phone.jpg?raw=true)

## Behind the scenes
- The Windows build tools were updated for GitHub's security alerts (cross-spawn, tar). The app itself was not affected.
- Full audit report: `docs/audit/report.md`; every change with pictures: `docs/audit/ux-changes.md`.

**Full changelog**: https://github.com/wim-to/planner/compare/v1.51.9...v1.52.0
