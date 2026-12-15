# Planner security audit (2026-12-14)

Scope: worker/ (all routes), windows/electron, windows/src/platform, windows UI XSS sinks, android
manifest/intents/PendingIntents/logging/backup, git history secrets, npm audit. Code review and local
tests only; no request was sent to planner.wim.to or any Google/Notion/ClickUp/Toggl host.
Local proof of concept (no network): /tmp/audit/poc/poc.mjs (imports worker modules with an in-memory KV).
Worker unit tests: 169/169 pass.

## Findings

### S1. Notion webhook verification code is readable and writable without any sign-in (Medium, CONFIRMED)
- worker/src/push.js:293-299 `GET /push/notion` returns the stored `nwcode` to anyone.
- worker/src/push.js:310-314 `POST /push/notion {verification_token}` (no `type`) stores any value, no
  signature or auth, also after NOTION_WEBHOOK_SECRET is configured.
- Reachable: route() in index.js -> handlePush -> handleNotion, no auth. PoC: unauth POST 200, unauth GET
  returns the value.
- Impact: (a) Notion's verification_token is the key Notion signs X-Notion-Signature with, i.e. the value
  the owner stores as NOTION_WEBHOOK_SECRET. Anyone polling GET /push/notion during the 30-minute window
  after (re)verification learns it and can forge Notion events forever after (effect: "tasks" pushes to
  up to 4 accounts' phones; nuisance/battery, no data). (b) An attacker can overwrite the code just before
  the owner reads it (setup sabotage). (c) Unauthenticated KV writes: unlimited POSTs consume the
  account-wide Workers KV write quota (Free plan: 1,000 writes/day); once exhausted every /sync save,
  sign-in store and push registration fails for all users (availability).
- Fix: refuse the verification POST once NOTION_WEBHOOK_SECRET is set, and accept it only once per TTL
  (do not overwrite an existing `nwcode`); protect GET with the owner's Google sign-in (googleUser +
  an OWNER_SUB/owner e-mail variable) or show the code only in `console.log` (Workers logs) instead of
  over HTTP. Add tests in push.test.js.

### S2. Any signed-in account can subscribe to change messages of any Notion workspace id (Low, CONFIRMED)
- worker/src/tokens.js:130 `workspace_id` is taken from the client body; tokens.js:371 and :321 file the
  caller's sub under `nw:<workspace_id>` (tokens.js:62-67) without checking the token reaches that workspace.
- push.js:320 sends to `.slice(-MAX_NOTION_SENDS)` (last 4) of that list.
- PoC: POST /tokens/notion {access_token:'own', workspace_id:<victim ws>} -> `nw:<ws>` = ["attacker"].
- Impact: attacker's phones learn when the victim's workspace changes (timing only, no content); four
  attacker Google accounts push the real users out of the last-4 window, so they stop getting Notion
  change messages. Needs the victim's workspace UUID.
- Fix: derive workspace_id on the server: from the Notion token exchange (/auth/notion/token already sees
  `workspace_id`; sign it into the answer) or GET api.notion.com/v1/users/me with the stored token before
  filing; ignore the client's value. Also send to the first N verified subs, not the last N appended.

### S3. MCP authorization has no Planner consent step naming the client (Low, SUSPECTED)
- worker/src/mcpauth.js:201-231 `/mcp/authorize` goes straight to Google with Planner's static client id;
  Google's consent always says "Planner", never which MCP client asked. Dynamic registration
  (mcpauth.js:166-191) is open to anyone; redirects are limited to claude.ai/claude.com, ChatGPT
  (incl. per-connector `chatgpt.com/connector/oauth/<id>`) and loopback (mcpauth.js:42-48, 112).
- This is the "confused deputy" case in the MCP security best practices (OAuth proxy with a static
  client id must get per-client user consent). Exploit needs a hosted callback that completes a flow
  started by another user (e.g. an attacker-created ChatGPT connector whose callback id the victim's
  browser lands on); not verifiable without calling those hosts.
