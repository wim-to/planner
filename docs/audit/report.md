Full audit of Planner, 2026-12-04. Areas: functional bugs, visual bugs, architecture, account and data security.

# Counts

| Severity | Found | Fixed | Open or proposal |
| --- | --- | --- | --- |
| Critical | 0 | 0 | 0 |
| High | 0 | 0 | 0 |
| Medium | 5 | 5 | 0 |
| Low | 13 | 0 | 13 |

# Findings

Details of each finding (what happens, how it is reached, evidence) are in `docs/audit/findings.md`.

| Id | Title | Severity | Evidence | Status | Note |
| --- | --- | --- | --- | --- | --- |
| F1 | "Whole series" move shifts by elapsed ms, off by 1 h across a DST change | Medium | CONFIRMED (Windows, RUN); SUSPECTED (Android) | **FIXED** | Windows, website and Android; tests added |
| F2 | Windows reads date-only Notion dates as UTC, Android as local | Medium | CONFIRMED (RUN) | **FIXED** | test added |
| F3 | Account deleted after a 1.5 s wait when a refresh fails (rotating tokens, eventual KV) | Medium | SUSPECTED | **FIXED** | One refusal keeps the sign-in; it is removed when refused again at least 5 minutes later; tests added |
| F4 | Non-atomic read-then-write on KV can lose an update | Medium | SUSPECTED | **FIXED** | Settings and planning saves go through one writer per account (a Durable Object that stores nothing); tests added. Not yet run on Cloudflare itself. The sign-in index and phone list (Low) are unchanged |
| F5 | No request timeouts in Windows main, web and worker upstream fetches (Android has them) | Medium | CONFIRMED (READ) | **FIXED** | 30 seconds on Windows, the website and the server's own calls; a slow service is handled like no connection, as on Android; tests added |
| F6 | Proxy allows any path and method for Toggl/Notion/ClickUp; PRIVACY.md and Windows whitelist say narrower | Low | CONFIRMED | **OPEN** | Low: not fixed in this audit |
| F7 | Cron can starve later accounts; KV calls not counted against the subrequest budget | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| F8 | 413 too_large (256 KB) is only shown as a generic error; the size check uses string length not bytes | Low | CONFIRMED (READ) | **OPEN** | Low: not fixed in this audit |
| F9 | Worker sign-in result page only en/nl; apps have 6 languages | Low | CONFIRMED | **OPEN** | Low: not fixed in this audit |
| F10 | Cloudflare Web Analytics beacon probably blocked by the CSP, mismatching PRIVACY.md/decisions | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| F11 | Main Google sign-out leaves the server calsync refresh token and cron running | Low | CONFIRMED (READ) | **OPEN** | Low: not fixed in this audit |
| F12 | Restored `planner_settings` may be pushed to a different account after a NEW sign-in | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| F13 | A stray `planner://auth` link cancels a pending sign-in | Low | CONFIRMED (READ) | **OPEN** | Low: not fixed in this audit |
| F14 | Replayed offline creates for Notion/ClickUp/gtasks have no idempotency key | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| F15 | Installer/updater not code-signed as far as seen; update trust rests on the GitHub release | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| F16 | Token validity cached 5 min after revoke; tokeninfo expiry not rechecked | Low | CONFIRMED (READ) | **OPEN** | Low: not fixed in this audit |
| F17 | Upstream fetch errors (tokeninfo, token exchange) throw an unhandled 500 | Low | CONFIRMED (READ) | **OPEN** | Low: not fixed in this audit |
| F18 | Exported MainActivity accepts extra `open=play:<taskId>` from any app and starts a timer | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |

# Proposals

None left. F5, F3 and F4 were approved by Wim on 2026-12-04 and are built (see the table above and `docs/decisions.md`).

# Visual pass

Windows (30 screenshots from the Screenshots workflow on `main`) and Android (127 emulator screenshots on `main`), reviewed with the Material 3, UI/UX and antislop checks. Signed-out screens only on Windows.

| id | what | severity | status |
| --- | --- | --- | --- |
| PV-1 | Windows screenshots in dark theme showed a white page behind the cards. Not an app bug: Windows paints Mica behind the transparent page and a screenshot holds the page alone. The screenshot tool now fills that part with the colour Windows uses without Mica. | Medium | FIXED (tool) |
| PV-2 | Windows, Accounts, Dutch: the help line under Google was cut off ("waarmee Pl…"). It now wraps; only the account name is cut when too long. | Medium | FIXED |
| PV-3 | Windows, Accounts: an empty box drew a stray line under Notion, ClickUp and Toggl. | Low | FIXED |
| PL1 | Android: the calendar title was cut to "Dece…" when the offline sign joined the buttons, and "Januari 20…" in another year. The month is now abbreviated when it has no room. | Medium | FIXED |
| PL2 | Android week view: blocks show only "O…", all-day chips only "Deadli…" (seven columns on a phone). | Low | OPEN |
| PL4 | Android widget title cut to "Vrijdag 4 dec…". | Low | OPEN |

Not judged: the signed-in Windows calendar (no account in CI), dark theme on a real Windows 11 PC, large text and landscape of the signed-in Android screens.

# Verified sound

- Worker authorisation: every `/sync`, `/tokens`, `/calsync`, `/push`, `/gtasktimes` route resolves the user from the Google `sub` of a checked token and keys storage by it; no IDOR found.
- The extra Google accounts' token (no `profile` scope) cannot act as a Planner account.
- `/tokens` never returns refresh tokens to the apps; sealed with AES-GCM.
- calsync PUT checks the Google account (`wrong_account`).
- OAuth state: HMAC, expiry, PKCE, platform and loopback port bound in state.
- Sign-in result page escapes output and sets a CSP.
- Proxy: same-origin check, no path traversal, no credentials stored.
- Windows: contextIsolation, sandbox, nodeIntegration off, navigation and window.open blocked, permissions denied, `handle()` sender check, input validation, bundle path traversal guard, `shell:openExternal` https only, strict CSP.
- Website: X-Frame-Options DENY, frame-ancestors none, no innerHTML/eval.
- Android: only MainActivity exported; PendingIntents immutable; backup rules limited to `planner_settings`; clean-up on sign-out is thorough.
- `npm audit --omit=dev` clean; no secrets in git history; locale files in parity.

