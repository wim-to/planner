# Audit scope

Repo: wimvdon/planner (read-only audit, no source changed). Date: 2026-12-04.

## In scope
- `windows/` Electron app and the React UI (also built as the website in `web/`).
- `worker/` Cloudflare Worker (planner.wim.to): auth, proxy, sync, tokens, calsync, push, gtasktimes.
- `android/` Kotlin/Compose app (read by hand only; Gradle not run).
- `.github/workflows`, `docs/`, `PRIVACY.md`, committed config.

## Out of scope
- Anything live: no production host was contacted. Cloudflare dashboard (KV contents, secrets, WAF, rate-limit rules), Google Cloud console (OAuth consent screen, API key restrictions), Notion/ClickUp developer settings, Firebase console, Play Store and GitHub release settings.
- Android build, unit tests and lint; emulator; screenshots; Playwright rendering.
- Third-party services' own security (Google, Notion, ClickUp, Toggl, Firebase).

## Production references found in config
| Kind | Value | Where |
| --- | --- | --- |
| Worker name / route | `planner`, `planner.wim.to` | worker/wrangler.toml |
| KV binding | `SYNC` | worker/wrangler.toml |
| Cron | every 15 minutes (calendar sync) | worker/wrangler.toml |
| Google OAuth client id (public) | 191412597968-bkgf7ihs66rtvib5ob3bilg66guvpahn.apps.googleusercontent.com | worker/wrangler.toml |
| Notion OAuth client id (public) | 426d872b-594c-8113-aa33-0037aff02d71 | worker/wrangler.toml |
| ClickUp client id (public) | I1G28CD2NR11YWRLHOXNXPZ7G8X5W1XN | worker/wrangler.toml |
| Firebase / FCM project | `planner-wim` (number 280834453173) | android/app/google-services.json, worker FCM |
| Android package | `to.wim.planner` (+ `.debug`) | android/app/build.gradle.kts |
| Windows appId | per windows/package.json (unchanged) | windows/package.json |
| Store listing | Google Play (to.wim.planner); Windows installer via GitHub Releases | docs/installation.md |
| Live key reference | Firebase Web/Android API key in google-services.json (public by design; restriction unknown) | android/app/google-services.json |
| Secrets (names only, values not in repo) | GOOGLE_CLIENT_SECRET, NOTION_CLIENT_SECRET, CLICKUP_CLIENT_SECRET, STATE_SECRET, FCM_SERVICE_ACCOUNT; CI: ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD | wrangler secrets, GitHub secrets |
