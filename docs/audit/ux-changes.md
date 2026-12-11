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