# Residual risks

Android unit tests and lint were not run here (CI runs them). Live Cloudflare behaviour, the installer's code signing and the Firebase key's restrictions could not be checked.

# Gates, baseline and final

| Gate | Baseline | Final |
| --- | --- | --- |
| Windows `npm test` | 447 pass | 449 pass |
| Windows lint (changed files) | clean | clean |
| Worker `npm test` | 107 pass | 107 pass |
| Android tests and lint | green on main (CI) | CI on this pull request |

# UX and audit run, 2026-12-11

Released as [v1.52.0](https://github.com/wim-to/planner/releases/tag/v1.52.0) (PR #264, minor).
User-facing notes with pictures: `docs/audit/release-notes-1.52.0.md`.

Delta audit (bugs, security, architecture) since the 2026-12-04 audit, a visual review of the PC
app and website (Playwright, demo data, 390/820/1366 px, light and dark), and pictures of the
phone, every home-screen widget, the launcher shortcuts and the watch from the emulator runs.
Before/after pictures are in `docs/audit/ux-changes.md`.

## Counts

| Severity | Found | Fixed | Open or proposal |
| --- | --- | --- | --- |
| Critical | 0 in the apps (1 in a build tool) | 1 | 0 |
| High | 1 | 1 | 0 |
| Medium | 7 | 7 | 0 |
| Low | 13 | 3 | 10 |

## Fixed

| Id | Title | Severity | Platforms |
| --- | --- | --- | --- |
| UX-1 | Nieuw's kind tabs squeezed to 2 px under the long form | High | PC, website |
| UX-2 | Welcome card's sign-in button ran out of the card on a phone | Medium | website |
| UX-3 | Running timer cut off in the top bar on a phone | Medium | website |
| UX-5 | Taken/Tijd columns stayed 300 px and cut titles next to empty room | Medium | PC, website |
| B1 | Starting a timer replaced a form with unsaved changes | Medium | PC, website |
| B2 | Moving a time slot re-planned its completed tasks | Medium | PC, website (as Android) |
| UX-6 | Website had no install or shortcuts; tray/jump list replaced unsaved forms without asking | Medium (parity) | website, PC |
| UX-9 | Launcher shortcuts and notifications in the phone's language instead of the app's | Medium | Android |
| UX-4 | "Vrije dag,Kerstmis": space after the comma dropped | Low | PC, website |
| S4 | Meeting link opened whatever its scheme | Low | Android (as Windows) |
| S5 | Build tools used cross-spawn 7.0.6 (Dependabot critical, Windows-only command injection) and tar 7.5.22 | Critical/High, dev only | build |
| UX-7/8 | Widgets, launcher shortcuts and watch screens were never pictured | Low (coverage) | phone, watch |

## Open (Low)

- B3: a meeting link that is no longer valid still pulls its task back to the meeting (both apps).
- B4: completing a task fails silently when its Notion database changed shape.
- B5: a meeting note is left behind when linking it to the event fails.
- B6: small parity differences in timer readiness and title sorting between the apps.
- S1 (SUSPECTED): the ChatGPT/Claude connector shows no consent page of its own (proposal below).
- S2: the Maps button opens any https location text.
- S3: any app can clear Planner's notifications through MainActivity's cancel extra.
- Wear MainActivity accepts `action=stop` from any app on the watch.
- The Windows tray shows "Timer starten" without a time project; Android hides it.
- The remaining Dependabot alerts (tar before 8, glob, minimatch) are in electron-builder's
  build-time tooling only and need its next major; nothing in the apps or the server uses them.
- Visual: overlapping events become narrow chips; on a phone at 200 % font the date dialog's
  "Tijd toevoegen" tab is cut; settings overview subtexts list contents.

## Proposals (not built)

- S1: a consent page on the server before a connector gets access (changes the OAuth flow that
  installed connectors use, so it needs a decision).
- B3: drop a task's link to a meeting once the meeting is gone, on both apps at once.

## Verified sound

Windows security setup unchanged; `npm audit --omit=dev` 0 vulnerabilities; worker tests 163
pass; no new network hosts, permissions or dependencies; watch screens (21 pictures) aligned with
no crash.

## Gate

Baseline: Windows 741 tests, lint clean; worker 163. Final: Windows 746 tests, lint clean, UI
builds; worker 163; Android unit tests and lint green in CI; Android script tests 36.

## Release gate (v1.52.0)

CI green on the merged head (Windows checks, Windows build, Android, Worker); the release holds
the Windows installer, the phone APK and the watch APK; the website at planner.wim.to serves the
new build (welcome card with the stacked buttons, `manifest.webmanifest` as
`application/manifest+json`, `?open=` taken out of the address). The Android emulator job's
remaining failures (week-swipe burst, settings-gtasktimes, two sheet filters) also fail on `main`
and are test-timing issues, not app behaviour.

## Summary

No Critical or High finding is open. One High (Nieuw's tabs), seven Medium and three Low findings
were fixed across PC, website and phone, the build tools' critical alert was closed, and widgets,
launcher shortcuts and watch screens are now pictured on every emulator run. Ten Low findings and
two proposals (connector consent page, meeting-link clean-up) remain for a later pass.
