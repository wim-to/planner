# Testrapport Planner – Android-tablet (liggend), persona Camille (fr-FR)

**Samenvatting**
- Apparaat: Android-tablet-emulator 1600x2560, 320 dpi, Frans, licht thema. Test begon in staand, daarna liggend.
- Doel 1 (timer voor "Offerte uitwerken"): de timer liep al. Op de play-knop in Tâches verscheen de toast "Ce minuteur est déjà en cours" (03). Er werd geen timer gestart of vervangen en er kwam geen vraag om te stoppen.
- Doel 2 (starttijd van een eerdere registratie wijzigen): gelukt. 08:00–09:00 werd 07:00–08:00, met de melding "Saisie de temps enregistrée" en "Annuler" (05–10).
- Doel 3 (weekweergave liggend): werkt, met navigatierail links en takenpaneel rechts. Er zijn enkele kleine layoutproblemen (zie onder).
- Geen crashes. Franse teksten van de app zelf zijn consistent. Ik zag geen Engelse of Nederlandse resten en geen ruwe sleutels.

## Issues (meest ernstig eerst)

1. **Toast bij "Start" van een al lopende taak is verwarrend (minor)** – schermen 02, 03
   - Stappen: open Tâches, tik op de play-knop bij "Offerte uitwerken" terwijl daar al een timer voor loopt.
   - Actueel: alleen de toast "Ce minuteur est déjà en cours". De taak staat onder "Semaine prochaine" en toont geen teken dat hij loopt.
   - Verwacht: een markering "en cours" op de taakrij, of een andere knop (stop) in plaats van play.
   - Bij een eerste lezing is niet duidelijk waarom er niets gebeurt.

2. **Staande oriëntatie op een tablet: veel lege ruimte (cosmetic)** – 02, 04
   - De inhoud staat in een smalle kolom (~1280 px) met brede marges.
   - In staand werden de taken- en tijdlijst onderaan afgedekt door de timerbalk. Scrollen lost dat op, dus geen bug.

3. **Wijziging van de starttijd werkt via een klokdialoog (cosmetic)** – 06–08
   - Kiezen via de klokwijzerplaat is op een tablet traag: de uren staan als kleine cirkelelementen (20x31 px).
   - Een invoerveld voor het typen van het uur ontbreekt in het scherm. Het toetsenbordicoon in de dialoog is er niet.
   - Verwacht: een invoerwijze met toetsenbord, naast de wijzerplaat.

4. **Toegankelijkheid: element zonder label (minor)** – 12
   - In de week­weergave (liggend) staat op zondag 20 boven het raster een element zonder naam ("NO LABEL", 184x74 px) bij het blokje van "SEO-check".
   - Een schermlezer kan het niet benoemen.

## Layout, specifiek voor dit apparaat (liggend)

- **+ knop over taakrij (minor)** – 12: de zwevende + knop dekt de actieknoppen ("Planifier") van "Planten water geven" in het rechterpaneel af. Ik heb niet geprobeerd te scrollen, dus of de rij vrij te scrollen is, heb ik niet getest.
- **Afgekapte titels in de week (cosmetic)** – 12: "Sp… 18:30", "Verjaardag Li…", "Klantges…". Dat is normaal bij smalle kolommen, maar op een tablet is er horizontale ruimte over. Het takenpaneel (±570 px breed) neemt veel ruimte in.
- **Weekraster opent op 15:00 (info)** – 12: de huidige tijd is 16:36, dus dat is geen bug. De ochtend (taken van 07:00–12:00) is niet zichtbaar zonder scrollen.
- **Eerste scherm** (01): helder. Tabs, kalender en timerbalk zijn duidelijk. De namen "Klant Delta · 15 h 49" en "Administratie met een heel lan…" in de filterbalk zijn afgekapt, wat acceptabel is.
- Draaien naar liggend (11): de navigatie schakelt goed over naar een linkerrail en de gegevens blijven behouden.

## Wat goed werkte
- Opslaan van de gewijzigde registratie: de melding met "Annuler", de teller bovenaan ging van 4 h 12 naar 4 h 13 en de offline-teller van 4 naar 5 wijzigingen.
- De start verschuiven behield de lengte (1 h 00), zoals bedoeld.
- Datums en tijden zijn goed Frans geformatteerd ("sam 19 déc", "2 h 30", "Aujourd'hui").

## Mening van Camille
"Voor mijn werk bij de klant is het bijna wat ik zoek: ik zie mijn week en kan een tijdregistratie snel corrigeren. Maar op mijn tablet voelt het nog als een uitgerekte telefoon-app, en de timer van 'Offerte uitwerken' liep al, dus ik snapte niet meteen waarom 'start' niets deed. Ik zou het blijven gebruiken, maar met enige frustratie." **Score: 7/10**
