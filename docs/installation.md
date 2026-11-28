# Installation

## Prerequisites

| For | Requirement |
|---|---|
| Planner (Windows and web) | A Google account. Notion and/or ClickUp for tasks. |
| Windows app | Windows 10 or 11. Development: Node.js 24 LTS (as in CI) and npm. |
| Website | A current browser. Hosting: the worker at planner.wim.to ([sign-in-setup.md](sign-in-setup.md)). |
| Android app (Time Tracker for Notion) | Phone with Android 8.0+ (API 26). Development: Android Studio with JDK 17 or newer (CI uses Temurin 21) and SDK Platform 37. |

No environment variables or database are needed for development; sign-in goes through the server at planner.wim.to.

## Option A: install a release

1. **Web:** open https://planner.wim.to. Otherwise open the [latest release](https://github.com/wimvdon/planner/releases/latest).
2. **Windows:** download the `.exe` and run it. It's a one-click per-user NSIS installer. SmartScreen warns because the installer isn't code-signed; choose **More info › Run anyway**. After that the app updates itself: when a new release is downloaded it shows **Versie x is klaar** with **Herstarten**, and otherwise installs it the next time Planner quits.
3. **Android:** download the `.apk` on the phone and open it from the **Files** app. Allow installing from that source when asked.
4. Continue with [usage.md](usage.md).

An APK built locally is signed with a debug key. Android refuses to install a release over it until the old copy is uninstalled.

## Option B: run from source

### 1. Clone the repo

```bash
git clone https://github.com/wimvdon/planner.git
cd planner
```

### 2. Windows app and website

Use Node.js 24 (`windows/.nvmrc`; with nvm: `nvm use` inside `windows/`).

```bash
cd windows
npm ci
npm run dev
```

`npm run dev` starts Vite on `http://localhost:5173` (strict port) and launches Electron against it with hot reload.

Other scripts:

| Command | Does |
|---|---|
| `npm test` | Unit tests (`node --test`, in `src/` and `electron/`) |
| `npm run lint` | ESLint |
| `npm run check` | Lint + unit tests + build, what CI checks first |
| `npm run build` | Production renderer build into `windows/dist/` |
| `npm run build:web` | The website into `web/dist/` (served by the worker) |
| `npm run dist` | Build + NSIS installer into `release/` at the repo root |
| `npm run dist:dev` | Build + installer for *Planner Dev*, which installs next to the real app with its own settings |
| `npm run dist:dir` | Build + unpacked app (no installer), faster for smoke tests |

Data is stored in `%APPDATA%\Planner` (the Dev app: `%APPDATA%\Planner Dev`): the sign-ins encrypted with `safeStorage`, window state in electron-store, and the UI's local copy in the window's local storage ([architecture.md](architecture.md#data-storage)). Uninstalling keeps it (`deleteAppDataOnUninstall: false`).

## Verify it works

1. Start the app (or open the website) and sign in with Google in the setup. Expect your calendars in the week view.
2. Connect Notion or ClickUp and add a project. Expect its open tasks in **Taken**.
3. Drag a task into the calendar. Expect its planning date to change in Notion (or the plan to stay after a reload, for ClickUp).

## Release builds (CI)

`.github/workflows/ci.yml` checks every pull request and every push to `main` (an outdated run of the same pull request is cancelled):
- **Windows checks** (Linux): lint, unit tests, renderer build, website build, and an audit of the packages that ship in the app.
- **Windows build** (Windows): builds the Dev installer, installs it silently, starts it, checks its window, uninstalls it, and attaches the installer to the run (**Checks → CI → Artifacts**).
- **Android**: release-script tests, unit tests, lint (errors fail), debug and release builds, and `TimeTracker-<version>-debug.apk` attached to the run. It installs as *Time Tracker Dev* next to the real app. Test and lint reports are attached too.

`.github/workflows/release.yml` builds both apps on tag pushes (`v*`) and on **Run workflow**.

- **Version:** taken from the tag, or bumped from the latest tag (`patch`, `minor`, `major`). `none` builds without publishing. The Android version code is `major × 10000 + minor × 100 + patch`.
- **Refuses to publish** from outside `main`, when the tag or release already exists, when the version isn't higher than the previous release, or with no commits since it.
- **Windows job:** `npm ci`, sets the package version, lint, `npm test`, builds the installer (`dist`, or `dist:dev` for a build-only run), then installs, starts and uninstalls it with `windows/scripts/smoke-test-installer.ps1`.
- **Android job:** decodes the keystore secret (`android/scripts/decode_keystore.py`), checks the keystore password, alias and key password (`VerifySigningKey.java`) before building, writes `android/keystore.properties`, runs the unit tests and lint, and builds with `-PappVersionName` and `-PappVersionCode`. It builds a debug APK when the secrets are missing and nothing is published.
- **Publish job:** the only job with write access. Creates the tag and the GitHub Release with `gh release create`, attaching `Planner-Setup-x.y.z.exe` with `latest.yml` and its `.blockmap` (what installed apps read to update themselves), `TimeTracker-x.y.z.apk` and `TimeTracker-x.y.z-mapping.txt` (R8's map, to read crash stack traces from the release build).
- **Version maths** (next version, version code, "is newer") is in `android/scripts/release_version.py`, unit tested, for both apps.

Repository secrets for signing:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 of the `.jks`. Linux/macOS: `base64 -w0 timetracker.jks`. PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("timetracker.jks")) \| Set-Clipboard` |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Key alias |
| `ANDROID_KEY_PASSWORD` | Key password |

Create the keystore once and keep a backup. A lost key means users must uninstall before the next update:

```bash
keytool -genkeypair -v -keystore timetracker.jks -keyalg RSA -keysize 2048 -validity 10000 -alias timetracker
```

Release: **Actions › Release › Run workflow** on `main` and pick `patch`, `minor` or `major`, or push a tag:

```bash
git tag v1.2.0 && git push origin v1.2.0
```

Or use **Actions › Release › Run workflow** with **Release** = `patch`, `minor` or `major`.
