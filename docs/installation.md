# Installation

## Prerequisites

| For | Requirement |
|---|---|
| Planner (Windows and web) | A Google account. Notion and/or ClickUp for tasks. |
| Windows app | Windows 10 or 11. Development: Node.js 24 LTS (as in CI) and npm. |
| Website | A current browser. Hosting: the worker at planner.wim.to ([sign-in-setup.md](sign-in-setup.md)). |
| Watch app (optional) | A Wear OS 3+ watch (Android 11+) paired with the phone that has Planner. |
| Android app | Phone with Android 8.0+ (API 26). Development: Android Studio with JDK 17 or newer (CI uses Temurin 21) and SDK Platform 37. |

No environment variables or database are needed for development; sign-in goes through the server at planner.wim.to.

## Option A: install a release

1. **Web:** open https://planner.wim.to. Otherwise open the [latest release](https://github.com/wim-to/planner/releases/latest).
2. **Windows:** download the `.exe` and run it. It's a one-click per-user NSIS installer. SmartScreen warns because the installer isn't code-signed; choose **More info › Run anyway**. After that the app updates itself: when a new release is downloaded it shows **Versie x is klaar** with **Herstarten**, and otherwise installs it the next time Planner quits.
3. **Android:** download the `.apk` on the phone and open it from the **Files** app. Allow installing from that source when asked.
4. **Wear OS watch (optional):** see *Watch app* below.
5. Continue with [usage.md](usage.md).

### Watch app (Wear OS)

The watch app is `Planner-Watch-x.y.z.apk` in the same release. It needs Planner on the phone
(the same release or newer) and works only with the phone it is paired with. It isn't on the Play
Store, so it is installed once from a computer; later versions are installed the same way.

1. On the watch: **Settings › System › About › Versions**, tap **Build number** seven times. Then
   **Settings › Developer options**: turn on **ADB debugging** and **Wireless debugging**.
2. In **Wireless debugging**, tap **Pair new device**. It shows an address with a port and a code.
3. On a computer on the same Wi-Fi, with Android's [platform tools](https://developer.android.com/tools/releases/platform-tools):
   ```
   adb pair <address:port from Pair new device> <code>
   adb connect <address:port shown under Wireless debugging>
   adb install Planner-Watch-x.y.z.apk
   ```
4. Turn **Wireless debugging** off again. Open Planner on the watch; it shows what the phone has.
   Add the tiles (swipe left on the watch face, **+**) and the complications (long-press the watch
   face, **Edit**).

A phone installer app that sends APKs to a watch over the same wireless debugging (for example
Wear Installer 2) works too. For a pull request's CI run: install the phone's and the watch's debug
APKs from **the same run**; they are signed with that run's own debug key and only talk to each
other then.

An APK built locally is signed with a debug key. Android refuses to install a release over it until the old copy is uninstalled.

## Option B: run from source

### 1. Clone the repo

```bash
git clone https://github.com/wim-to/planner.git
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

`.github/workflows/ci.yml` checks every pull request and every push to `main` (an outdated run of the same pull request, or of `main` when a newer commit arrives, is cancelled):
- **Windows checks** (Linux): lint, unit tests, renderer build, website build, and an audit of the packages that ship in the app.
- **Windows build** (Windows): builds the Dev installer, installs it silently, starts it, checks its window, uninstalls it, and attaches the installer to the run (**Checks → CI → Artifacts**).
- **Android**: release-script tests, unit tests, lint (errors fail), debug and release builds, and `Planner-<version>-debug.apk` attached to the run. It installs as *Planner Dev* next to the real app. Test and lint reports are attached too.

`.github/workflows/release.yml` builds both apps on **Run workflow**. Pushing a tag does nothing.

- **Version:** bumped from the latest tag (`patch`, `minor`, `major`). `none` builds without publishing. The Android version code is `major × 10000 + minor × 100 + patch`.
- **Refuses to publish** from outside `main`, when the tag or release already exists, when the version isn't higher than the previous release, or with no commits since it, or when CI on that commit of `main` hasn't passed (checked once: still running means run it again later).
- **Windows job:** `npm ci`, sets the package version, builds the installer (`dist`, or `dist:dev` for a build-only run), then installs, starts and uninstalls it with `windows/scripts/smoke-test-installer.ps1`.
- **Android job:** decodes the keystore secret (`android/scripts/decode_keystore.py`), checks the keystore password, alias and key password (`VerifySigningKey.java`) before building, writes `android/keystore.properties`, and builds with `-PappVersionName` and `-PappVersionCode`. It builds a debug APK when the secrets are missing and nothing is published.
- **Publish job:** the only job with write access. Creates the tag and the GitHub Release with `gh release create`, attaching `Planner-Setup-x.y.z.exe` with `latest.yml` and its `.blockmap` (what installed apps read to update themselves), `Planner-x.y.z.apk` and `Planner-x.y.z-mapping.txt` (R8's map, to read crash stack traces from the release build).
- **Version maths** (next version, version code, "is newer") is in `android/scripts/release_version.py`, unit tested, for both apps.

Signing, so only `main` can be signed with the real key:

1. **Settings › Environments**: an environment `release`, with **Deployment branches and tags** set to selected branches and `main` as the only one. GitHub then refuses the Android job on any other branch, also with `none`.
2. In that environment, add the secret `ANDROID_KEYSTORE_BASE64`. Don't also add it as a repository secret: every branch can read those.
3. **Settings › Secrets and variables › Actions**: add the other three as repository secrets. They are useless without the key file.
4. **Settings › Rulesets**: `main` changes only through a pull request and can't be force-pushed or deleted; tags `v*` can't be moved or deleted.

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

Release: **Actions › Release › Run workflow** on `main` and pick `patch`, `minor` or `major`.
