# Focused round: sync, accounts, lost data (2026-12-23)

Three new reviewers read the version with the repairs of the full audit. **Critical: none. High: none.**

| Severity | What | Status |
| --- | --- | --- |
| Medium | Saving a Toggl entry wrote every field from a copy of minutes old | FIXED |
| Medium | PC: the opdracht chosen on a running timer was lost when its panel closed | FIXED |
| Medium | A task's new meeting link, set on another device, could be removed with the old meeting | FIXED |
| Medium | Signing out offline left the phone's push address on the server, and it was never tried again | FIXED |
| Medium | Phone: an open form is lost when Android stops the app in the background | Proposal (issue 441): every form has to store what is typed |
| Low | An ended account hidden behind another with the same name; a deleted timer back for a moment (PC); reminders on the watch after signing out; retry after an import that partly failed (phone); no message when a Google task's time couldn't be kept offline | FIXED |
| Low | A calendar file over 200 events is cut without a message; "+" on the PC loses a form when switching kind; closing a new task or timer on the phone doesn't ask for every field; undo of a reminder change loses an e-mail reminder; a routine tick hidden by a late Notion answer; a workspace id is trusted as sent | Issue 441 |

Verified sound: two users stay apart, sign-in, renewal and sign-out on every device, encryption of what is
stored, the merge rules on both platforms (compared rule by rule), the offline queue, series edits, slots,
undo, and that no page limit or cleanup deletes something in a service.
