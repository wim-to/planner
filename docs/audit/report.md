Full audit of Planner, 2026-12-04. Areas: functional bugs, visual bugs, architecture, account and data security.

# Counts

| Severity | Found | Fixed | Open or proposal |
| --- | --- | --- | --- |
| Critical | 0 | 0 | 0 |
| High | 0 | 0 | 0 |
| Medium | 5 | 2 | 3 |
| Low | 13 | 0 | 13 |

# Findings

Details of each finding (what happens, how it is reached, evidence) are in `docs/audit/findings.md`.

| Id | Title | Severity | Evidence | Status | Note |
| --- | --- | --- | --- | --- | --- |
| F1 | "Whole series" move shifts by elapsed ms, off by 1 h across a DST change | Medium | CONFIRMED (Windows, RUN); SUSPECTED (Android) | **FIXED** | Windows, website and Android; tests added |
| F2 | Windows reads date-only Notion dates as UTC, Android as local | Medium | CONFIRMED (RUN) | **FIXED** | test added |
| F3 | Account deleted after a 1.5 s wait when a refresh fails (rotating tokens, eventual KV) | Medium | SUSPECTED | **OPEN** | Suspected: needs a test against live Cloudflare KV; see proposals |
| F4 | Non-atomic read-then-write on KV can lose an update | Medium | SUSPECTED | **OPEN** | Suspected: needs a design change (one writer per account); see proposals |
| F5 | No request timeouts in Windows main, web and worker upstream fetches (Android has them) | Medium | CONFIRMED (READ) | **PROPOSAL** | Request timeouts: behaviour change, see proposals |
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

- **F5, no time limits on requests (Windows, website, server).** A service that never answers keeps a spinner forever; Android gives up after 20 to 30 seconds. Proposed: the same limits on Windows, the website and the server's calls to Google, Notion, ClickUp and Toggl. Left out because it changes what users see when a service is slow, and needs trying against the real services.
- **F3, the server can drop a sign-in when two renewals cross.** It waits 1.5 s for the other renewal and then deletes the account when Notion refuses the old refresh token. Proposed: only delete after a second refusal some minutes later. Not reproduced here (needs Cloudflare).
- **F4, two devices saving at the same moment can lose one change on the server.** Proposed: keep each account's documents in a Durable Object (one writer), as Time Tracker does. An architecture change.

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
