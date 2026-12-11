# UX run progress (2026-12-11)

Brief: Wim's autonomous UX, audit and release run over the phone app (with Wear OS), the website
and the Windows app. Read this first when resuming.

## Phase

3-4 (unify and improve), PC/web first; phone and watch from the emulator run on `main`.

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

## Next

- Phone and watch captures from the emulator run; compare with PC/web per flow.
- Full gate, pull request, merge, minor release.

## Open decisions

None.
