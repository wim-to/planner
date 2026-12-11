# Testrapport Planner – Android tablet (1600x2560, 320 dpi, FR, licht), Camille

**Samenvatting**
- Apparaat: Android-tablet (emulator) 1600x2560, eerst portret, daarna landscape; taal Frans.
- Doel gehaald: timer "Offerte uitwerken" gestart (dialoog "Changer de minuteur ?" vroeg eerst om het lopende timer te stoppen), starttijd van een oude tijdsregistratie ("Mails") aangepast en opgeslagen, weekweergave in landscape bekeken.
- Geen crashes. Franse teksten van de app zijn volledig vertaald; geen ruwe sleutels gezien.
- Belangrijkste problemen: in landscape is het weekraster erg laag (alleen ca. 01:00–09:00 zichtbaar) en de "+"-knop overlapt een taakkaart.
- Er zijn geen blockers; gebruik is goed mogelijk met kleine ergernissen.

## Problemen (ernstigste eerst)

1. **Landscape weekweergave: te weinig zichtbaar raster** (screens 15) – minor/major
   - Stappen: tablet in landscape (`rotate landscape`), tab Calendrier, weergave Semaine.
   - Actueel: het raster toont maar ca. 8 uur (01:00–09:00); de onderkant (Stand-up) wordt afgesneden door de timerbalk "Offerte uitwerken 0:01:08". Alle vergaderingen van overdag (09:30, 13:00) zijn niet zichtbaar zonder scrollen. Het tablet-scherm is ruim, maar de timerbalk en de ruimte bovenaan nemen veel plaats in.
   - Verwacht: bij openen scrollt het raster naar het huidige/werkuur gedeelte, of meer hoogte voor het raster. (Let op: de tijd was 01:36, dus beginnen rond 01:00 is hier te verklaren; de beperkte hoogte blijft.)
   - Severity: minor.

2. **"+" (Nouveau) overlapt taakkaart in het takenpaneel** (screen 15) – minor
   - Actueel: de zwevende "+"-knop ligt over de kaart "Offerte uitwerken" (rechts) en verbergt de afspeelknop "Démarrer le minuteur pour Offerte uitwerken" (element 48x16 groot, nauwelijks klikbaar).
   - Verwacht: knop overlapt geen acties; kaart/knop volledig bereikbaar.

3. **Zeer kleine raakdoelen in het weekraster** (screen 15) – minor
   - Time-entry-blokken (bv. "Offerte uitwerken, 01:34–01:36", 96 px breed) en Stand-up (170x12) zijn erg smal/laag; de kop "Verjaardag Li…" is afgekapt.

4. **Twee onbenoemde knoppen (NO LABEL)** (screen 15) – cosmetic/accessibility
   - Elementen links en rechts van de weergave-keuze (Jour/3 jours/Semaine/Mois/Planning) hebben geen label (@426,112 en @2532,112).

5. **Tijdkiezer: eindtijd verschuift mee zonder melding** (screens 11–13) – cosmetic
   - Starttijd 09:00 → 08:00 verschoof de eindtijd 11:30 → 10:30 (duur behouden). Logisch, maar niet aangegeven; wie de eindtijd vast wilde houden moet die opnieuw zetten.

6. **Offline-indicator in demo-modus** (screens 04, 07, 13) – cosmetic
   - Na het stoppen van de timer verschijnt "Hors ligne … 3 modifications seront envoyées…" terwijl in demo alles lokaal is. Mogelijk verwacht in demo; ter info.

7. **Dialoog "Champs nécessaires" na "Changer"** (screen 04) – cosmetic
   - Na bevestigen van "Changer de minuteur ?" volgt direct een tweede sheet met verplicht veld "Fase *" en drie knoppen ("Abandonner le minuteur", "Annuler", "Arrêter"). Duidelijk, maar "Annuler" is dubbelzinnig (annuleert het wisselen of het stoppen?).

## Positief
- Bevestiging na opslaan: "Saisie de temps enregistrée" met "Annuler" (screen 13).
- Wisselen van timer vraagt eerst bevestiging (screen 03).
- Franse datumnotatie, "1 h 46", "2 h 30" correct.

## Apparaatspecifiek
- Portret op 1600x2560: lijst "Temps" is smal gecentreerd (veel lege ruimte links/rechts), acceptabel. De taakbalk onderaan in portret verbergt de onderrand van het raster (Werkblok-blokken afgesneden door de timerbalk, screen 01) – minor.

## Mening van Camille
"Het werkt en alles is netjes in het Frans. Op mijn tablet in landscape zie ik in de week te weinig van mijn dag en de plusknop zit in de weg, maar ik zou het gewoon blijven gebruiken." Score: 7/10.
