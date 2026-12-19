# Planner – testrapport (desktop, 1280x800, ES, licht) – persona Lucía

**Samenvatting**
- Venster: Planner PC-app, 1280x800, taal Español, licht thema, demomodus.
- Alle 8 instellingsonderdelen doorlopen (Calendarios, Proyectos, Cuentas, Asistentes de IA, Notificaciones, Apariencia, Windows, Copia de seguridad).
- Begin van de week (Lunes → Domingo) en uren (07:00 → 06:00) wijzigen werkt direct en blijft na herladen bewaard.
- Project "Marketing" met groen toegevoegd en zichtbaar in lijst, taakfilter en zijbalk. Geen enkele bevestiging.
- Geen crashes. Gevonden: één layoutprobleem (tabs "Nuevo"), enkele verwarrende punten. Aan de spaanse teksten van de app zelf zag ik niets mis; "Planning view" was niet eenduidig te vinden.

## Problemen (ernstigste eerst)

1. **Tabs in het paneel "Nuevo" overlappen en worden afgesneden** (schermen 19) – minor/cosmetic
   - Stappen: klik op + (Nuevo) in de bovenbalk bij breedte 1280.
   - Actueel: tabbalk "Evento | Tiempo de proyecto | Tarea | Rutina | Temporizador": "Tarea" wordt overlapt door "Tiempo de proyecto", "Rutina" staat tegen de rand, "Temporiza…" is afgekapt.
   - Verwacht: alle tabs volledig leesbaar (kortere labels, scroll of twee regels).

2. **Nieuw project wordt direct aangemaakt zonder bevestiging, met standaardnaam "Proyecto nuevo"** (schermen 09–12) – minor
   - Stappen: Ajustes > Proyectos > "Añadir proyecto".
   - Actueel: het project bestaat meteen (en blijft bestaan als je terugkeert zonder te typen); geen melding "Proyecto creado", geen Opslaan/Annuleren. Eliminar proyecto staat direct onder het formulier.
   - Verwacht: duidelijke bevestiging of Cancelar/Guardar; voor een voorzichtige gebruiker is onduidelijk dat het al opgeslagen is.

3. **Geen feedback bij wijzigen instellingen** (schermen 04, 07) – cosmetic (bewuste keuze van de eigenaar, wel verwarrend voor Lucía). Week begint op zondag: de kalender springt van 14–20 dic naar 13–19 dic, zonder uitleg.

4. **"Planning view" niet duidelijk te vinden / filter "Fecha: Planificación"** (schermen 21–23) – minor
   - In Tareas: filter > Fecha > "Planificación" > "Listo" lijkt de kolommen (Atrasadas/Hoy/Mañana/La semana que viene) niet zichtbaar te veranderen; alleen een blauw bolletje op het filterpictogram. Samenvattingskaart zegt "0 planificadas · 2 aún no". Onduidelijk wat er veranderd is.

5. **Inconsistente tellingen in Notificaciones** (scherm 15) – cosmetic: "4 de 4 calendarios" terwijl Calendarios "5 de 5 visibles" zegt (twee compacte kalenders met slot, dus mogelijk bedoeld, maar verwarrend).

6. **Copia de seguridad zonder uitleg** (scherm 18) – cosmetic: alleen knoppen "Exportar" / "Importar", geen tekst over wat er geëxporteerd wordt of wat Importar overschrijft.

7. **Toegankelijkheid** – minor: veel kleine kalenderitems (small 84x16, 28x16), de tijdregistratie-balkjes zijn 6 px breed; zijpaneel-schakelaars in Tareas-instellingen zonder zichtbaar label in de lijst (alleen icoon).

## Apparaatspecifiek
- Bij geopend instellingenpaneel (≈420 px) wordt de week in de kalender rechts afgesneden (kolom zaterdag/zondag net onder het paneel); paneel dekt de zijbalk (COVERED is verwacht).
- "Windows" blijft zo in het Spaans (bedoeld).
- Uren-dropdown (El día empieza a las) opent een lijst die onder het scherm doorloopt; scrollen nodig om 20:00 te kiezen.

## Mening van Lucía
"Het instellen ging vlot: ik kon de week op zondag laten beginnen en de uren aanpassen en het bleef staan. Wat ik mis is een bevestiging als ik iets doe, vooral bij het nieuwe project Marketing: het was er plots al. De tabs bovenaan bij 'Nuevo' lopen door elkaar. Ik zou het blijven gebruiken, maar ik ben liever zeker dat iets is opgeslagen." Score: **7/10**.
