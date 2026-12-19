# Testrapport Planner – desktop (Priya, donker thema, Engels)

**Samenvatting**
- Venster: Planner PC-app, 1366x768, donker thema, taal Engels, demo-modus (zaterdag 19 dec 2026, ca. 16:30).
- Doel doorlopen: Ctrl+K zoeken naar "Klantgesprek", maandweergave, hele-dag-event op vrijdag 25 dec maken, verwijderen, Undo, sneltoetsen (?).
- Alles uit het doel werkt; geen crashes, geen vertaalfouten gezien, donker thema goed leesbaar.
- Gevonden: alleen kleine punten (zie onder), geen blocker of major.
- Score: 8/10.

## Issues (meest ernstig eerst)

### 1. Datumveld verwerkt getypte invoer slecht (minor) — screenshots 06, 07
- Stappen: New (+) → titel typen → All day aanvinken → in het veld "Day" klikken → `25122026` typen (zonder slashes).
- Actueel: het veld toont `19/1225122026/2026`: de cijfers worden midden in de oude tekst ingevoegd, en het veld wordt niet gemaskeerd of gecorrigeerd.
- Verwacht: een toetsenbordgebruiker kan een datum typen; het veld selecteert de inhoud bij focus, of corrigeert de invoer.
- Workaround: Ctrl+A, dan `25/12/2026` typen, werkt goed.

### 2. Zoekresultaten staan niet in chronologische volgorde (cosmetic) — screenshot 02
- Stappen: Ctrl+K → "Klantgesprek".
- Actueel: volgorde 21 dec, 24 dec, 30 dec, 6 jan, daarna 18 dec, 15 dec, 9 dec… (komend oplopend, daarna verleden aflopend). Alle resultaten hebben dezelfde titel, dus alleen de datum onderscheidt ze, en er is geen kopje "Upcoming/Past".
- Verwacht: een kopje of duidelijke scheiding tussen komend en verleden.

### 3. Datumnotatie in het event-paneel wijkt af van de rest (cosmetic) — screenshot 03, 05
- Het paneel toont `21/12/2026`, terwijl de rest van de Engelse UI "Mon 21 Dec" gebruikt.

### 4. Zoeken op "Klantgesprek" toont alleen events (informatief)
- Geen taken met die naam in de demo; geen fout.

## Wat goed werkt
- Ctrl+K opent zoeken met focus in het veld; Enter opent het eerste resultaat en springt naar de juiste week (03).
- Lege zoekopdracht "zzzqq" toont "Nothing found." (14).
- Maandweergave (04) is netjes, "+N more" werkt visueel, vakantiedagen met vlag.
- Event aanmaken: toast "Event created" met Undo (08).
- Verwijderen vraagt eerst "Delete event?" met uitleg "will be removed from Google Calendar." (10); daarna toast "Event deleted" met Undo (11).
- Undo herstelt het event: toast "Undone", event staat weer op 25 dec (12). Opmerking: ik klikte Undo in een aparte aanroep en dat lukte nog net binnen de 6 seconden.
- Sneltoetsenlijst met `?` (13) is compleet, leesbaar, past in het venster. Sneltoets `W` werkte (14).

## Apparaatspecifiek (layout)
- Geen afgesneden of overlappende tekst in het 1366x768 venster. Kleine kanttekening: in de weekweergave staan korte events (bijv. "Workshop", "Overleg" op ma 21 dec 11:00–12:00) heel smal, de titel is afgekapt ("Ov", "Workshl"). Zie 01 en 03. Cosmetic.
- Schermlijst meldde "small" bij logged-time-balkjes (6 px breed) en kleine event-knoppen (16–18 px hoog): toegankelijkheid, minor.
- Het testevent "Test Friday" staat nog in de demo-agenda op 25 dec (na Undo, zoals bedoeld).

## Mening van Priya
"Ik werk bijna alleen met het toetsenbord en dat gaat goed: Ctrl+K, `?`, `W` en Esc doen wat ze zeggen, en elke actie krijgt een bericht met Undo. Het datumveld is een beetje eigenzinnig als je een datum typt, en zoekresultaten met dezelfde naam zijn lastig uit elkaar te houden. Verder ziet het er in dark mode strak uit. Ik zou het blijven gebruiken." Score: **8/10**.
