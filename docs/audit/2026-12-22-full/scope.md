# Scope, baseline and threat model

Full audit with the full-audit skill, 2026-12-22, on `main` at `4f88d7c`. The inventory of screens, routes
and stored documents is `docs/audit/inventory.md`, checked again against the code.

## In and out of scope

- **In:** the source (`windows/`, `worker/`, `android/` with the watch app, `testers/`, `.github/`), the PC and
  web app run locally with demo data, the phone and watch screens drawn locally (Robolectric), the worker's
  code with stand-ins for Google, Notion, ClickUp and Toggl.
- **Out:** `planner.wim.to`, the live Cloudflare, Google and Firebase projects, real accounts and keys, load
  testing, and anything destructive outside the session.

## Baseline and final

| Gate | Before | After |
| --- | --- | --- |
| `windows`: lint, unit tests, build | 1324 pass | 1332 pass |
| `worker`: tests | 268 pass | 276 pass |
| `android` (phone and watch): unit tests, lint | pass | pass |
| `android/scripts` tests | 41 pass | 41 pass |

## What is worth attacking, and from where

| Boundary | Who | Result |
| --- | --- | --- |
| Synced settings, planning and sign-ins per Google account (worker) | another signed-in user | Verified sound with two test users |
| Sign-in redirects and one-time codes | malicious page or app | Verified sound (state, PKCE, single use) |
| Connector for Claude (`/mcp`) | text in events, tasks and notes | Tools are limited to the account; long texts could block the worker for seconds (fixed) |
| Links and intents into the phone and watch app | another app on the device | Phone sound; the watch took a reminder's button from any app (fixed) |
| Calendar files, shared text, Google/Notion answers | whoever wrote them | Very long lengths stopped an import (fixed) |
| Electron bridge | a page inside the window | Verified sound (sandbox, sender check, CSP, fuses) |
| GitHub workflows | a compromised action | Actions of others now pinned; tests run with a read-only token (fixed) |
