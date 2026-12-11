# Planner testrapport — persona Priya (pc-dark-en)

**Samenvatting**
- Apparaat: Planner desktop-app, venster 1366x768, donker thema, Engels.
- Doel doorlopen: zoeken (Ctrl+K) "Klantgesprek", maandweergave, hele-dag-event vrijdag 18 dec, verwijderen, Undo, sneltoetsenlijst (?).
- Alles werkte: zoeken, aanmaken ("Event created" + Undo), verwijderen met bevestiging ("Delete event?"), Undo ("Undone") en de sneltoetsenlijst.
- Geen crashes, geen ruwe vertaalsleutels, geen Nederlandse app-teksten in de Engelse UI.
- Alleen kleine ergernissen (hieronder).

## Issues (ernstigste eerst)

1. **Sneltoets W/N na zoeken gebruikt de eerder geopende datum, niet vandaag** — minor (scherm 04, 15)
   - Stappen: Ctrl+K, zoek "Klantgesprek", Enter (opent de afspraak van di 15 dec). Daarna maandweergave, nieuw event, sneltoetsenlijst, Esc, `w`, `n`.
   - Actueel: weekweergave springt naar 14–20 dec en het "New"-paneel zegt "Tue 15 Dec", niet vandaag (vr 11 dec).
   - Verwacht: `W` toont de week van vandaag, of het is duidelijk welke datum actief is. Verwarrend voor wie keyboard-first werkt.
2. **Zoekresultaten staan in een vreemde volgorde** — cosmetic (scherm 03)
   - Resultaten: toekomst oplopend (15 dec, 18 dec, 21 dec …), daarna verleden aflopend (9 dec, 3 dec …). Alle rijen heten gelijk, alleen de datum verschilt; geen scheiding tussen komend en verleden.
   - Verwacht: kopjes of een visuele scheiding.
3. **"All day" aanvinken zet "Show as" stil op Free** — cosmetic (scherm 07 → 08)
   - Bij het vinkje springt Busy naar Free zonder uitleg. Gangbaar in Google Calendar, maar niet aangekondigd.
4. **Toasts ("Event created", "Undone") blijven langer staan dan verwacht** — cosmetic (scherm 10, 14)
   - "Event created" stond nog in scherm 10 (een volle beurt later) en "Undone" nog in scherm 14. Ze overlappen de onderrand van de kalender. Onduidelijk of dit bewust is.

## Device-specifiek (1366x768, donker)
- Donker thema: contrast goed leesbaar; verleden afspraken zijn bewust gedimd (scherm 05) maar nog leesbaar.
- Het zijpaneel (Event / New / Search) maakt de weekkolommen smaller; titels worden afgekapt ("Overleg 1…", "Klantges…") en overlappende blokken op zondag zijn onleesbaar ("O…", scherm 01).
- De schermlijst meldt "COVERED" voor het takenpaneel zodra het zijpaneel open is (scherm 04). Visueel klopt dat; geen echte bug.
- Standaard starttijd bij een nieuw event was 01:45–02:45 (scherm 07); de tijd van de test is onbekend, dus niet als fout aangemerkt.

## Mening van Priya
"Sneller dan ik verwacht: Ctrl+K, typen, Enter en ik zit in de afspraak. De sneltoetsenlijst is compleet en netjes. Delete vraagt eerst om bevestiging en Undo werkt. Ik zou het gebruiken; alleen dat `W` mij naar een andere week brengt dan vandaag en de rommelige zoekvolgorde storen."

**Score: 8/10**

Opmerking: het testevent "Priya test" (18 dec) staat na Undo nog in de demo-agenda; niet opnieuw verwijderd.
