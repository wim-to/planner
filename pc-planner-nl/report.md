# Planner testrapport – desktop (PC-app, venster 1920x1080, licht thema, Nederlands)

Persona: Wouter (pc-planner-nl). Doel: "Mail beantwoorden" in een vrij uur slepen, eindtijd wijzigen, timer starten/stoppen, in Tijd controleren.

**Samenvatting**
1. Het hele doel is gelukt: slepen, eindtijd wijzigen, timer starten, stoppen en de nieuwe registratie staat in Tijd (screenshots 02–14).
2. Feedback is overal aanwezig (toasts "ingepland op …", "Timer gewisseld", "Timer gestopt"; bevestiging bij Timer wisselen en Registratie verwijderen).
3. Geen crashes, geen Engelse of ruwe vertaalsleutels gezien in de app-teksten.
4. Er zijn alleen kleine problemen: een slepen-resultaat van 2 uur dat over een bestaand blok valt, "Timer gestopt" zonder Undo, onhandige 6 px brede tijdregistratiebalken in de kalender.
5. Geen blockers of majors gevonden.

## Issues (meest ernstig eerst)

### 1. Gesleepte taak krijgt 2 uur en overlapt een ander blok – minor (02)
Stappen: in Week-weergave "Mail beantwoorden" (in het blok "Klant Delta" op za 19) naar ma 14 dec ~11:15 slepen.
Actueel: toast "Mail beantwoorden ingepland op ma 14 dec 11:15–13:15". De taak loopt 2 uur en overlapt "Werkblok" 13:00–15:00; beide blokken worden daardoor smal naast elkaar getekend (02, 03). Het is niet aangekondigd dat de duur (2 u) uit het blok van de taak komt.
Verwacht: duidelijke standaardduur (of de duur uit de taak tonen) en/of waarschuwing bij overlap. Na het wijzigen van het eind naar 12:15 (05) was alles weer netjes.

### 2. "Timer gestopt" heeft geen Undo – minor (13)
Stappen: timer stoppen met Fase ingevuld. Toast "Timer gestopt" alleen met sluitkruisje. Registratie is wel te verwijderen via Tijd (met bevestiging), dus niet kritiek. Mogelijk bewust; dan alleen opmerking.

### 3. Tijdregistraties in de kalender zijn 6 px brede balkjes – minor (16, lijst "small 6x…")
De "Tijdregistratie: …"-balken staan rechts in de dagkolom, 6 px breed: moeilijk te zien en te raken met de muis op een groot scherm. De nieuwe registratie van 16:30–16:45 is nauwelijks zichtbaar (16).

### 4. Taak verdwijnt uit de takenlijst rechts zodra hij ingepland is in het verleden – cosmetisch/onduidelijk (16 vs 01)
"Mail beantwoorden" staat als rood item "ma 14 dec Mail beantwoord…" in de hele-dag-rij op vandaag (volgens de regels bedoeld), maar staat niet in de lijst "Te laat"/"Vandaag" rechts, terwijl "Offerte uitwerken" (ook ingepland) wel in "Volgende week" staat. Onduidelijk waar de taak nu te vinden is behalve in de kalender.

### 5. Toegankelijkheid – cosmetisch
Veel kalenderitems zijn "small" (bv. 175x18 voor korte afspraken, 6 px balken). Geen NO LABEL, COVERED (anders dan achter het open paneel/dialoog), LAYOUT- of ERRORS-meldingen gezien in de bruikbare staat.

## Apparaat-/venster-specifiek
- 1920x1080: indeling goed, geen afgekapte of overlappende tekst behalve verwachte ellipsen ("Administratie met e…", "Lunch met Sarah en de …").
- Het paneel rechts ("Taak", "Nieuw", "Timer stoppen") vervangt de takenlijst; bij sluiten komt die terug. Prima.
- Tijd-pagina: veel lege ruimte onder de 3 kolommen op een groot scherm, maar niet storend (14).

## Wat goed werkte
- Slepen naar kalender met toast en "Ongedaan maken" (02).
- Eindtijd wijzigen: Opslaan wordt actief na wijziging, daarna toast en weer uitgeschakeld (04, 05).
- Timer starten met bestaande timer: "Timer wisselen?" met Annuleren/Wisselen (07), daarna vraag om verplichte "Fase" (08), fout "Vul dit veld in." bij leeg veld (12).
- Tijd toont "Mail beantwoorden 15 min 16:30–16:45" (14); weektotaal 8 u 15; verwijderen vraagt eerst "Registratie verwijderen?" (15).

## Mening van Wouter
"Voor mijn maandagplanning is dit snel: slepen, eindtijd aanpassen, timer starten en alles komt in Tijd terecht. Fase vragen bij het stoppen is even wennen, maar de melding is duidelijk. De registratiebalkjes in de kalender zijn te dun en bij het slepen had ik graag een waarschuwing gehad voor de overlap met het Werkblok. Ik zou het blijven gebruiken."
**Score: 8/10**