- Fix: show a small Planner consent page at /mcp/authorize ("<client_name> at <redirect host> wants
  access to your Planner") with a POST confirm bound to the signed state, before redirecting to Google.

### S4. Windows auto-updates are not code-signed (Low, CONFIRMED by config)
- windows/package.json `build.win` has no signing/`publisherName`; electron-updater then only checks the
  sha512 in latest.yml from the same GitHub release. Whoever can publish a release on wim-to/planner (or
  steal a token with release rights) gets code execution on every installed PC at the next update.
- Fix: sign the installer (Azure Trusted Signing or a certificate) and set `win.publisherName`; at least
  protect the release workflow (environment approval, restricted token). Owner decision; record in
  docs/decisions.md.

### S5. One secret (STATE_SECRET) roots every key (Low / design)
- Sign-in state HMAC (oauth.js:85-96), MCP client ids (mcpauth.js:99), watch/hook tokens (push.js:191),
  AES-GCM for stored sign-ins (tokens.js:88), MCP tokens (mcpauth.js:70), calsync token (calsync.js:33),
  Google Tasks master token (gtasktimes.js via tokens.seal). Labels give domain separation, so no
  cross-use bug found, but a leak exposes everything and rotation is impossible without logging every
  user out and losing all stored sign-ins. A separate TOKEN_KEY with key ids would allow rotation;
  changes the stored format, so ask the owner first (CLAUDE.md).

### S6. Google Tasks times stores an Android master token (Medium impact, design, documented)
- worker/src/gtasktimes.js:607-646 stores `master` (sealed) in KV `gtt:<sub>`. A master token is an
  account-wide Google credential (any scope, any Google service), far beyond the Tasks scope. Combined
  with S5, a leak of KV + STATE_SECRET = full takeover of each connected Google account. Owner chose this
  knowingly (docs/decisions.md, 2026-12-04); worth restating in the UI/PRIVACY.md wording and keeping off
  by default.

### S7. Watch/hook token never expires and is shared by all webhook kinds (Low, CONFIRMED)
- push.js:197-214: the token is `<sub>.<HMAC>` for the life of STATE_SECRET and the same value is used for
  Google Calendar channels and ClickUp/Toggl webhook URLs (push.js:259). It also discloses the Google
  account id. Anyone who sees one webhook URL (ClickUp/Toggl webhook settings, logs) can trigger change
  pushes to that user's phones indefinitely. Fix: per-purpose tokens (`calendar:`, `clickup:`, `toggl:`)
  with a version/epoch the user can bump; per-sub rate limit on sends.

### S8. Revoked Google tokens keep working up to 5 minutes (Low, CONFIRMED)
- worker/src/sync.js:43-62 caches token->sub per isolate for CACHE_MS = 5 min. Signing out/revoking at
  Google does not stop /sync, /tokens, /push etc. at once. Acceptable trade-off; document or shorten.

### S9. Android: other apps can make Planner read its own private files as a calendar file (Low, SUSPECTED)
- android/app/src/main/AndroidManifest.xml VIEW filter with `file` scheme and SEND with EXTRA_STREAM;
  MainActivity.kt:100-110 passes any `file://`/`content://` URI to vm.importIcsFile without checking the
  path is outside Planner's data dir. A malicious app can send file:///data/data/to.wim.planner/... ;
  content is only parsed as ICS and shown in-app (no exfiltration path found). Fix: drop the `file`
  scheme (Android 7+ apps send content://) or reject paths under `applicationInfo.dataDir`.

### S10. No rate limiting on authenticated worker endpoints (Low)
- Any Google account that can sign in to Planner can call /places (billed PLACES_API_KEY), store 2x256 KB
  documents and 10 sign-ins per service, and drive KV writes. Fix: Cloudflare rate-limiting rule per
  sub/IP on /places/* and /sync/*, and confirm the Google OAuth client's user type/test-user list.

## Informational
- android/app/google-services.json (committed) holds Firebase API key AIzaSyCj...b-Q. Normal for Android
  Firebase config, not a secret; make sure it is restricted to the Android app (package + SHA-1) and the
  FCM/Installations APIs in Google Cloud.
- Web version keeps the main Google refresh token in localStorage (windows/src/lib/webSession.js:53,
  436-440): any XSS = account takeover. Mitigated by the strict CSP (no inline script, script-src 'self')
  and no HTML sinks; keep it that way.
- worker/src/proxy.js:358 blocks `..`/`.` but not encoded `%2e%2e`/`%2f` like apiRequest.cjs:76 does; host
  is fixed and the token is the caller's own, so no impact. Align for parity.
- npm audit --omit=dev (windows): 0 vulnerabilities. Full audit: 14 (13 moderate, 1 high: tar,
  minimatch, glob via electron-builder/eslint), all dev/build-time only, not shipped and not reached by
  app or worker code; `npm audit fix` when convenient. worker: no dependencies (no lockfile).
- Git history: no client secrets, keystores, .env, .pfx or private keys committed; only test dummies.

## Checked and sound
- Worker tenancy: every /sync, /tokens, /calsync, /push (devices, timer, watch), /gtasktimes, /places
  route derives the account from googleUser (tokeninfo, `aud`/`azp` == Planner client id, `profile`
  scope required so extra-account tokens cannot act as accounts). Keys are built only from that sub;
  no client-supplied account id is used for another user's data. acct ids are validated (`isAcct`), PUT
  to unknown acct refused. AccountWriter Durable Object is not routable from outside.
- /calsync/token checks the refresh token belongs to the caller (calsync.js:371-374).
- MCP: every tools/call runs with sub + Google token from the sealed access token (AES-GCM, kind-tagged,
  expiry); tools read only that sub's settings/tokens; IDs into Google/Notion/ClickUp URLs are
  encodeURIComponent'ed on fixed hosts; batch <= 20, body <= 256 KB; refresh/code bound to client hash,
  redirect_uri and PKCE S256.
- App OAuth: HMAC-signed state with 15-min expiry, PKCE verifier required at /token, platform-fixed
  redirect targets (web origin, 127.0.0.1:<port>, planner:// links), mcp states refused at /token,
  messagePage escapes HTML and sets CSP/X-Frame-Options; refresh tokens of Notion stay server-side.
- Token encryption: AES-GCM with random 12-byte IV per seal, keys derived per purpose.
- CORS: only the MCP/OAuth metadata endpoints send `*` (bearer auth, no cookies); /api proxy requires
  same-origin (Sec-Fetch-Site/Origin) and forwards only authorization/content-type/notion-version.
- Website: _headers sets frame-ancestors 'none', X-Frame-Options DENY, nosniff; meta CSP strict.
- Electron: contextIsolation, sandbox, nodeIntegration false; every ipcMain handler goes through
  handle()/on() with isTrustedSender (app://bundle only); inputs validated (apiRequest.cjs fixed hosts,
  path/encoded-dot checks, method allowlists); will-navigate/new-window/webview blocked; all permissions
  denied; openExternal https-only; app:// path traversal blocked; fuses (runAsNode off, asar integrity,
  only-asar, no NODE_OPTIONS/inspect); sign-in callback server on 127.0.0.1; tokens in safeStorage.
- XSS: no dangerouslySetInnerHTML/innerHTML/eval; the one data-driven href (LinkTextArea) only takes
  https:// or www. links; openExternal (web and Windows) https-only; place/maps links are built with
  URL-encoding.
- Android: receivers/services not exported except launcher/auth/import activity, widget config activity
  and WatchListener (required for Wear); all PendingIntents FLAG_IMMUTABLE; no logging of tokens; backup
  only planner_settings DataStore; sign-ins in EncryptedSharedPreferences; no WebView/cleartext/custom
  TrustManager; data-derived VIEW links go through Links.web (https only).
- Stored data matches CLAUDE.md/PRIVACY.md (settings/planning docs, sealed sign-ins, calsync token +
  run counts, gtasktimes sign-in, push tokens, Notion workspace list, nwcode 30 min, short locks/notes).
- Recent change (70569f0^..HEAD): only mcproutines.js routine ordering from the user's own settings;
  input is type-checked (routineRank), no security impact.
