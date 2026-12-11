# Planner testrapport – Android (emulator 1080x2400, donker thema, lettergrootte 1.3×, en-GB)

Persona: James, 45, projectmanager in Londen (donker, grotere tekst, veel vergaderingen).

**Samenvatting**
- Dag-, week- en maandweergave wisselen werkt; de weergavekeuze staat achter één icoon en is vindbaar.
- Meeting "Sprint review" gemaakt voor morgen (za 12 dec) 14:00 met gast anna@example.com: gelukt, met "Event created" + Undo.
- Terugvinden via zoeken ("Sprint") werkte; een uur later zetten (15:00–16:00) en opslaan werkte ("Event saved" + Undo). Ik heb niet gecontroleerd of het evenement na het verplaatsen op 15:00 in de dagweergave staat: dat deel van het scherm lag achter de timerbalk en het takenpaneel.
- Geen crashes. Wel enkele layoutproblemen met grote tekst en een inconsistentie in dialogen.
- Er is niet getest: tijdzone, uitnodigingen aan meerdere gasten, de Undo-knop zelf.

## Problemen (meest ernstig eerst)

1. **Volgorde van knoppen "Notify" / "Don't notify" wisselt tussen dialogen** (schermen 13, 19) – minor
   - Stappen: nieuw evenement met gast, Create (scherm 13); daarna het evenement openen, tijd wijzigen, Save (scherm 19).
   - Actueel: bij aanmaken staat "Notify" rechts, "Don't notify" links; bij wijzigen staat "Notify" links en "Don't notify" rechts.
   - Verwacht: dezelfde positie voor dezelfde actie; kans op per ongeluk verkeerd tikken.

2. **Weekkop: logged-tijd afgekapt bij grote tekst** (scherm 01) – minor
   - Stappen: weekweergave bij lettergrootte 1.3×.
   - Actueel: "2 h 30" en "1 h 41" worden getoond als "2 h 3" en "1 h 4" (afgesneden); ook de dagkoppen "Thu 10"/"Sun 13" staan strak tegen elkaar/de rand.
   - Verwacht: volledige tekst of een kortere notatie.

3. **Zichtbaar kalendergebied erg klein door timerbalk + takenpaneel** (schermen 01, 21) – minor
   - Actueel: bij 1.3× en een lopende timer blijft ongeveer een derde van het scherm over voor de kalender; in de dagweergave zie je 07:00–14:00 en moet je scrollen om een evenement van 15:00 te zien. De timerbalk overlapt de onderkant van de kalender en de "+"-knop staat deels boven het raster.
   - Verwacht: het nieuwe/verplaatste evenement direct in beeld, of een lager takenpaneel.

4. **Maandweergave: afgekapte titels** (scherm 04) – cosmetic
   - Actueel: "Overle", "Werkb", "Klantg", "Avond", "Wacht", "Tweed" zonder ellipsis; bij grote tekst onleesbaar.
   - Verwacht: ellipsis (…) of korte titel, zoals in de weekweergave ("Verj…").

5. **Maandweergave: rijen krimpen na het toevoegen van een evenement** (scherm 14) – cosmetic
   - Actueel: rij 21–27 wordt veel lager en de rij met 'Kerstvakantie' op 14–20 oogt anders dan voor het aanmaken; labels worden daardoor kleiner (18 px hoog).
   - Verwacht: stabiele rijhoogte.

6. **Header: "December" wordt "Dec" en offline-icoon verschijnt na aanmaken** (schermen 14, 20, 21) – minor
   - Actueel: na het aanmaken verschijnt een "Offline … 1 change will be sent once you are back online" icoon (demo-modus: mogelijk verwacht) en de titel springt van "December" naar "Dec"; de Undo-melding "Event created" staat midden over de maandweergave.
   - Verwacht: geen verspringende header; duidelijke uitleg wat offline betekent.

7. **Toegankelijkheid** – cosmetic: "Add location" heeft een hoogte van 6 px in de lijst (scherm 06); de beschrijving van het "Drag handle" is niet bruikbaar zonder uitleg.

## Layout op dit apparaat
- Donker thema: contrast goed; grijze maandcellen van de vorige/volgende maand (30, 1–3) zijn wel erg zwak.
- Lettergrootte 1.3×: zie 2, 3, 4.
- Datum- en tijdkiezer (schermen 07, 09, 10): duidelijk, goed leesbaar, OK-knop bereikbaar. Eindtijd schuift automatisch mee (14:00→15:00; 15:00→16:00): prettig.

## Taal
Alle app-teksten in het Engels (en-GB); geen ruwe sleutels gezien. Datums als "Sat 12 Dec" en 24-uursklok passen bij en-GB.

## Mening van James
"Het hoofddoel lukt: dag/week/maand, vergadering met gast, zoeken, een uur opschuiven. Alleen: de tekst is op mijn grote lettertype soms afgekapt en ik zie door de timerbalk te weinig van mijn agenda. De notify-knoppen wisselen van plaats, dat vind ik gevaarlijk bij uitnodigingen. Ik zou het blijven gebruiken." **Score: 7/10**
