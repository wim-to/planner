# Redesign: the softer look (2026-12-15)

Wim liked the mockup's colours ("softer than it currently is") and asked to implement them, with
every colour corresponding to a Google Calendar colour, as now. The mockup's softness doesn't come
from other colours: its project colours *are* Google's (Flamingo `#E67C73`, Sage `#33B679`,
Lavender `#7986CB`, Banana `#F6BF26`, Peacock `#039BE5`). It comes from **how** they are used.

## Rules (every platform)

1. **Every colour is a Google Calendar colour.** Projects take one of Google's 11 event colours,
   calendars one of Google's 24 calendar colours; the event in Google gets the same colour id.
   There is no colour without a Google match (see "Andere kleur" below).
2. **Big areas get a tint, small things get the colour.** A surface that belongs to a project or
   calendar (a calendar block, the Nu card, a project's row in Te plannen, a block's panel header)
   is the colour mixed into the surface: **14–20 %** in light mode, **30–38 %** in dark mode. The
   full colour is kept for small marks: dots, the bar at a card's start, borders, progress bars,
   icons.
3. **Text on a tint is always the normal text colour** (onSurface), never white or the colour
   itself, so it reads on every one of the 11 colours (4.5:1 checked for each, in both modes).
4. **Icons in a round tint**: a routine's or kind's icon sits in a circle of its colour at 30 %,
   with the icon itself in a darker shade of the colour (Banana gets a deep amber, not yellow on
   yellow).
5. **Calm surfaces**: backgrounds and cards use slightly cool, tinted neutrals (Material's
   surface roles from the seed `#2D7FF9`: `#FAF9FD`, containers `#F4F3FA` → `#E2E2E9`) instead of
   pure white and grey; groups of rows sit on one container with small gaps, not on lines.
6. **Pastel labels** for states, the same on every platform: done `#DCFCE7` / `#166534`, late and
   missed errorContainer / error, today and tomorrow `#FFEDD5` / `#B45309`, planned
   secondaryContainer / onSecondaryContainer, open: outlined only.
7. **Progress bars**: a 6 dp track in surfaceContainerHighest; tracked time solid in the project
   colour, planned time striped in it, the rest empty.
8. **Busy and free**: a busy block has a solid border, a free one a dashed border (as now on the
   phone; the PC follows).
9. **The primary colour** is Material's tonal blue from the seed (light `#005AC1`-ish, the phone
   already uses `#2B5BB5`), with its light containers for selected things (the chosen view,
   the active navigation item). The PC and website move from the bright `#2D7FF9` to the same
   tonal blue; Fluent's shapes and type stay (`docs/design.md`).

## What changes per platform

| Platform | Change |
| --- | --- |
| Phone | Mostly the new pieces (Nu card, Te plannen project rows, Overzicht cards, project page) follow rules 2, 4, 6 and 7; the colour scheme already matches |
| PC and website | Surfaces (rule 5) and primary (rule 9) move to the phone's tonal palette, in light and dark; blocks already use a 20 % tint and follow rule 8 for free blocks; the new places follow rules 2, 4, 6, 7 |
| Widgets, watch | Already tinted; routine icons and project rows follow rule 4 |

## "Andere kleur"

Today a project or calendar can also take any colour ("Andere kleur"); Planner then writes the
*nearest* Google colour to the event, so the app and Google Calendar show different colours.
Rule 1 says every colour is a Google colour, so the redesign **removes "Andere kleur"** for
projects (11 event colours) and calendars (24 calendar colours). The one-time move snaps an
existing custom colour to its nearest Google colour. Decided by the owner on 2026-12-15.

## Order of work

Step 7 of `mobile-proposal.md`, section 9, after the desktop layout: the palette and the removal
of "Andere kleur" on every platform, with the snap added to the one-time move of step 3.
