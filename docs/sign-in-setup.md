# Setting up Planner's server and sign-in

Planner signs in to Google (Calendar), Notion and ClickUp through a small Cloudflare Worker
(`worker/`) at **https://planner.wim.to**. It holds the three client secrets, which can't be kept
safely inside an app or a web page, and only swaps each service's one-time sign-in code for a token
(and renews Google and Notion tokens). The same worker serves the web version (`web/public/`) and
forwards the web version's Notion and ClickUp calls, because a web page may not call those APIs
itself. Apart from two small documents per Google account (settings and planning, `/sync/…`,
in the account's Durable Object, with a copy in Workers KV) and, for accounts that turn on automatic calendar sync, an encrypted Google renewal
token plus the time of the last sync run (`/calsync/…`), and the Notion and ClickUp sign-ins per
Google account, encrypted (`/tokens…`, so they follow the Google account to every device), and
the phones' push addresses for the timer notifications (`/push/…`), it stores nothing. It also runs that
calendar sync every 15 minutes (a cron trigger), and passes timers started on Windows or the website
on to the phones through Firebase Cloud Messaging (section 5).

This is a one-time setup. Each value goes in exactly one place:

| Value | Where it comes from | Where it goes |
|---|---|---|
| Google OAuth client ID | Google Cloud (section 1), project `planner-516108`, client "Planner" | `worker/wrangler.toml` (`[vars]`, `GOOGLE_CLIENT_ID`): it is public |
| Google OAuth client secret | Google Cloud (section 1) | Cloudflare, worker secret `GOOGLE_CLIENT_SECRET` |
| Notion OAuth client ID | Notion (section 2) | `worker/wrangler.toml` (`NOTION_CLIENT_ID`) |
| Notion OAuth client secret | Notion (section 2) | Cloudflare, worker secret `NOTION_CLIENT_SECRET` |
| ClickUp client ID | ClickUp (section 3) | `worker/wrangler.toml` (`CLICKUP_CLIENT_ID`) |
| ClickUp client secret | ClickUp (section 3) | Cloudflare, worker secret `CLICKUP_CLIENT_SECRET` |
| State secret | You make it up (a long random password) | Cloudflare, worker secret `STATE_SECRET` |
| Firebase service account key (JSON) | Firebase (section 5), project `planner-wim` | Cloudflare, worker secret `FCM_SERVICE_ACCOUNT` |
| Google Maps Platform API key (Places API (New) only) | Google Cloud (section 7), project `planner-516108` | Cloudflare, worker secret `PLACES_API_KEY` |

The secrets never go in the repository or in an app. Android signing has its own four GitHub
secrets: see [installation.md](installation.md).

## 1. Google Cloud: Calendar API and the OAuth client

In the [Google Cloud console](https://console.cloud.google.com), create a project **Planner**.

1. **APIs & Services → Library:** enable **Google Calendar API**, **Google Tasks API** and **Google People API** (contacts as
   guest suggestions). For attachments also the two of section 8.
2. **Google Auth Platform → Branding** (the consent screen): app name Planner, support e-mail,
   home page `https://planner.wim.to`, privacy policy `https://planner.wim.to/privacy`, authorised
   domain `wim.to`. **No logo:** uploading one makes Google require verification first.
3. **Audience:** *External*. Then **Publish app** (status *In production*) without asking for
   verification. In *Testing*, sign-ins stop working after 7 days. Unverified, Google shows a
   "Google hasn't verified this app" warning at sign-in and allows at most 100 users, which is fine
   for your own use. Verification (domain in Search Console, a demo video, a review of the scopes)
   is only needed before other people use it.
4. **Data access → Add scopes:** `openid`, `email`, `profile`,
   `https://www.googleapis.com/auth/calendar.calendarlist`,
   `https://www.googleapis.com/auth/calendar.events`, `https://www.googleapis.com/auth/tasks`,
   `https://www.googleapis.com/auth/contacts.readonly`,
   `https://www.googleapis.com/auth/contacts.other.readonly` and
   `https://www.googleapis.com/auth/directory.readonly` (the list in `worker/src/oauth.js`). After a scope is added, every device signs in to Google
   again once to grant it.
5. **Clients → Create client → Web application**, name "Planner". Authorised redirect URI:
   `https://planner.wim.to/auth/google/callback` (exactly this). Copy the client ID and secret.

One web client serves all three versions: the web page, Windows and Android all sign in through
the worker.

6. **Android: sign-in in one tap.** **Clients → Create client → Android**, name "Planner Android",
   package `to.wim.planner`, SHA-1 of the release signing key
   (`33:1A:14:AF:B6:52:2C:5A:B0:8D:05:A1:D9:7B:80:4E:F9:23:3F:90`; `apksigner verify --print-certs`
   on a released APK shows it). Done on 2026-12-18. Nothing else changes: the phone asks Google
   Play services for a one-time code for the web client above and the worker swaps it
   (`/auth/google/native`). The Dev build (`to.wim.planner.debug`) is signed with a new debug key on
   every CI run, so it has no fixed SHA-1 and always uses the browser sign-in.

## 2. Notion: the public connection

In Notion's developer portal ([app.notion.com/developers/connections](https://app.notion.com/developers/connections)),
create a new **public** connection "Planner" (separate from Time Tracker's):

1. **Redirect URIs:** `https://planner.wim.to/auth/notion/callback`.
2. **Capabilities:** Read content, Update content, Insert content, and Read user information
   **without** email addresses (for assignees).
3. Website `https://planner.wim.to`, privacy policy `https://planner.wim.to/privacy`, support
   e-mail, icon (512×512 PNG).
4. Copy the **OAuth client ID** and **OAuth client secret**.

## 3. ClickUp: the OAuth app

ClickUp → **Settings → ClickUp API → ClickUp API Settings → OAuth apps → Create**: name
"Planner (wim.to)" (app names are unique across ClickUp, and "Planner" was taken), redirect URL
`planner.wim.to` (ClickUp checks the domain). Only the workspace owner or an admin sees this page. Copy the **Client ID** and **Client secret**. ClickUp
tokens don't expire, so there is no renewal.

## 4. Cloudflare: deploying the worker from GitHub

The domain `wim.to` must be in the same Cloudflare account; the worker adds `planner.wim.to` to it
by itself on deploy.

1. Cloudflare → **Workers & Pages → Create application → Import a repository** → `wim-to/planner`
   (allow the Cloudflare app on GitHub for this repository if asked).
2. **Project name:** `planner` (must match `name` in `worker/wrangler.toml`). **Build command:**
   empty. **Deploy command:** `cd worker && npx wrangler deploy` (the import screen has no field for
   the root directory, so it stays `/`).
3. **Deploy.** From now on every push to `main` deploys again. Builds of other branches only make
   a separate preview version; the live address keeps serving `main`.
4. **Settings → Variables and Secrets → Add**, type **Secret**: `GOOGLE_CLIENT_SECRET`,
   `NOTION_CLIENT_SECRET`, `CLICKUP_CLIENT_SECRET` and `STATE_SECRET` (40+ random characters from a
   password manager; changing it later only cancels sign-ins in progress). Deploy again.

Check: https://planner.wim.to/ shows the Planner page, https://planner.wim.to/privacy the privacy
policy.

## 5. Firebase: timer notifications on the phone

A timer started, changed or stopped on Windows or the website shows, updates or removes its
notification on the phone through Firebase Cloud Messaging. Without this step everything else
works; the phone then only sees such a timer at its next refresh.

1. Firebase project **`planner-wim`** (https://console.firebase.google.com) with two Android apps:
   `to.wim.planner` (released) and `to.wim.planner.debug` (Planner Dev). No SHA fingerprint is
   needed. Both exist already.
2. **Project settings → General → Your apps → google-services.json** (it lists both apps) goes to
   `android/app/google-services.json` in the repository. It holds no secrets (see
   [decisions.md](decisions.md)); replace it only when an app is added.
3. **Project settings → Cloud Messaging:** *Firebase Cloud Messaging API (V1)* must be **Enabled**
   (the legacy API is not used).
4. **Project settings → Service accounts → Generate new private key.** This downloads a JSON file:
   that is a secret. In Cloudflare, worker **planner → Settings → Variables and Secrets → Add**, type
   **Secret**, name `FCM_SERVICE_ACCOUNT`, paste the whole file as the value, deploy again. Then
   delete the downloaded file.

Check: sign in with Google on the phone (Planner Dev or Planner), start a timer on the PC: within a
few seconds the phone shows the running-timer notification. If a key leaks, delete it under
**Service accounts → Manage service account permissions** in Google Cloud and make a new one.

## 6. Notion: change notifications to the phone

So a change in Notion shows on the phone within about a minute (ClickUp, Toggl and Google calendars
need no setup: the phone sets those up itself). Without this step Notion changes show at the next
refresh.

1. https://www.notion.so/profile/integrations → Planner's public connection → **Webhooks** →
   **Create a subscription**.
2. Webhook URL: `https://planner.wim.to/push/notion`. Events: under **Page** choose *created*,
   *properties updated*, *moved*, *deleted* and *undeleted*. **Create subscription**.
3. Press **Verify**. Notion sends a code to the server. Open `https://planner.wim.to/push/notion`
   in a browser (within half an hour): it shows only that code. Paste it into Notion and press
   **Verify subscription**. The server keeps only the first code it gets and stops showing it once
   `NOTION_WEBHOOK_SECRET` is set (step 4); to set it up again, remove that secret and wait half an
   hour for the old code to expire.
4. In Cloudflare, worker **planner → Settings → Variables and Secrets → Add**, type **Secret**, name
   `NOTION_WEBHOOK_SECRET`, the same code as the value, deploy.

Check: change a task's status in Notion with the Planner app closed: within a minute or two the
widget shows it.

## 7. Google Maps: place suggestions under an event's location

Optional: without it the location field is plain text.

1. https://console.cloud.google.com, project `planner-516108` (Planner). **Billing**: link a billing
   account (Google requires one for Maps; one person's use stays within the monthly free usage).
2. **APIs & Services → Library → Places API (New) → Enable**.
3. **APIs & Services → Credentials → Create credentials → API key**. Edit it: name "Planner places",
   **API restrictions → Restrict key → Places API (New)**, save. (No application restriction: only
   the worker uses it, from Cloudflare's addresses.)
4. Recommended, as a cap over all accounts together: **APIs & Services → Places API (New) → Quotas**, lower
   "Autocomplete requests per day" and "Place details requests per day", e.g. to 300.
5. In Cloudflare, worker **planner → Settings → Variables and Secrets → Add**, type **Secret**, name
   `PLACES_API_KEY`, the key as the value, deploy.

Check: open a new appointment, type "Groenplaats" under Locatie: Google Maps places show up.

The same key finds the place for the weather in an opened appointment (`src/weather.js`): a Text Search that asks only for
the place's id, then one Place Details request with Essentials fields. Open-Meteo needs no key (free for private,
non-commercial use, under 10,000 requests a day).

## 8. Google Drive: choosing an event's attachments

Optional: without it "Choose from Google Drive" shows an error and pasting a link still works.

1. https://console.cloud.google.com, project `planner-516108` (Planner). **APIs & Services →
   Library**: enable **Google Picker API** and **Google Drive API**.
2. **Google Auth Platform → Data access → Add scopes:** `https://www.googleapis.com/auth/drive.file`
   (only the files someone picks; Google doesn't count it as sensitive). Nobody has to sign in again:
   it is asked for when someone chooses a file.

Nothing changes in Cloudflare or at the redirect address: the picker is a sign-in page of Google's
(`trigger_onepick`) that comes back to `/auth/google/callback`.

Check: open a new appointment, **Choose from Google Drive** under the attachments, choose a file: it
stands in the form by its name.

## Addresses the worker answers

| Address | What |
|---|---|
| `GET /auth/<google\|notion\|clickup>/start?platform=<web\|windows\|android\|android-debug>&challenge=…[&port=…]` | Starts a sign-in. Windows also sends the local `port` it listens on. |
| `GET /auth/<service>/callback` | The service comes back here; the worker passes `service`, `code` (sealed, for this sign-in only) and `state` on to `/` (web), `http://127.0.0.1:<port>/callback` (Windows) or `planner://auth` / `planner-debug://auth` (Android). |
| `POST /auth/<service>/token` `{code, state, verifier}` | Opens the sealed code (only for the same service and the verifier of that sign-in) and swaps it for tokens. |
| `GET /auth/google/start?…&pick=1` | Google's file picker instead of a sign-in; the callback comes back with `service=drive` and `picked_file_ids`. The website gets it in a small window that passes it on and closes. |
| `POST /auth/google/files` `{code, state, verifier, picked}` | Reads the name, link and kind of the picked files (at most 25) with a Google token that is used once, not kept and not handed out (`src/drive.js`). |
| `GET`/`POST /auth/google/native` `{code}` | Android's one-tap sign-in: `GET` answers the web client id and the scopes, `POST` swaps the one-time code from Google Play services for tokens (no redirect address). |
| `POST /auth/<google\|notion>/refresh` `{refresh_token}` | Renews a token. |
| `/api/notion/<path>`, `/api/clickup/<path>`, `/api/toggl/<path>` | Web version only: forwarded to `api.notion.com/v1/<path>`, `api.clickup.com/api/v2/<path>` and (only `GET`) `api.track.toggl.com/api/v9/<path>` with the caller's `Authorization`. Refused for other websites. |
| `GET`/`PUT /sync/<settings\|planning>` | The user's synced settings and planning (ClickUp task times, tasks linked to meetings), per Google account (`Authorization: Bearer <Google access token>`; `PUT {data, baseUpdatedAt}`, 409 when another device saved first). Kept in one Durable Object per Google account (`AccountWriter`, binding `WRITER`, created by the migration in `wrangler.toml` on deploy), with a copy in Workers KV (binding `SYNC`, created by Wrangler on deploy). `503` when the object can't be reached: ask again. |
| `GET /tokens`, `PUT`/`DELETE /tokens/<notion\|clickup\|toggl>`, `POST /tokens/<notion\|clickup>/refresh` | The Notion and ClickUp sign-ins and the Toggl API token per Google account (`src/tokens.js`, Bearer Google access token). Kept encrypted with AES-GCM (key derived from `STATE_SECRET`) under `tk:<Google account id>:<service>` in the account's Durable Object, with a copy in KV. Hands out access tokens only, renews Notion itself (a refused renewal removes the sign-in only when it is refused again at least 5 minutes later; the time of the first refusal is kept under `tkr:…` for a day at most), and `DELETE` disconnects every device. See [planner-spec.md](planner-spec.md), section 3. |
| `DELETE /sync/all` | "Delete your data from Planner's server" (`src/forget.js`): both documents, every sign-in, the calendar sync token, the Google Tasks times keys, the push addresses and the Notion workspace lists of the account; then the access token is revoked at Google. 503 when a step failed (nothing is revoked, ask again). |
| `PUT`/`DELETE /calsync/token`, `GET /calsync/status`, `POST /calsync/run`, `POST /calsync/clear` | Calendar sync (Agendasynchronisatie, `src/calsync.js`). Turning automatic sync on hands the worker the Google refresh token, which it keeps encrypted (key derived from `STATE_SECRET`) under `cs:u:<Google account id>` in KV; turning it off deletes it. A cron trigger (every 15 minutes, `[triggers]` in `wrangler.toml`) runs the accounts that are due. |
| `PUT`/`DELETE /push/devices` `{token}` | A phone registers or removes its Firebase push token (`src/push.js`, Bearer Google access token). Kept under `dev:<Google account id>` in KV, at most 10 per account (the newest). |
| `POST /push/timer` | Windows or the website tells the account's phones about a started, changed or stopped timer, as a Firebase data message (`src/fcm.js`, secret `FCM_SERVICE_ACCOUNT`). Nothing is kept; without the secret nothing is sent. |
| `GET /push/watch`, `POST /push/calendar` | Google Calendar push channels made by the phones: the signed address token (`STATE_SECRET`) and Google's change notes, passed on to the account's phones as `{type: 'calendar'}`. Nothing is kept. |
| `POST /push/hook?s=<clickup\|toggl>&t=…` | ClickUp and Toggl webhooks made by the phones, with the same signed token; passed on as `{type: 'tasks'}` or `{type: 'time'}`. Toggl's validation ping is answered. Nothing is kept. |
| `GET`/`POST /push/notion` | Notion's webhook (section 6): events signed with `NOTION_WEBHOOK_SECRET` go to the phones of the Google accounts filed under the event's Notion workspace (`nw:<workspace id>` in KV, kept up to date by `/tokens`). `GET` shows Notion's verification code for 30 minutes after it arrives, only while `NOTION_WEBHOOK_SECRET` is not set; a second code is refused (409) while one is waiting or once the secret is set. |
| `POST /places/autocomplete` `{input, session, language?, region?}`, `POST /places/pick` `{id, session, main, text}` | Place suggestions for an event's location (`src/places.js`, Bearer Google access token, secret `PLACES_API_KEY`): Google's Autocomplete (New) answers up to 5 places; a pick asks Place Details (New) for the address only (an Essentials field) with the same session token, which ends the session, and answers "Name, address". Nothing is kept; without the secret the answer is 503 and the apps show no suggestions. |
| `POST /places/weather` `{location?, home?, start, end \| date, language?, region?}` | The weather of an opened item (`src/weather.js`, same sign-in and secret): `{weather: {kind, temp, rain, day, place, lat, lon}}`, or `{weather: null}` when there is nothing sure to show. Google finds the place, Open-Meteo (`api.open-meteo.com`) gets only its rounded coordinates. Nothing is kept. |
| anything else | The web version (`web/public/`). |

## If a secret leaks

Regenerate it at the service (Google: the client's **Reset secret**; Notion: regenerate the
client secret; ClickUp: the app's secret; Firebase: a new service account key, section 5; Notion
webhook: delete the subscription and make a new one, section 6), then replace it in Cloudflare. People who are signed in
stay signed in.
