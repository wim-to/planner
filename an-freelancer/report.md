# Planner testrapport – Android (persona Sofie, freelance designer, nl-BE)

**Samenvatting**
- Toestel: Android-emulator, 1080x2400, licht thema, lettergrootte 1.0, taal Nederlands. Klok op het scherm: ca. 01:34 's nachts.
- Doel gehaald: dagplanning bekeken, overdue taak "Presentatie voorbereiden…" ingepland op za 12 dec 09:00 (met Ongedaan maken), timer gestopt (Fase verplicht), invoer op Tijd-pagina gecontroleerd (45 min, totaal 4 u 15 klopt).
- Geen crashes, geen ontbrekende vertalingen of ruwe keys gezien.
- Enkele verwarrende punten (hieronder), geen blockers.
- Aantal acties: ca. 15 van de 45; de rest van het budget is niet gebruikt.

## Issues (ernstigste eerst)

1. **Knop "Agenda" in de kopbalk opent een kalenderkeuze, geen agendaweergave** (screens 02, 03) – minor/major voor verwarring
   - Stappen: Kalender-tab → tik op het kalenderpictogram met label "Agenda".
   - Actueel: sheet met "Agenda's" (Wim, Team kalender, Feestdagen in België, Planner tijdsloten) en Wissen/Klaar. Het blad heet "Agenda" en de lijst "Agenda's".
   - Verwacht: Sofie zoekt hier "wat staat er vandaag gepland". Een duidelijker label (bv. "Kalenders") voorkomt verwarring met een agenda-/lijstweergave. Dit is mijn inschatting; controleer of "Agenda" hier bewust gekozen is.

2. **Ingeplande taak blijft onder "Te laat"** (screen 10) – minor
   - Stappen: taak met deadline do 10 dec inplannen op za 12 dec 09:00.
   - Actueel: taak blijft in de groep "Te laat" (deadline rood), ook al is ze ingepland. Dat past bij de deadline, maar geeft de indruk dat er niets gebeurd is, terwijl de toast het wel bevestigt.
   - Verwacht: eventueel een hint dat de taak is ingepland, of duidelijker onderscheid.

3. **"Offline"-indicator verschijnt na de eerste wijziging** (screens 10, 15, 16) – minor (mogelijk demo-gedrag)
   - Na het opslaan verschijnt een wolkpictogram met teller ("Offline. Laatst bijgewerkt om 01:34. 1 wijziging wordt verstuurd…"). Het pictogram vervangt de plek van andere knoppen en de titel wordt ingekort van "December" naar "Dec" (screen 10). In demo-modus verwacht, maar de verschuiving van de kopbalk is zichtbaar.

4. **Gekozen Fase niet zichtbaar in tijdsregistratie** (screen 16) – cosmetic
   - Bij stoppen moest ik Fase * kiezen (Ontwerp). In de lijst op Tijd wordt de Fase niet getoond; controle van de invoer kan dus alleen via Notion.

5. **Geen Undo na "Timer gestopt"** (screen 15) – minor
   - Toast zonder Ongedaan maken; de registratie is wel te verwijderen op de Tijd-pagina (met prullenbak). Vraag: is er bevestiging bij verwijderen? Niet getest.

6. **Taken-blad vult het hele scherm bij omhoog slepen** (screen 04) – cosmetic
   - De kalender verdwijnt volledig; terugslepen werkt wel (screen 11).

## Device-specifieke layout
- Weekweergave opent rond de huidige tijd (01:00); dat klopt met de klok (01:34), geen bug. Nuttig voor Sofie overdag.
- Verjaardag/SEO-check/Teamdag als hele-dag-chips in de zondag-/zaterdagkolom worden afgekapt ("Verjaa…", "SEO-c…") – cosmetic, normaal bij smalle kolommen.
- Kleine blokken op 09:00 (Mails, Stand-up, Tandarts, mijn nieuwe taak) overlappen op één plek in de week en zijn nauwelijks leesbaar ("T…") (screen 15) – minor.
- Geen `NO LABEL`, `COVERED` of `ERRORS` meldingen gezien.

## Mening van Sofie
"Het inplannen ging snel en ik kreeg meteen een melding met Ongedaan maken, dat vind ik fijn. Het stoppen van de timer vroeg om een Fase, dat was duidelijk uitgelegd. Wel zocht ik even naar 'wat staat er vandaag', want de knop 'Agenda' deed iets anders dan ik dacht. Ik zou het blijven gebruiken." **Score: 7/10**
