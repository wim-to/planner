# Findings

No Critical or High findings. Evidence: RUN = reproduced by a script, READ = from reading code.

| id | area | title | severity | status | file:line |
| --- | --- | --- | --- | --- | --- |
| F1 | planning/DST | "Whole series" move shifts by elapsed ms, off by 1 h across a DST change | Medium | CONFIRMED (Windows, RUN); SUSPECTED (Android) | windows/src/lib/recurring.js:142; android/.../PlannerRepository.kt:1574 |
| F2 | parity/time | Windows reads date-only Notion dates as UTC, Android as local | Medium | CONFIRMED (RUN) | windows/src/lib/timeTracking.js:145,153 |
| F3 | worker/tokens | Account deleted after a 1.5 s wait when a refresh fails (rotating tokens, eventual KV) | Medium | SUSPECTED | worker/src/tokens.js:38,195 |
| F4 | worker/sync | Non-atomic read-then-write on KV can lose an update | Medium | SUSPECTED | worker/src/sync.js:67-77 |
| F5 | availability | No request timeouts in Windows main, web and worker upstream fetches (Android has them) | Medium | CONFIRMED (READ) | windows/electron/apiRequest.cjs:142; worker/src/proxy.js |
| F6 | worker/proxy | Proxy allows any path and method for Toggl/Notion/ClickUp; PRIVACY.md and Windows whitelist say narrower | Low | CONFIRMED | worker/src/proxy.js |
| F7 | worker/calsync | Cron can starve later accounts; KV calls not counted against the subrequest budget | Low | SUSPECTED | worker/src/calsync.js:397 |
| F8 | sync | 413 too_large (256 KB) is only shown as a generic error; the size check uses string length not bytes | Low | CONFIRMED (READ) | worker/src/sync.js:17,75 |
| F9 | i18n | Worker sign-in result page only en/nl; apps have 6 languages | Low | CONFIRMED | worker/src/page.js |
| F10 | privacy | Cloudflare Web Analytics beacon probably blocked by the CSP, mismatching PRIVACY.md/decisions | Low | SUSPECTED | windows/vite.config.js |
| F11 | sign-out | Main Google sign-out leaves the server calsync refresh token and cron running | Low | CONFIRMED (READ) | windows/src/store/useStore.js (signOut) |
| F12 | android/backup | Restored `planner_settings` may be pushed to a different account after a NEW sign-in | Low | SUSPECTED | android/.../PlannerApp.kt:183-185 |
| F13 | android/auth | A stray `planner://auth` link cancels a pending sign-in | Low | CONFIRMED (READ) | android/.../MainActivity.kt |
| F14 | outbox | Replayed offline creates for Notion/ClickUp/gtasks have no idempotency key | Low | SUSPECTED | windows/src/lib/outbox.js |
| F15 | updates | Installer/updater not code-signed as far as seen; update trust rests on the GitHub release | Low | SUSPECTED | windows/package.json, windows/electron/updater.cjs |
| F16 | worker/auth | Token validity cached 5 min after revoke; tokeninfo expiry not rechecked | Low | CONFIRMED (READ) | worker/src/sync.js:53 |
| F17 | worker | Upstream fetch errors (tokeninfo, token exchange) throw an unhandled 500 | Low | CONFIRMED (READ) | worker/src/sync.js, worker/src/index.js |
| F18 | android/intent | Exported MainActivity accepts extra `open=play:<taskId>` from any app and starts a timer | Low | SUSPECTED | android/.../MainActivity.kt:97; ui/MainScreen.kt:326 |

## Details

### F1 Series shift across DST (Medium)
What: moving one occurrence of a recurring event with "whole series" adds the elapsed milliseconds to the master start. When the master and the moved occurrence are on different sides of a DST change, the master lands one hour off in wall-clock time.
Reached by: edit an occurrence, choose "all events", change the time.
Evidence: RUN with TZ=Europe/Brussels, a series moved across the October change gave 11:00 where 10:00 was expected. Android uses `ms + shift` (read only).
Fix: shift by local calendar days plus minute-of-day difference in the event's zone, not by milliseconds.

