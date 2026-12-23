# Full audit 2 (2026-12-22/23)

The second full audit of the day, on `62db8c6`, by seven reviewers who had not seen the earlier rounds.
All five areas: bugs, looks, architecture, accounts and data, speed.

**Nothing critical and nothing high.** 15 medium findings, all repaired in the pull request that adds this
file. Small findings that remain are in issue 441.

| # | Area | Finding | Severity | Status |
|---|---|---|---|---|
| 1 | Bugs | Editing a task planned over several days lost its last day (PC and phone) | Medium | Fixed |
| 2 | Bugs | The Time widget's project filter also hid the running timer | Medium | Fixed |
| 3 | Security | The code of a sign-in reached the device readable, where another app could catch it | Medium | Fixed: sealed for that sign-in |
| 4 | Bugs | An assistant wasn't told that a calendar or project couldn't be read | Medium | Fixed |
| 5 | Security | An assistant's arguments weren't checked against the tool's schema; 30 February became 2 March | Medium | Fixed |
| 6 | Data | The website's privacy page was behind `PRIVACY.md` | Medium | Fixed: the page is now made from it, with a test |
| 7 | Bugs | The PC showed 0 hours and "nothing found" when a source failed or was still loading | Medium | Fixed |
| 8 | Bugs | A day that wasn't loaded yet looked like an empty day on the PC | Medium | Fixed |
| 9 | Bugs | All-day events took tasks on the PC and not on the phone | Medium | Fixed |
| 10 | Bugs | A slow load could bring back a time entry that was just changed (PC) | Medium | Fixed |
| 11 | Speed | A board with many cards was slow to scroll on the PC | Medium | Fixed |
| 12 | Looks | The month was unreadable on a phone on its side | Medium | Fixed |
| 13 | Looks | Text on a light colour of someone's choice was hard to read (phone) | Medium | Fixed |
| 14 | Looks | Buttons on a small watch were cut off | Medium | Fixed |
| 15 | Bugs | Moving an event's start to another day left its end behind (phone) | Medium | Fixed |

## Checked and sound

- Two accounts can't read or change each other's data: settings, planning, sign-ins, push addresses.
- Sign-in state, redirects, the consent page for assistants, tokens sealed for one person.
- The Windows app's isolation, its messages to the system and its content policy; the Android app's exported parts,
  backup rules and encrypted storage.
- No secrets in the code or its history. No known problems in what ships from npm. Workflows: pinned and read-only.

## Not checked here

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC.
- Known problems in the Android libraries: the lookup is blocked from this environment.
- Settings that exist only at Cloudflare and Google: `STATE_SECRET` (long and random), `NOTION_WEBHOOK_SECRET`,
  the limits on `PLACES_API_KEY`, the OAuth redirect addresses and HSTS.
