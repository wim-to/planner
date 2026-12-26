# Rules for Claude Code sessions in this repository

Planner: plans Notion and ClickUp tasks in Google Calendar and tracks time in Notion. A Windows
desktop app (Electron, `windows/`) and a website (the same React UI built with `npm run build:web`
into `web/dist`), the Planner server at planner.wim.to (Cloudflare Worker, `worker/`) and the
Android app (Kotlin, Compose, `android/`), all in one repository, built from the
same rules as the `windows-electron-app` and `android-app` templates (private repositories). The
product rules for every platform are in `docs/planner-spec.md`. The owner is **not a developer and
does not review code**. CI, tests, lint and these rules are the safety net. Follow them every
time.

## Workflow

1. **One focused change per branch and pull request.** Start a new branch from an up-to-date
   `main` (`git fetch origin main && git checkout -b <branch> origin/main`). Never reuse an old
   or merged branch for a new change.
2. **Before finishing, run and fix everything** for the app(s) you touched:
   ```
   cd windows && npm ci && npm run check          # lint, unit tests, UI build (Node.js version in windows/.nvmrc)
   cd android && ./gradlew testDebugUnitTest lintDebug
   ```
   CI builds the debug and release APKs on every push, so don't build them here unless a step below asks for it.
   If you touched `android/scripts/` or the workflows, also run
   `cd android && python3 -m unittest discover -s scripts/tests`.
   If you touched `worker/`, run `cd worker && npm test`.
   If you touched `testers/`, run `node --test testers/desktop/*.test.mjs && python3 -m unittest discover -s testers/tests`.
   Then push and make sure CI on the pull request is green. It runs only the parts the change
   touches, and on a `claude/` branch of this repository (not of a fork) it only builds (no tests or lint), so **the runs above are the only test and lint runs before the merge**; they run again on `main` afterwards. A newer merge cancels the older run on `main`, so merges
   don't need to wait for each other. Only CI can build and install
   the Windows installer; a Linux session cannot.
   **Emulator tests** (the Android app on an emulator, `docs/testing.md`) run only when started.
   Start them on the branch (`gh api -X POST repos/{owner}/{repo}/actions/workflows/emulator.yml/dispatches -f ref=<branch>`)
   only when the owner asks, or when an Android change can't be trusted without a device:
   gestures, rotation or lifecycle, a bug that passed unit tests and still failed on the phone.
   Then add a flow for it to `android/scripts/emulator-flows.sh` and make sure the run is green.
   **Screenshots** (the Windows app on Windows, a picture of every step, `docs/testing.md`) run only
   when started too. Start them on the branch
   (`gh api -X POST repos/{owner}/{repo}/actions/workflows/screenshots.yml/dispatches -f ref=<branch>`)
   only when the owner asks, or when a change to the Windows UI needs to be seen. Then add a step
   for every fix a person can see to `windows/scripts/screenshots.mjs` and make sure the run is green.
3. **Write the pull request description in plain language** (fill in
   `.github/pull_request_template.md`): what changed and why, in words a non-developer
   understands, and **exactly what to click on the PC / tap on the phone to test it**, step by
   step, with what they should see. The owner tests with the files from the pull request's CI
   run (Checks → CI → Artifacts): the Dev installer installs as "Planner Dev",
   the debug APK as "Planner Dev", each next to the real app with its own settings. The
   website is tried at https://planner.wim.to after the worker is deployed.
4. **Testing on the phone or PC does not block merging.** The owner doesn't review code, so green CI is
   what a pull request needs to be merged. The owner tries the change afterwards with the test steps
   from the description (the debug APK or Dev installer stays on the pull request's CI run, and every push to
   `main` builds a new one) and always before a release. A problem found then is fixed in a new
   pull request.

## Never do these without asking first (and saying why)

- Delete, skip (`.skip`, `.only`, `@Ignore`), or weaken tests, lint rules, CI steps or workflows
  to make something pass. No `// eslint-disable`, lint baseline or disabled lint check: fix the
  cause. **Never remove the release workflow or the installer smoke test.**
- Weaken the Windows security setup: `contextIsolation`, `sandbox`, `nodeIntegration: false`, the
  Content Security Policy (`windows/vite.config.js`), navigation/permission blocking and the
  `isTrustedSender` IPC check in `windows/electron/main.cjs`, or the Electron fuses in
  `windows/package.json`.
