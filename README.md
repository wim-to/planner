# AI testers: main (bbfbb06)

**Score: 7.0/10** (average of 8 of 8 testers)

| Tester | Platform | Language | Score | Issues | Screenshots | |
| --- | --- | --- | --- | --- | --- | --- |
| [an-freelancer](an-freelancer/report.md) | android | nl | 7 | 5 | 18 | report |
| [an-manager-dark](an-manager-dark/report.md) | android | en | 7 | 6 | 18 | report |
| [an-small-de](an-small-de/report.md) | android | de | 5 | 8 | 24 | report |
| [an-tablet-fr](an-tablet-fr/report.md) | android | fr | 7 | 5 | 12 | report |
| [pc-dark-en](pc-dark-en/report.md) | desktop | en | 8 | 4 | 14 | report |
| [pc-narrow-it](pc-narrow-it/report.md) | desktop | it | 7 | 5 | 10 | report |
| [pc-planner-nl](pc-planner-nl/report.md) | desktop | nl | 8 | 4 | 16 | report |
| [pc-settings-es](pc-settings-es/report.md) | desktop | es | 7 | 7 | 24 | report |

## Issues, most severe first

- **major** (an-small-de, Aufgaben): Kreis einer ClickUp-Aufgabe (Homepage ontwerp) öffnet den Editor statt 'Aufgabe erledigen?' [07](an-small-de/07.png), [09](an-small-de/09.png), [19](an-small-de/19.png), [21](an-small-de/21.png)
- **minor** (an-freelancer, Taakeditor > Planning): Taak inplannen: veel stappen, geen standaardduur en geen zicht op vrije uren in de planningsdialoog [05](an-freelancer/05.png), [06](an-freelancer/06.png), [08](an-freelancer/08.png), [09](an-freelancer/09.png), [10](an-freelancer/10.png)
- **minor** (an-freelancer, Kalender): Timer stoppen toont alleen 'Timer gestopt' zonder Undo [16](an-freelancer/16.png)
- **minor** (an-freelancer, Week view): Weekweergave bevat een view zonder label (NO LABEL) [01](an-freelancer/01.png)
- **minor** (an-manager-dark, Day view): Eventtekst verticaal afgesneden bij lettergrootte 1.3 in dagweergave (Kort, Sporten, all-day balken) [02](an-manager-dark/02.png), [17](an-manager-dark/17.png)
- **minor** (an-manager-dark, Month view): Laatste maandrij bedekt door timerbalk en +-knop; rijen krimpen na toevoegen event [03](an-manager-dark/03.png), [12](an-manager-dark/12.png)
- **minor** (an-manager-dark, Week view): Weekweergave: dagkoppen en eventlabels te krap/afgekapt bij grote tekst [01](an-manager-dark/01.png)
- **minor** (an-manager-dark, Week view): View zonder label (NO LABEL) in all-day-rij van weekweergave [01](an-manager-dark/01.png)
- **minor** (an-small-de, Aufgaben): Kreis der überfälligen Aufgabe direkt unter der klebenden Überschrift reagiert nicht; Tipp landet vermutlich auf der Karte darunter [22](an-small-de/22.png), [23](an-small-de/23.png)
- **minor** (an-small-de, Aufgaben): Rückgängig nicht verifiziert: Meldung nach Erledigen verschwindet schnell, bei großer Schrift knapp [05](an-small-de/05.png), [06](an-small-de/06.png), [07](an-small-de/07.png)
- **minor** (an-small-de, Aufgaben): Klebende Überschrift 'Überfällig' schneidet Karte ab und überdeckt Bedienelemente [04](an-small-de/04.png), [06](an-small-de/06.png), [20](an-small-de/20.png)
- **minor** (an-small-de, Aufgaben): Übersichtskarte füllt bei 1,5x Schrift fast den ganzen Bildschirm, Text vom Timerbalken abgeschnitten [02](an-small-de/02.png), [03](an-small-de/03.png)
- **minor** (an-small-de, Kalender Woche): Wochenansicht bei 1,5x Schrift stark abgeschnitten, Elemente ohne Label, Timerbalken verdeckt Zeitleiste [01](an-small-de/01.png)
- **minor** (an-tablet-fr, Tâches): Start op taak met al lopende timer geeft alleen toast 'Ce minuteur est déjà en cours'; taakrij toont niet dat de timer loopt [02](an-tablet-fr/02.png), [03](an-tablet-fr/03.png)
- **minor** (an-tablet-fr, Week view landscape): Element zonder label (NO LABEL) in de weekweergave bij zondag 20 (SEO-check) [12](an-tablet-fr/12.png)
- **minor** (an-tablet-fr, Week view landscape): Zwevende + knop dekt actieknoppen van een rij in het takenpaneel (liggend); scrollen niet getest [12](an-tablet-fr/12.png)
- **minor** (pc-dark-en, New event form): Date field in event form inserts typed digits into the existing text instead of replacing it (19/1225122026/2026) [06](pc-dark-en/06.png), [07](pc-dark-en/07.png)
- **minor** (pc-narrow-it, Calendario 3 giorni): Overlappende afspraken (Overlap A/B/C) ~17px breed en onleesbaar in 3-dagenweergave in smal venster [01](pc-narrow-it/01.png)
- **minor** (pc-narrow-it, Calendario): Kalender krijgt weinig hoogte in smal venster; kleine afspraakblokken, huidige tijd niet zichtbaar [01](pc-narrow-it/01.png), [02](pc-narrow-it/02.png), [03](pc-narrow-it/03.png)
- **minor** (pc-narrow-it, Attività): Attività: kolom 'Domani' half buiten beeld, geen aanwijzing voor horizontaal scrollen [10](pc-narrow-it/10.png)
- **minor** (pc-narrow-it, Calendario): Uitgeschakelde knop zonder label naast weergavekeuze; tijdregistratiebalken maar 6px breed [01](pc-narrow-it/01.png)
- **minor** (pc-planner-nl, Week view): Gesleepte taak krijgt 2 uur (11:15-13:15) en overlapt Werkblok zonder waarschuwing [02](pc-planner-nl/02.png), [03](pc-planner-nl/03.png)
- **minor** (pc-planner-nl, Timer stoppen): Toast 'Timer gestopt' heeft geen Undo [13](pc-planner-nl/13.png)
- **minor** (pc-planner-nl, Week view): Tijdregistraties in de kalender zijn 6 px brede balkjes, moeilijk te zien en te raken [16](pc-planner-nl/16.png)
- **minor** (pc-settings-es, Nuevo panel): Tabs in paneel 'Nuevo' overlappen en 'Temporizador' is afgekapt [19](pc-settings-es/19.png)
- **minor** (pc-settings-es, Ajustes > Proyectos): Nieuw project wordt direct aangemaakt als 'Proyecto nuevo' zonder bevestiging of Guardar/Cancelar [09](pc-settings-es/09.png), [10](pc-settings-es/10.png), [12](pc-settings-es/12.png)
- **minor** (pc-settings-es, Tareas filter): Filter Fecha 'Planificación' in Tareas geeft geen zichtbare verandering/uitleg [22](pc-settings-es/22.png), [23](pc-settings-es/23.png)
- **cosmetic** (an-freelancer, Datumkiezer): Datumkiezer: weekdagletters M D W D V Z Z dubbelzinnig [05](an-freelancer/05.png)
- **cosmetic** (an-freelancer, Dag view): Kalender opent op huidig uur; ochtend van vandaag verborgen tot scrollen [02](an-freelancer/02.png)
- **cosmetic** (an-manager-dark, Month view): Maandweergave: eventnamen sterk afgekapt, kop zonder jaar [03](an-manager-dark/03.png), [12](an-manager-dark/12.png)
- **cosmetic** (an-manager-dark, Calendar toolbar): Weergaveknoppen alleen iconen, Month en 3 days lijken op elkaar [01](an-manager-dark/01.png), [02](an-manager-dark/02.png), [03](an-manager-dark/03.png)
- **cosmetic** (an-small-de, Aufgaben): Karte 'Facturen nakijken' ohne Timer-Start-Pfeil, anders als andere Karten [04](an-small-de/04.png)
- **cosmetic** (an-small-de, Aufgaben): Lange Aufgaben- und Projektnamen abgeschnitten, nicht vollständig lesbar [02](an-small-de/02.png), [04](an-small-de/04.png), [06](an-small-de/06.png)
- **cosmetic** (an-tablet-fr, Time entry editor): Tijd wijzigen alleen via klokwijzerplaat met kleine doelen; geen toetsenbordinvoer [06](an-tablet-fr/06.png), [07](an-tablet-fr/07.png), [08](an-tablet-fr/08.png)
- **cosmetic** (an-tablet-fr, Tasks / Week view): Tablet: smalle inhoudskolom in staand en afgekapte titels in weekweergave terwijl er ruimte is [02](an-tablet-fr/02.png), [04](an-tablet-fr/04.png), [12](an-tablet-fr/12.png)
- **cosmetic** (pc-dark-en, Search): Search results not chronological (upcoming ascending, then past descending) with no heading; identical titles only distinguishable by date [02](pc-dark-en/02.png)
- **cosmetic** (pc-dark-en, Event panel): Date format dd/mm/yyyy in event panel differs from 'Mon 21 Dec' style elsewhere in the English UI [03](pc-dark-en/03.png), [05](pc-dark-en/05.png)
- **cosmetic** (pc-dark-en, Week view): Narrow overlapping events in week view get truncated titles ('Ov', 'Workshl') [01](pc-dark-en/01.png), [03](pc-dark-en/03.png)
- **cosmetic** (pc-narrow-it, Onderbalk): Actief tablabel 'Calendario' afgekapt tot 'Calend...' [01](pc-narrow-it/01.png), [02](pc-narrow-it/02.png), [03](pc-narrow-it/03.png)
- **cosmetic** (pc-planner-nl, Takenlijst): Taak ingepland in het verleden staat alleen als rood hele-dag-item, niet in de takenlijst rechts [01](pc-planner-nl/01.png), [16](pc-planner-nl/16.png)
- **cosmetic** (pc-settings-es, Ajustes > Apariencia): Geen feedback bij wijzigen week-begin/uren; week springt zonder uitleg [04](pc-settings-es/04.png), [07](pc-settings-es/07.png)
- **cosmetic** (pc-settings-es, Ajustes > Notificaciones): Notificaciones toont '4 de 4 calendarios' terwijl Calendarios '5 de 5 visibles' toont [15](pc-settings-es/15.png), [03](pc-settings-es/03.png)
- **cosmetic** (pc-settings-es, Ajustes > Copia de seguridad): Copia de seguridad zonder uitleg bij Exportar/Importar [18](pc-settings-es/18.png)
- **cosmetic** (pc-settings-es, Calendario): Kleine klikdoelen in kalender (84x16, 28x16, 6px tijdbalkjes) [01](pc-settings-es/01.png)
