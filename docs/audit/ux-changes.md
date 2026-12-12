# UX changes (2026-12-11 run)

Before on the left, after on the right. Captured with the demo data (see `progress.md`).

## UX-1 Nieuw keeps its tabs (PC and website)

The tabs Afspraak, Tijdslot, Taak and Timer at the top of Nieuw had shrunk to a 2 px line, because
the long appointment form under them took all the room. Only Afspraak could be made from "+".
Nothing in a panel now shrinks below its own height; the form scrolls under the tabs.

![Nieuw before and after](img/ux1-new-tabs-pc.png)

## UX-2 Welcome buttons on a phone (website)

On a phone the "Aanmelden met Google" button ran out of the welcome card. On a narrow screen the
main action now spans the card, with "Instellen overslaan" under it.

![Welcome before and after](img/ux2-welcome-phone.png)

## UX-3 The running timer stays readable on a phone (website)

The top bar squeezed the timer until the first digit was cut off. The timer now keeps its width.

![Top bar before and after](img/ux3-timer-phone.png)

## UX-4 Names on a day line keep their space (PC and website)

Two holidays on one day read "Vrije dag,Kerstmis"; the space after the comma was dropped by the
layout. It now reads "Vrije dag, Kerstmis".

## UX-5 Board columns use the room they have (PC and website)

Taken and Tijd show their groups as 300 px columns. With one or two groups, Tijd cut every title
("Offerte uitwer…") next to an empty screen. A column now grows to 440 px while there is room;
a phone still shows one column at a time.

![Tijd before and after](img/ux5-time-board-pc.png)

## UX-6 The website installs like the Windows app (website)

The Windows app has four shortcuts in its jump list and tray (Taken, Timer starten, Nieuwe
afspraak, Nieuwe taak), and the phone has them as launcher shortcuts. The website had none and
could not be installed. It now has a web app manifest: installed from Chrome or Edge, it opens in
its own window and shows the same four shortcuts. A shortcut, tray item or jump-list item asks
"Wijzigingen weggooien?" before it replaces a form with unsaved changes, as every other way of
leaving a form already did.

## B1 Starting a timer keeps unsaved work (PC and website)

Starting a timer from a task or event opened the timer panel over whatever was open, even a form
with unsaved changes. The timer now starts and the unsaved form stays; the timer chip in the top
bar shows it is running.

## B2 Moving a time slot leaves completed tasks alone (PC and website)

Moving a time slot planned all its tasks again, completed ones too, so they came back in the
calendar. Only open tasks follow the slot now, as on the phone.

## UX-7 and UX-8 Widgets, launcher shortcuts and the watch are pictured on every run

The emulator run now pins every home-screen widget, takes pictures in light and dark, and checks
the four launcher shortcuts. A separate Wear OS emulator job opens every watch screen (tiles
excluded) with made-up data and takes a picture of each.

## UX-9 Launcher shortcuts and notifications speak the app's language (phone)

The widget gallery showed the launcher shortcuts as "Tasks", "Stop timer", "New event" and
"New task" next to a Dutch app: the shortcuts and notifications took the phone's language, while
the app's screens and widgets use the language chosen in Weergave. Shortcuts, reminders, the timer
notification and the quick-action answers now use the app's language too, and change with it.

![Widgets on the home screen, light and dark](img/ux7-widgets-phone.jpg)
