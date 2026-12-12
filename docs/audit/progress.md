# UX run progress (2026-12-11)

Brief: Wim's autonomous UX, audit and release run over the phone app (with Wear OS), the website
and the Windows app. Read this first when resuming.

## Phase

4 (improve): PC/web done; phone, widgets and watch under review. PR 264.

## Set-up

- PC and website: the UI from `windows/dist` with the demo data of `testers/desktop/demo-api.js`
  in Playwright (Chromium), at 390, 820 and 1366 px, light and dark, Dutch; also empty account,
  offline and signed out. Script kept outside the repository (Playwright is not a dependency).
- Phone and watch: the Emulator workflow (`docs/testing.md`); screenshots on branch
  `emulator-results/<branch>`. No emulator in this container (no KVM).
- Baseline gate: Windows 741 tests pass, lint clean, UI builds; worker tests pass; CI green on main.

## Done

- UX-1 (High, PC/web): the kind tabs at the top of Nieuw were squeezed to 2 px by the long form.
- UX-2 (Medium, website on a phone): the welcome card's "Aanmelden met Google" ran out of the card.
- UX-3 (Medium, website on a phone): the running timer in the top bar was cut off.
- UX-4 (Low, PC/web): names on a day line ran together ("Vrije dag,Kerstmis").
- UX-5 (Medium, PC/web): Taken/Tijd columns stayed 300 px and cut titles next to empty space.
- B1 (Medium, PC/web): starting a timer replaced another form with unsaved changes.
- B2 (Medium, PC/web): moving a time slot re-planned its completed tasks (Android already skipped them).
- S4 (Low, Android): a meeting's video link was opened whatever its scheme; now https only, as Windows.
- UX-6 (PC/web parity): the website installs as an app with the jump list's four shortcuts
  (Taken, Timer starten, Nieuwe afspraak, Nieuwe taak); tray/jump-list actions ask before
  replacing an unsaved form.
- UX-7 (phone): the emulator run pins and pictures every widget (light and dark) and lists the
  launcher shortcuts.
- UX-8 (watch): a Wear OS emulator job pictures every watch screen with made-up data.
- S5 (build): cross-spawn and tar updated in the Windows build tools (Dependabot critical).
- UX-9 (Medium, phone): launcher shortcuts and notifications used the phone's language, not the app's.

## Next

- Review the phone, widget and watch pictures (PR 264's emulator run); fix Medium and High.
- Full gate, merge PR 264, minor release, website smoke test, report.

## Open decisions

None.