### F2 Date-only values (Medium)
What: `new Date("2026-12-07")` is UTC midnight. In Brussels it shows 01:00, in New York the previous day. Android's `Dates.parse` treats date-only as local start of day. Windows `isDateOnly` also uses `length === 10` where Android uses `<= 10`.
Evidence: RUN. Fix: one shared parser that treats date-only as local.

### F3 Account removal race (Medium)
What: `renew` waits `RACE_WAIT_MS` (1.5 s) to see whether another device already renewed, and removes the account if not. With Notion's rotating refresh tokens and KV's eventual consistency two colos can disagree, which deletes a valid account.
Evidence: READ only; propagation not tested live. Fix: do not delete on a single 400; mark as needing re-sign-in and keep the sealed token until a second failure or user action.

### F4 Lost update on sync PUT (Medium)
What: GET then PUT of the document is not atomic and KV is eventually consistent, so two devices saving inside the propagation window can overwrite each other despite baseUpdatedAt/409. The same pattern exists in the tokens index and `dev:<sub>` (Low).
Evidence: READ. Fix: move per-user documents and indexes to a Durable Object, or accept and document it.

### F5 Missing timeouts (Medium)
What: Windows `net.fetch`, the web `fetch` and the worker's upstream `fetch` have no timeout. A hung request keeps the outbox and UI busy. Android's OkHttp has 20/30 s.
Fix: AbortSignal.timeout on every call.

### F6 Proxy is wider than documented (Low)
PRIVACY.md says the Toggl path is only for timers and entries; the worker proxy forwards any path and method, and the Windows `apiRequest.cjs` has a whitelist the worker lacks. The caller still needs its own token, so no new access, only a policy mismatch. Fix: mirror the whitelist in proxy.js.

### F7 Cron starvation (Low)
Accounts are iterated in key order with a shared budget; an early account that stays `incomplete` can starve the rest. KV operations are not counted, so the Free plan limit of 50 subrequests may be hit. Not tested live.

### F8 Size limit handling (Low)
`text.length` is compared to a byte limit, so multi-byte text can exceed 256 KB; clients show only a generic error on 413.

### F9 Sign-in page languages (Low)
`page.js` has en and nl only.

### F10 Analytics beacon vs CSP (Low)
The CSP meta (default-src 'self') probably blocks Cloudflare's injected beacon; docs say it is used. Check in a browser.

### F11 Google sign-out (Low)
Windows `signOut('google')` is local. The sealed calsync token and the cron stay until sync is turned off or `/calsync/clear` is called.

### F12 Backup restore (Low)
After a restore, `beforeMainSignIn(NEW)` only calls `forgetLoaded`, keeping restored settings; an UNKNOWN account does clear. A different Planner account could receive the old settings.

### F13 Auth deep link (Low)
Another app can open `planner://auth` and clear the pending verifier. PKCE protects the code; only the sign-in is cancelled.

### F14 Outbox idempotency (Low)
Google events use a client id. Notion, ClickUp and Google Tasks creates do not, so a processed request with a lost response can be duplicated on replay.

### F15 Update trust (Low)
No code-signing configuration seen for the Windows installer; auto-update trusts GitHub Releases of this repo. Not verified in CI settings.

### F16 Token cache (Low)
`googleUser` caches a valid tokeninfo result for 5 minutes, so a revoked token works for up to 5 minutes.

### F17 Unhandled upstream errors (Low)
A network failure to tokeninfo or the token endpoint throws and returns 500 instead of a clean 502.

### F18 Exported activity extra (Low)
Any app can send an explicit intent to MainActivity with `open=play:<taskId>`; if that task is loaded a Notion timer starts. Needs a known task id (a Notion page id). Other targets only open UI. Fix: accept `open` only from PendingIntents created by the app (e.g. a signed token) or for non-mutating targets.

## Verified sound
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
