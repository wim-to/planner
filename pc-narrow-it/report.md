# Planner desktop – rapport (persona Marco, IT, smal venster 480x820, licht thema)

## Samenvatting
1. Apparaat: Planner PC-app, venster 480x820 CSS-px, Italiaans, licht thema, demo-modus.
2. Doel gehaald: agenda en taken van vandaag bekeken, taak afgevinkt ("Completare l’attività?" → Completa, bericht met Annulla), lopende timer geopend en notitie opgeslagen (blijft staan na sluiten en heropenen).
3. Annulla werkt binnen één aanroep ("Annullato"). Timer stoppen zonder Fase vraagt netjes om het verplichte veld.
4. Hoofdproblemen zitten in de lay-out van het smalle venster: krappe kalender, onleesbare overlappende afspraken, afgekapt tablabel.
5. Italiaanse vertaling overal in orde; geen ruwe sleutels gezien. Ik heb ca. 10 acties gedaan (niet het hele budget); Routine, Tempo, Instellingen en zoeken zijn niet getest.

## Problemen (ernstigste eerst)

### 1. Overlappende afspraken onleesbaar in 3-dagenweergave (minor)
- Scherm: 01. Stappen: venster 480px breed, 3 giorni, kijk naar Lun 21 rond 11:00–13:00.
- Actueel: "Overlap A/B/C" zijn elk ~17px breed (lijst: "small 17x16"); titels niet leesbaar.
- Verwacht: leesbare weergave in smal venster (bijv. standaard 1 dag, of afkappen met teller "+3").
- Opmerking: de elementenlijst meldt veel afspraken als "COVERED"; ik heb dit niet per stuk op het scherm gecontroleerd.

### 2. Kalender krijgt weinig hoogte in smal venster (minor)
- Scherm: 01–03. Kalender en takenpaneel delen het scherm; slechts ±3 uur raster (07:00–10:00) zichtbaar, huidige tijd (≈15:46) niet zichtbaar zonder scrollen. Afspraakblokken zijn 18–20px hoog.
- Verwacht: weergave opent rond het huidige uur, of takenpaneel standaard ingeklapt in een smal venster.

### 3. Actief tablabel "Calendario" afgekapt tot "Calend..." (cosmetisch)
- Scherm: 01–03 (onderbalk). Bij de actieve tab wordt het label afgekapt, terwijl "Attività" in scherm 10 wel past.
- Verwacht: volledig label.

### 4. Attività: kolom "Domani" half buiten beeld (minor)
- Scherm: 10. De kolommen staan naast elkaar; "Domani" is afgesneden aan de rechterrand en er is geen zichtbare aanwijzing dat je horizontaal kunt scrollen. (Horizontaal scrollen zelf niet geprobeerd.)
- Verwacht: in een smal venster kolommen onder elkaar, of een duidelijke aanwijzing.

### 5. Toegankelijkheid (minor)
- Scherm: 01. Uitgeschakelde knop zonder label (`button ""` @ 449,120) naast de weergavekeuze. Tijdregistratiebalken zijn maar 6px breed ("Voce di tempo: …", small 6x40), moeilijk aan te klikken.

### 6. Toast blijft na vorige actie zichtbaar (cosmetisch)
- Scherm: 05. "Annullato" stond nog in beeld toen de timer-dialoog open ging. Waarschijnlijk gewoon de looptijd van de toast; niet verder onderzocht.

## Wat goed werkt
- "Completare l’attività?" → "Attività completata" + "Annulla"; Annulla geeft "Annullato" en de taak blijft staan (04).
- Notitie in de lopende timer: Salva → "Voce di tempo salvata" met Annulla; notitie blijft na sluiten en heropenen (07, 08).
- Ferma zonder Fase: dialoog "Ferma timer – Notion ha bisogno di qualche dato in più." met alleen het verplichte veld (09).

## Mening van Marco
"Taak afvinken en een notitie bij de timer zetten gaat snel en is duidelijk, en alles is in goed Italiaans. Maar naast mijn mail is de kalender te klein en bij overlappende afspraken lees ik niets. Ik zou het blijven gebruiken, vooral voor Attività en de timer." Score: 7/10.