- Add network access beyond Google Calendar (`www.googleapis.com`), Google contacts for guest suggestions and birthdays (`people.googleapis.com`, read only, see `PRIVACY.md`), the main Google account's
  profile photo on the account button (`*.googleusercontent.com`, see `docs/decisions.md`), the Notion API
  (`api.notion.com`), the ClickUp API (`api.clickup.com`), the Toggl Track API
  (`api.track.toggl.com`, see `docs/decisions.md`), the Planner server (`planner.wim.to`,
  `worker/`) and, from the worker only, Google's Android sign-in and Tasks sync service for the
  optional Google Tasks times (`android.clients.google.com`, `tasks-pa.clients6.google.com`,
  see `docs/decisions.md`) and Google Maps place suggestions for an event's location
  (`places.googleapis.com`, see `docs/decisions.md`), the weather of an opened item (`places.googleapis.com` and Open-Meteo, `api.open-meteo.com`, rounded coordinates only, see `docs/decisions.md`), the names of the files someone picks in Google's file picker (`www.googleapis.com/drive`, scope `drive.file`, see `docs/decisions.md`) and, for the Windows app's automatic updates only, GitHub Releases of this repository
  (`github.com`, `*.githubusercontent.com`, see `docs/decisions.md`) and Firebase Cloud Messaging
  for timer notifications and change messages (calendars, tasks, time) on the phone only (the Android app's `firebase-messaging`; the worker's
  calls to `oauth2.googleapis.com` and `fcm.googleapis.com`, see `docs/decisions.md`). No other
  Firebase product or push service. No telemetry,
  analytics, crash reporting or ads in the apps (the website's Cloudflare Web Analytics is the owner's
  choice, see `docs/decisions.md`), and no Android permissions beyond the ones in `PRIVACY.md`.
- Add dependencies (npm packages, libraries or Gradle plugins). Prefer what is already there.
  If one is needed, say why and check it is widely used and maintained.
- Change `appId`/`name` in `windows/package.json` or `appId` in `android/app/build.gradle.kts`.
  Both apps are released: Windows would install a second app, phones would refuse to update.
- Change how the sign-ins are stored (Windows `safeStorage`, Android `EncryptedSharedPreferences`)
  or the format of the synced settings and planning documents (every device reads them;
  `docs/planner-spec.md`, section 3).
- Make the worker (`worker/`) store anything beyond the synced settings and planning documents,
  the encrypted calendar sync token, the encrypted extra Google sign-ins, Notion and ClickUp sign-ins and Toggl API
  tokens (several accounts per service), the Google Tasks times sign-in (optional), the ids of disconnected accounts (`tko:`, see `docs/decisions.md`), the phones' push tokens for timer notifications, the list of Google accounts per Notion workspace for Notion change messages and Notion's webhook verification code for 30 minutes (`PRIVACY.md`), or change its addresses: the apps and the
  redirect URLs in the Google, Notion and ClickUp connection settings use them.
- Run anything with administrator rights, or make the installer per-machine.

## Never commit

Secrets, keystores (`*.jks`, `*.keystore`), `keystore.properties`, certificates (`*.pfx`),
passwords, Notion API keys or `.env` files.

## Code rules

- **Windows** (`windows/`): React + Vite UI in `src/`, Electron main process and preload in
  `electron/`. The UI reaches the system only through `src/platform/` (`window.plannerAPI` from
  `electron/preload.cjs` on Windows, `platform/web.js` on the website);
  every IPC handler goes through `handle()` (sender check) and validates its input. Logic lives in
  plain modules (`src/lib/`, `electron/*.cjs` without Electron imports) with `*.test.js(x)` /
  `*.test.cjs` next to them (`node --test`).
- **Android** (`android/`): Kotlin + Jetpack Compose + Material 3, single `app` module, ViewModels
  in `viewmodel/`, network calls (Google, Notion, ClickUp, the Planner server) only in `data/api/`. Logic in plain Kotlin classes without Android
  types so it runs on the JVM.
- **Every logic change gets new or updated unit tests**, in the app it touches.
- **Android stored data and backup:** settings go in the DataStore `planner_settings` (Android backs
  it up); the sign-ins, caches and device-only state go in other files (never backed up). See
  `docs/architecture.md`, "Data storage".
- **All user-visible text is translated.** Windows: `windows/src/locales/` (every language file).
  Android: `values/strings.xml` and **every** `values-xx/strings.xml`. Never hard-code text.
  In Compose, read strings with `stringResource` or `LocalResources`, not `LocalContext` (lint fails).
- A feature both apps have must behave the same in both (see `docs/architecture.md`).
- Store Windows user data in `app.getPath('userData')`, never next to the app.
- Versions are automatic (git tags / release workflow). Don't edit `version` in
  `windows/package.json` or `versionName`/`versionCode` in Gradle.

## Keep docs in sync

- Behaviour change → update `docs/` and, if it touches data, files or the network, `PRIVACY.md`.
- Notable decision (new dependency, architecture choice, Windows/Android version support, …) → add
  a dated entry to `docs/decisions.md`.
- Structure: `docs/structure.md`. Design and flow: `docs/architecture.md`. What is tested and how:
  `docs/testing.md`. Look and feel: follow Material 3 (the `material-design-3-ui` skill) and
  this app's own choices in `docs/design.md`.

