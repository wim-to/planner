# AI testers: main (a2f674a)

**Score: 7.1/10** (average of 8 of 8 testers)

| Tester | Platform | Language | Score | Issues | Screenshots | |
| --- | --- | --- | --- | --- | --- | --- |
| [an-freelancer](an-freelancer/report.md) | android | nl | 7 | 6 | 16 | report |
| [an-manager-dark](an-manager-dark/report.md) | android | en | 7 | 7 | 21 | report |
| [an-small-de](an-small-de/report.md) | android | de | 7 | 6 | 18 | report |
| [an-tablet-fr](an-tablet-fr/report.md) | android | fr | 7 | 7 | 15 | report |
| [pc-dark-en](pc-dark-en/report.md) | desktop | en | 8 | 4 | 15 | report |
| [pc-narrow-it](pc-narrow-it/report.md) | desktop | it | 7 | 3 | 8 | report |
| [pc-planner-nl](pc-planner-nl/report.md) | desktop | nl | 7 | 5 | 14 | report |
| [pc-settings-es](pc-settings-es/report.md) | desktop | es | 7 | 6 | 23 | report |

## Issues, most severe first

- **major** (an-small-de, Calendar week view): Wochenkopf im Kalender bei Schriftgröße 1,5 abgeschnitten/überlappend (Tageszahlen, '2 St…', Ganztagstermine) [01](an-small-de/01.png)
- **minor** (an-freelancer, Kalender kopbalk): Knop 'Agenda' opent kalenderkeuze in plaats van een agendaweergave (verwarrend label) [02](an-freelancer/02.png), [03](an-freelancer/03.png)
- **minor** (an-freelancer, Takenlijst): Ingeplande taak blijft onder 'Te laat' staan na inplannen [10](an-freelancer/10.png)
- **minor** (an-freelancer, Timer stoppen): Geen Ongedaan maken na 'Timer gestopt' [15](an-freelancer/15.png)
- **minor** (an-freelancer, Week view): Overlappende kleine blokken om 09:00 in weekweergave nauwelijks leesbaar [15](an-freelancer/15.png)
- **minor** (an-manager-dark, Event guest notification dialog): Notify / Don't notify button order differs between create and edit dialogs [13](an-manager-dark/13.png), [19](an-manager-dark/19.png)
- **minor** (an-manager-dark, Week view): Week header logged time truncated at 1.3x font ('2 h 3', '1 h 4') [01](an-manager-dark/01.png)
- **minor** (an-manager-dark, Day view): Calendar area very small with running timer bar and task sheet at large text; new/moved event off screen [01](an-manager-dark/01.png), [21](an-manager-dark/21.png)
- **minor** (an-manager-dark, Calendar header): Header title shortens to 'Dec' and offline badge appears after creating an event [14](an-manager-dark/14.png), [20](an-manager-dark/20.png), [21](an-manager-dark/21.png)
- **minor** (an-small-de, Tasks list): Aufgabenliste: Timer-Pille und Kopf lassen nur ~die Hälfte des Bildschirms; Karten unten verdeckt/abgeschnitten [02](an-small-de/02.png), [03](an-small-de/03.png), [06](an-small-de/06.png), [07](an-small-de/07.png)
- **minor** (an-small-de, Settings): Keine Sprachauswahl in Einstellungen/Darstellung, obwohl Zeile 'Hell · Deutsch' lautet [14](an-small-de/14.png), [15](an-small-de/15.png)
- **minor** (an-small-de, Tasks list): Rückgängig-Snackbar sehr kurz und überdeckt Liste; späterer Tipp öffnet versehentlich andere Aufgabe [09](an-small-de/09.png), [10](an-small-de/10.png), [12](an-small-de/12.png)
- **minor** (an-small-de, Filter sheet / Task detail): Controls ohne Beschriftung (NO LABEL) im Filterblatt und im Aufgabendetail [04](an-small-de/04.png), [10](an-small-de/10.png)
- **minor** (an-tablet-fr, Week view): Landscape week view shows only ~8 hours; timer bar covers the bottom of the grid [15](an-tablet-fr/15.png)
- **minor** (an-tablet-fr, Week view / tasks panel): '+' (Nouveau) button overlaps task card and hides its start-timer button [15](an-tablet-fr/15.png)
- **minor** (an-tablet-fr, Week view): Very small touch targets / cut-off labels in week grid (Stand-up 12px high, 'Verjaardag Li…') [15](an-tablet-fr/15.png)
- **minor** (pc-dark-en, Calendar shortcuts): Sneltoets W/N gebruikt eerder geopende datum (15 dec) in plaats van vandaag [04](pc-dark-en/04.png), [15](pc-dark-en/15.png)
- **minor** (pc-narrow-it, Calendario): Agenda krijgt slechts ~4 uur hoogte in smal venster; taken afgekapt, taakpaneel neemt de helft [01](pc-narrow-it/01.png), [03](pc-narrow-it/03.png), [08](pc-narrow-it/08.png)
- **minor** (pc-narrow-it, Timer in corso): Toast (Attività completata / Voce di tempo salvata) bedekt knop Salva in timerdialoog [04](pc-narrow-it/04.png), [06](pc-narrow-it/06.png)
- **minor** (pc-narrow-it, Calendario 3 giorni): 3-dagenweergave in 480px: overlappende events als 17px-blokjes met 'O...' onleesbaar, kleine klikdoelen [01](pc-narrow-it/01.png)
- **minor** (pc-planner-nl, Tijd): Tijd-tab gebruikt smalle kolom (~300px) op 1920 scherm; titels afgekapt, rest leeg [13](pc-planner-nl/13.png), [14](pc-planner-nl/14.png)
- **minor** (pc-planner-nl, Timer wisselen): Timer wisselen: oude timer vraagt eerst verplicht veld (Fase) in apart paneel, nieuwe timer start pas daarna [08](pc-planner-nl/08.png), [09](pc-planner-nl/09.png), [10](pc-planner-nl/10.png)
- **minor** (pc-settings-es, Ajustes): Geen bevestigingsmelding na wijzigen instelling of toevoegen project [06](pc-settings-es/06.png), [12](pc-settings-es/12.png), [14](pc-settings-es/14.png)
- **minor** (pc-settings-es, Proyectos): Nieuw project: kleur niet te kiezen bij aanmaken en niet duidelijk dat alles automatisch wordt opgeslagen [05](pc-settings-es/05.png), [06](pc-settings-es/06.png)
- **cosmetic** (an-freelancer, Kalender kopbalk): Offline-indicator schuift kopbalk op en kort 'December' in tot 'Dec' [10](an-freelancer/10.png), [15](an-freelancer/15.png)
- **cosmetic** (an-freelancer, Tijd): Gekozen Fase niet zichtbaar bij tijdsregistratie op Tijd-pagina [16](an-freelancer/16.png)
- **cosmetic** (an-manager-dark, Month view): Month view event titles cut without ellipsis ('Overle', 'Werkb', 'Tweed') [04](an-manager-dark/04.png)
- **cosmetic** (an-manager-dark, Month view): Month rows resize and labels shrink after creating an event [14](an-manager-dark/14.png)
- **cosmetic** (an-manager-dark, Event form): 'Add location' field has 6px-high text element in event form [06](an-manager-dark/06.png)
- **cosmetic** (an-small-de, Tasks list): Segment 'Nicht eingeplant' wird zu 'Nicht eingep…' gekürzt [02](an-small-de/02.png)
- **cosmetic** (an-tablet-fr, Week view): Two controls next to the view switcher have NO LABEL [15](an-tablet-fr/15.png)
- **cosmetic** (an-tablet-fr, Time entry edit): Changing start time silently shifts end time [11](an-tablet-fr/11.png), [12](an-tablet-fr/12.png), [13](an-tablet-fr/13.png)
- **cosmetic** (an-tablet-fr, Time tab): Offline indicator shown in demo mode after stopping timer [04](an-tablet-fr/04.png), [07](an-tablet-fr/07.png), [13](an-tablet-fr/13.png)
- **cosmetic** (an-tablet-fr, Time tab): 'Annuler' ambiguous in required-fields sheet after switching timer [04](an-tablet-fr/04.png)
- **cosmetic** (pc-dark-en, Search): Zoekresultaten: toekomst oplopend, daarna verleden aflopend, zonder scheiding [03](pc-dark-en/03.png)
- **cosmetic** (pc-dark-en, New event): All day aanvinken zet Show as stil op Free [07](pc-dark-en/07.png), [08](pc-dark-en/08.png)
- **cosmetic** (pc-dark-en, Calendar): Toasts (Event created / Undone) blijven langer staan dan verwacht en overlappen de kalender [10](pc-dark-en/10.png), [14](pc-dark-en/14.png)
- **cosmetic** (pc-planner-nl, Timer): Na wisselen alleen melding 'Timer gestopt', geen melding dat nieuwe timer gestart is [11](pc-planner-nl/11.png)
- **cosmetic** (pc-planner-nl, Bovenbalk): Timernaam in bovenbalk afgekapt ('Mail beantwoord…') ondanks ruimte [11](pc-planner-nl/11.png)
- **cosmetic** (pc-planner-nl, Tijd): Kleine elementen (Notion-icoon 16x16) in Tijdlijst [14](pc-planner-nl/14.png)
- **cosmetic** (pc-settings-es, Tiempo): Titels in tab Tiempo afgekapt terwijl ruimte vrij is [20](pc-settings-es/20.png)
- **cosmetic** (pc-settings-es, Tiempo): Prullenbak en startknop dicht bij elkaar in tijdregels [20](pc-settings-es/20.png)
- **cosmetic** (pc-settings-es, Ajustes): Rij 'Windows' in Ajustes heeft geen onderschrift, in tegenstelling tot andere rijen [02](pc-settings-es/02.png), [16](pc-settings-es/16.png)
- **cosmetic** (pc-settings-es, Calendario week): Met zijpaneel open worden overlappende events onleesbaar smal en dagen afgekapt [02](pc-settings-es/02.png), [12](pc-settings-es/12.png)
