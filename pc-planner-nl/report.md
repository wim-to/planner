# Testrapport Planner (desktop, 1920x1080, licht thema) – persona Wouter

## Samenvatting
- Apparaat: Planner PC-app, venster 1920x1080, Nederlands, licht thema, demo-modus.
- Doel (taak "Mail beantwoorden" inplannen, eindtijd wijzigen, timer starten/stoppen, Tijd controleren) is gehaald.
- Slepen, eindtijd wijzigen, timerwissel en tijdregistratie werken; Ongedaan maken-meldingen verschijnen.
- Gevonden: een paar kleine UX- en lay-outproblemen (zie onder), geen crash, geen blocker.
- Score 7,5/10 (afgerond 7).

## Verloop
1. 01: Week 7–13 dec, taakpaneel rechts. Duidelijk. "Mail beantwoorden" stond al ingepland (vr 11 dec 11:00–12:00).
2. 02: Sleep naar ma 7 dec 17:00 (per ongeluk een verleden dag): taak wordt rood "ma 7 dec 17:00–18:00" op de hele-dagrij van vandaag. Dit is bedoeld gedrag.
3. 03: Opnieuw gesleept naar za 12 dec ~11:30. Melding "Ingepland" + "Ongedaan maken". Taak staat 11:30–12:30.
4. 04–06: Taak geopend (zijpaneel "Taak"), Einde 12:30 → 12:00, Opslaan. Blok wordt korter, melding "Ingepland".
5. 07–11: "Starten" → paneel "Timer" → "Starten" → dialoog "Timer wisselen?" → "Wisselen" → paneel "Timer stoppen" voor de oude timer (Fase verplicht) → "Stoppen". Nieuwe timer loopt.
6. 12–13: Nieuwe timer gestopt (Fase gekozen). Tijd toont "Mail beant… 15 min vr 11 dec 01:30–01:45" (afgerond op 15 min, projectinstelling) en "Offerte uit… 45 min 00:45–01:30".

## Problemen (meest ernstig eerst)

### 1. Tijdlijst (Tijd) gebruikt maar een smalle kolom van ~300 px op een 1920-scherm – minor
- Scherm: 13, 14
- Stappen: tab "Tijd" openen op 1920x1080.
- Actueel: alle kaarten staan in een kolom links van ~300 px; titels worden afgekapt ("Offerte uitw…", "Mail beant…", "Teamoverle…", "Klantgespre…"); rest van het scherm leeg.
- Verwacht: breedte benutten, zodat titels volledig leesbaar zijn (of tooltip).

### 2. Timer wisselen vraagt onverwacht om een verplicht veld van de oude timer – minor
- Scherm: 08, 09
- Stappen: timer lopend; bij een andere taak "Starten" → "Wisselen".
- Actueel: na "Wisselen" opent "Timer stoppen" met "Notion heeft nog een paar gegevens nodig." (Fase *); de nieuwe timer start pas daarna. Het paneel van de nieuwe timer (Fase *, Begin, enz.) is dan al weg, zonder uitleg dat de nieuwe timer volgt.
- Verwacht: duidelijker dat dit de oude timer betreft ("Offerte uitwerken" staat wel in de titel) en dat de nieuwe daarna start. De dialoog zegt dit wel: "Die timer stopt eerst."
- Tijdens het stoppen blijft de oude timer 00:43:07 doorlopen in de balk; geen echte fout.

### 3. Melding na timer wisselen/stoppen vermeldt niet de start – cosmetisch
- Scherm: 11
- Actueel: alleen "Timer gestopt" verschijnt, terwijl ook de nieuwe timer is gestart ("Mail beantwoord… 00:00:01" in de balk). Verwacht: bv. "Timer gestart" of beide.

### 4. Timernaam afgekapt in de bovenbalk – cosmetisch
- Scherm: 11: "Mail beantwoord…" is afgekapt terwijl er ruimte genoeg is op 1920 px.

### 5. Toegankelijkheid – cosmetisch
- Scherm: 14: Notion-pictogrammen (16x16) in de Tijdlijst zijn klein; "Tijd"-kop 33x23. Geen NO LABEL, ERRORS of CRASH gemeld.
- Bij open zijpaneel zegt de lijst dat het taakpaneel "COVERED" is (bedoeld: paneel vervangen).

### 6. Snap op halve uren bij slepen – cosmetisch
- Scherm: 03: neergezet op ~11:15 gaf 11:30–12:30. Acceptabel, maar niet zichtbaar vooraf (geen voorbeeld). Niet verder onderzocht.

## Apparaat-specifiek (lay-out 1920x1080)
- Kalender en taakpaneel: goed gebruik van breedte, geen afgekapte of overlappende hoofdtekst. Overlappende afspraken zondag ("Ove…") zijn kort afgekapt maar leesbaar via hover/klik (niet getest).
- Bij open zijpaneel wordt het taakpaneel verborgen; kalender wordt smaller, "Ma 7" blijft goed leesbaar.
- Tijd-tab: zie probleem 1.
- Taal: geen Engelse of ruwe sleutelteksten gezien in de app-teksten.

## Mening van Wouter
"Voor mijn maandagplanning is slepen vanuit de takenlijst heel prettig, en de Ongedaan-maken-melding is ruim. Het wisselen van timer is een omweg door dat verplichte veld, en de Tijd-pagina laat op mijn grote scherm veel ruimte ongebruikt. Toch zou ik het gebruiken." Score: 7/10.