## Shared wording
Shared settings and actions use the same words in every app and language (strings are kept in
English, Dutch, German, French, Spanish and Italian).

| Meaning | en | nl | de | fr | es | it |
| --- | --- | --- | --- | --- | --- | --- |
| Theme: follow the device | System | Systeem | System | Système | Sistema | Sistema |
| Theme: light / dark | Light / Dark | Licht / Donker | Hell / Dunkel | Clair / Sombre | Claro / Oscuro | Chiaro / Scuro |
| Settings section | Appearance | Weergave | Darstellung | Apparence | Apariencia | Aspetto |
| Wallpaper colours | Dynamic color | Dynamische kleuren | Dynamische Farben | Couleurs dynamiques | Color dinámico | Colori dinamici |
| Back | Back | Terug | Zurück | Retour | Atrás | Indietro |
| Cancel / Save | Cancel / Save | Annuleren / Opslaan | Abbrechen / Speichern | Annuler / Enregistrer | Cancelar / Guardar | Annulla / Salva |
| Clear | Clear | Wissen | Löschen | Effacer | Borrar | Cancella |
| Retry | Retry | Opnieuw proberen | Wiederholen | Réessayer | Reintentar | Riprova |
| Dynamic color, supporting text | Use colors from your wallpaper | Kleuren van je achtergrond gebruiken | Farben deines Hintergrundbilds verwenden | Utiliser les couleurs du fond d’écran | Usar los colores del fondo de pantalla | Usa i colori dello sfondo |
| Go to settings | Open settings | Naar instellingen | Zu den Einstellungen | Ouvrir les paramètres | Abrir ajustes | Apri impostazioni |
| Setup needed (Notion apps) | Connect to Notion | Verbind met Notion | Mit Notion verbinden | Connexion à Notion | Conéctate a Notion | Collegati a Notion |
| Close a dialog that only shows something | Close | Sluiten | Schließen | Fermer | Cerrar | Chiudi |
| Finish an editing mode | Done | Klaar | Fertig | OK | Listo | Fine |
| Leave an account | Sign out | Uitloggen | Abmelden | Se déconnecter | Cerrar sesión | Esci |
| Screen reader: reorder handle | Reorder | Volgorde wijzigen | Neu anordnen | Réorganiser | Reordenar | Riordina |
| Screen reader: move a row | Move up / Move down | Omhoog / Omlaag | Nach oben / Nach unten | Monter / Descendre | Subir / Bajar | Sposta su / Sposta giù |

- Prefer the shortest clear wording ("System", not "Follow device (Auto)").
- American spelling in English ("color").
- Address the user informally in Dutch, German, Spanish and Italian (je, du, tú, tu) and with
  "vous" in French.
- Labels and buttons in sentence case.
- Help text only says what the screen doesn't: a consequence ("Your SIMKL lists stay as they
  are"), where data goes, or a term people may not know. It never restates a label ("Hide
  specials" needs no "Leave out special episodes"), describes a standard control (drag handles,
  switches, tapping a row) or explains why the app was built this way. One sentence where
  possible; longer setup steps go in an `ExpandableSetting` or the user guide.
- **Subtext under settings rows (Android app).** The line under a row's title follows
  [Android's settings pattern](https://developer.android.com/design/ui/mobile/guides/patterns/settings)
  and [settings guidelines](https://source.android.com/docs/core/settings/settings-guidelines):
  1. A row that holds a value (choice, text, time) shows the current value.
  2. A row that opens another page shows that page's current state when it has one ("Off",
     "3 of 5 shown", "Light · English"). No single state: no subtext. Never a list of what is
     inside the page and never a description of it.
  3. A switch or action row gets subtext only for a consequence, where data goes, or a term people
     may not know: one short sentence. It never restates the label or describes what tapping does.
  4. A longer explanation goes in footer text below the group or on the page the row opens, never
     under the row. Warning and error lines, status lines such as "Offline" and the shared Dynamic
     color line stay as they are.
- Buttons name the action as briefly as the language allows; drop "mark as", "markeren als",
  "als … markieren" and the like when the screen already makes it clear ("Gezien", not
  "Markeren als gezien").

## Decisions stay in this repository
A choice made for this app (a look, a component, a rule) applies to this app only.
- Never copy it into the template (`wimvdon/android-app`) or another app's repository, and
  never write it down as a rule for "all apps" or "every app", unless the owner asks for exactly
  that in their own words.
- When a change looks useful for other apps, say so in the pull request description and let the
  owner decide.
- In the template itself, change only what the owner asks for. Apps made from the template
  later get it; existing apps don't, unless the owner asks.

## Releasing (only when the owner asks)

Actions → Release → Run workflow on `main` → choose `patch`, `minor` or `major`. One release
holds both the Windows installer and the Android APK. See `docs/installation.md`.

Start it only once CI on the newest commit of `main` is green: the release checks that once and
stops within a minute (it doesn't wait) while CI is still running.