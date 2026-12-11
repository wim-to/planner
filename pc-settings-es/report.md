# Testrapport Planner (desktop, 1280x800, licht, Español) — persona Lucía

**Samenvatting**
- Venster 1280x800, licht thema, taal Español, demo-modus.
- Alle instellingensecties doorlopen (Cuentas, Calendarios, Proyectos, Notificaciones, Visualización, Windows, Asistentes de IA, Copia de seguridad). Sincronización de calendarios bewust overgeslagen (buiten scope).
- Begin van de week (Domingo), begin van de dag (05:00), nieuw project "Marketing" met kleur (groen) werken en blijven bewaard na herladen.
- Geen crashes, geen foutmeldingen, geen vertaalfouten in de eigen teksten van de app gevonden.
- Wel een aantal feedback- en gebruiksproblemen (hieronder), allemaal klein.

## Issues (zwaarste eerst)

1. **Geen bevestiging na wijzigen van instelling of toevoegen van project** (minor) — schermen 06, 12, 14
   - Stappen: Ajustes > Proyectos > naam "Marketing" > "Añadir proyecto"; of Visualización > "La semana empieza el" = Domingo; of "El día empieza a las" = 05:00.
   - Actueel: de wijziging werkt direct, maar er verschijnt geen korte melding (toast). Een voorzichtige gebruiker weet niet zeker of het is opgeslagen.
   - Verwacht: korte melding, bijv. "Proyecto añadido" / "Ajuste guardado".
   - Opmerking: het toast kan binnen mijn beurt al verdwenen zijn; niet in dezelfde call gecontroleerd.

2. **Kleur kiezen bij nieuw project niet in de aanmaakstap** (minor) — schermen 05, 06
   - Het veld "Proyecto nuevo" heeft alleen een naam; het project krijgt automatisch blauw en het bewerkpaneel gaat open. Kleur kiezen kan daarna via de cirkel, maar de gebruiker moet dit zelf ontdekken. Het paneel blijft open zonder duidelijke "Guardar"; het is niet duidelijk dat alles automatisch wordt bewaard.

3. **Titels in de tab Tiempo afgekapt** (cosmetisch) — scherm 20
   - "Offerte uit…", "Teamoverle…", "Facturen co…" zijn afgekapt omdat de kolom smal is, terwijl rechts veel lege ruimte is. Tijd en iconen nemen veel plaats in.

4. **Drie iconen (open, prullenbak, start) per tijdregel dicht op elkaar** (cosmetisch) — scherm 20
   - Prullenbak staat vlak naast de startknop; kans op misklik. (Verwijderen niet getest.)

5. **Kopje "Windows" in Ajustes niet vertaald/uitgelegd** (cosmetisch) — scherm 02, 16
   - Naam van platform, dus acceptabel, maar voor een niet-technische gebruiker weinig zeggend; onderschrift ontbreekt in de lijst (andere rijen hebben er wel een).

6. **Week-/agendaweergave: Dom 13 in smalle zijpaneel-situatie** (cosmetisch) — scherm 02
   - Met het instellingenpaneel open wordt de kalender smal: gebeurtenissen als "Overlap A/B/C" en "Workshop/Werkblok" worden onleesbare smalle kolommen ("O", "W…"). Dat is een layoutprobleem van overlappende demo-events, geen fout.

## Apparaat-/venstergebonden layout
- Met een open zijpaneel (Ajustes) verdwijnt het Tareas-paneel en wordt de week krap: zondag/ zaterdag bijna afgesneden (scherm 12: "Teamdag in G…" afgekapt). Geen overlap of horizontale scroll gemeld door de tool (geen LAYOUT-waarschuwing).
- Geen NO LABEL, COVERED (buiten het verwachte paneel-effect) of ERRORS-meldingen op de instellingenschermen. Op scherm 03 meldt de tool bij de achterliggende Tareas-lijst "COVERED", dat is het overliggende paneel.

## Gedrag dat klopte
- Weekstart Domingo: kalender toont Dom 6 – Sáb 12 (scherm 12); Tareas-groepen verschuiven mee ("La semana que viene" bevat nu 13 dic).
- Beginuur 05:00: rooster begint om 05:00 (scherm 14).
- Agenda-weergave (scherm 22) en Tareas-bord (scherm 19) tonen correct, in het Spaans. Datumformaat DD/MM/YYYY consequent (scherm 21).
- Na herladen: Marketing en instellingen aanwezig (scherm 23).
- Knop "Añadir proyecto" is uitgeschakeld bij lege naam (scherm 05): goede lege-staat.
- Niet getest: "Planning view" als aparte naam bestaat niet in de UI; ik heb Tareas, Tiempo en Agenda als planningsschermen gecontroleerd.

## Mening van Lucía
"Ik heb alles kunnen instellen zonder hulp en het onthoudt mijn keuzes. Alleen zie ik nooit een bevestiging, dus ik controleer steeds of het echt is opgeslagen. Bij een nieuw project had ik de kleur graag meteen gekozen. Ik zou het blijven gebruiken." — **Score 7/10**
