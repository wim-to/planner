# Testrapport Planner – Android (emulator 1080x2400), persona Sofie (an-freelancer, nl-BE, licht thema)

**Samenvatting**
1. Apparaat: Android-telefoon (emulator, 1080x2400), demo-modus, Nederlands, lettergrootte 1.0.
2. Doel gehaald: dagplanning bekeken, taak "Presentatie voorbereiden…" ingepland op zo 20 dec 09:00–10:00, timer gestopt, registratie gecontroleerd op Tijd.
3. Geen crashes, geen Engelse of ruwe vertaalsleutels gezien; teksten zijn Nederlands.
4. Geen blockers of majors. Wel enkele kleine UX- en toegankelijkheidspunten (hieronder).
5. Meldingen na acties zijn er ("… ingepland op zo 20 dec 09:00–10:00" met "Ongedaan maken", "Timer gestopt").

Niet getest (budget): Undo daadwerkelijk uitvoeren, donkere modus, landscape, controle van het veld "Fase" in de opgeslagen registratie.

## Issues (meest ernstig eerst)

1. **Inplannen van een taak kost veel stappen en toont geen vrije uren** (screenshots 04–10) – minor
   - Stappen: Taken > taak openen > "Niet ingepland" > datum kiezen > "Tijd toevoegen" > klok > OK > "Geen einde" > klok > OK > Opslaan.
   - Actueel: na datum + begintijd is de taak ingepland zonder einde ("zo 20 dec, 09:00"); een uur moet je apart via "Geen einde" instellen. De dialoog toont geen bestaande afspraken, dus een "vrij uur" zoeken kan alleen door eerst de kalender te bekijken (ik controleerde achteraf, scr. 13: Tandarts 08:30–09:00 ligt direct ervoor, geen overlap).
   - Verwacht: standaardduur (bv. 1 u) en/of zicht op de agenda van die dag bij het kiezen.
2. **Stoppen van de timer toont alleen "Timer gestopt", geen Undo** (scr. 16) – minor. Het verplichte veld "Fase *" werd wel netjes gevraagd (scr. 14–15).
3. **Weekweergave: element zonder label** (scr. 01, view rond 1012,676 "NO LABEL") – minor (toegankelijkheid).
4. **Datumkiezer: weekdagletters "M D W D V Z Z"** (scr. 05) zijn dubbelzinnig (D en Z komen twee keer voor) – cosmetic, standaard Material-gedrag.
5. **Kalender opent rond het huidige uur (15:00)**: ochtendregistraties van vandaag (o.a. 08:00–09:00) zijn niet zichtbaar zonder scrollen (scr. 02) – cosmetic; klok was 16:32, dus verklaarbaar.

## Apparaatspecifieke layout
- Geen afgekapte of overlappende tekst op de smalle telefoon behalve ellipsen ("Administratie met een heel lange proj…" in de samenvatting, scr. 03; "Team…" in weekweergave).
- Timerbalk en +-knop dekken onderaan het raster af (bedoeld; scrollbaar vrij).
- Lange taaknaam wordt netjes over 3 regels in de editor getoond (scr. 04).

## Mening van Sofie
"Ik zie snel wat er vandaag staat en de melding met Ongedaan maken is fijn. Taak inplannen is wel een lange rij schermpjes, en ik zie niet meteen welk uur vrij is. Timer stoppen en de tijd terugvinden ging goed. Ik zou het blijven gebruiken." Score: **7/10**
