# Testrapport Planner – Android (emulator 1080x2400, donker, lettergrootte 1.3, Engels)

**Persona:** James (an-manager-dark), projectmanager, donkere modus, grotere tekst.

## Samenvatting
1. Apparaat: Android-telefoon (emulator), demo-modus, donker thema, lettergrootte 130%, taal Engels.
2. Wisselen tussen dag, week en maand werkt.
3. Afspraak morgen (zo 20 dec) 14:00 met gast aangemaakt ("Event created" met Undo), gevonden via zoeken en een uur later gezet (15:00–16:00, "Event saved" met Undo). Geen blokkade.
4. Er zijn vooral layoutproblemen door de grotere tekst: afgesneden tekst in dag, week en maand, en een maandrij die achter de timerbalk valt.
5. Geen crashes, geen ruwe vertaalsleutels, geen Nederlandse app-teksten in de Engelse UI gezien.

## Problemen (ernstigste eerst)

### 1. Eventtekst verticaal afgesneden bij grote tekst (dagweergave) – minor
- Schermen: 02, 17
- Stappen: lettergrootte 1.3, Calendar > Day (Sat 19 Dec).
- Actueel: "Kort" (15:00–15:10), "Sporten 18:30" en de all-day-balken "Verjaardag Lies" en "Kerstvakantie" zijn boven of onder afgesneden (letters half zichtbaar).
- Verwacht: blok groeit mee met de tekst, of de tekst past in het blok.

### 2. Laatste maandrij onder timerbalk en +-knop – minor
- Schermen: 03, 12
- Stappen: Month openen met lopende timer.
- Actueel: de rij 28 dec–3 jan wordt grotendeels bedekt door de timerbalk en de +-knop. In 12 (na aanmaken van het event) zijn de rijen 21–27 en 28–3 samengedrukt en de datumcijfers erg klein.
- Verwacht: de rij kan vrij gescrold worden en de rijen houden hun hoogte. Ik heb binnen mijn budget niet kunnen controleren of scrollen kan.

### 3. Weekweergave: dagkoppen en labels te krap – minor
- Scherm: 01
- Actueel: "Mon 14 Tue 15 …" staan tegen elkaar aan; "Klantg…", "Tea…", "Sp…", "Verja…", "SEO-…" zijn afgekapt. Bij 1.3x lastig leesbaar.
- Verwacht: meer ruimte of minder tekst per dag.

### 4. Element zonder label (toegankelijkheid) – minor
- Scherm: 01
- De schermlijst meldt een View zonder label in de weekweergave bij zo 20 (all-day-rij, rond x=1012, y=676).

### 5. Maandweergave: namen sterk afgekapt, geen jaar in de kop – cosmetic
- Schermen: 03, 12
- "Overleg…", "Werkbl…", "Klantg…" zijn bij grote tekst niet te onderscheiden. De kop toont alleen "December", zonder jaar.

### 6. Weergaveknoppen alleen iconen – cosmetic
- Schermen: 01–03
- Alleen de actieve knop toont tekst (Week, Month, Day). De rest zijn iconen, en "Month" en "3 days" lijken sterk op elkaar. Ze hebben wel een toegankelijkheidslabel.

### 7. Zoeken – opmerking
- Schermen: 13, 18
- Zoeken op "Project" toont taken uit "Administratie met een heel lange projectnaam" (de zoekterm zit in "projectnaam"). Projectnamen worden afgekapt ("Administratie met…"). Dit lijkt geen bug, maar de reden van de match is niet zichtbaar.

## Wat goed werkt
- Nieuwe afspraak: titel, datum- en tijdkiezer, gast als chip, vraag "Email the guests?" bij Create én bij Save, melding met Undo.
- Zoeken vindt "Project review – Sun 20 Dec, 14:00–15:00". Openen en de starttijd wijzigen verplaatst het blok met behoud van de lengte (15:00–16:00).
- Donkere modus: contrast van tekst en knoppen is goed.
- Undo bij verplaatsen en aanmaken is wel getoond, maar niet getest (geen reden voor twijfel gevonden).

## Mening van James
"Ik kan mijn vergadering aanmaken, terugvinden en verplaatsen. De bevestigingen met Undo zijn prettig. Maar met mijn grotere tekst wordt veel in de agenda afgekapt en de timerbalk staat in de weg. Ik zou het blijven gebruiken, maar de agenda leest nu niet comfortabel."

**Score: 7/10**
