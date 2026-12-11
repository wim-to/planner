# Planner Android-Test – Persona Jonas (de-DE, 720x1280, Dichte 320, Schrift 1,5x, hell)

**Zusammenfassung**
- Gerät: kleiner Android-Emulator 720x1280, größte Schriftgröße (1,5), Deutsch, Demo-Modus.
- Ziel erreicht: Aufgaben von "Administratie…" gefunden (Filter → "Nach Projekt"), "Facturen nakijken" erledigt (mit Rückfrage), Rückgängig funktioniert, Einstellungen geprüft.
- Hauptprobleme: Wochenkopf im Kalender bei großer Schrift abgeschnitten/überlappend; Aufgabenliste hat durch Timer-Leiste + Kopf nur etwa die Hälfte des Bildschirms; keine Sprachauswahl auffindbar.
- Texte sind durchgehend Deutsch, keine rohen Schlüssel gesehen.
- Score 7/10.

## Probleme (schwerste zuerst)

1. **Wochenkopf im Kalender bei Schriftgröße 1,5 beschädigt** (Screenshot 01) – minor/major
   - Schritte: App starten (Kalender, Wochenansicht).
   - Ist: Tageszahlen "10", "11", "12", "13" überlappen/werden abgeschnitten ("10", "11" laufen in den nächsten Tag), Erfassungszeit unter Do/Fr als "2 St…", "1 St…" abgeschnitten (Beschriftung lautet eigentlich "2 Std. 30"). Ganztags-Termine ("Ve…", "Teamda…", "SE…") unlesbar; Montag–Mittwoch ohne Platz.
   - Erwartet: Kopf wächst mit oder skaliert die Schrift begrenzt; Texte vollständig lesbar. Für Jonas ist der erste Bildschirm kaum lesbar.
   - Außerdem: Das Zeitraster zeigt nur 01:00–02:00 (Uhr 1:33, also korrekt), aber der sichtbare Kalenderbereich ist nur ~250 px hoch, weil Timer-Pille und Aufgabenblatt viel Platz belegen.

2. **Aufgabenliste: sehr wenig Platz zum Lesen** (Screenshots 02, 03, 06, 07) – minor
   - Ist: Schwebende Timer-Pille ("Offerte uitwe…") und "+"-Button verdecken den unteren Teil der Liste; Listenbereich (scrollbar) endet bei ca. y=900. Karten werden unten abgeschnitten, Gruppenüberschrift klebt unter dem Kopf ("Website herwerken 3" wird beim Scrollen halb angeschnitten, Screenshot 06/07).
   - Erwartet: Liste scrollt über die Pille hinaus oder bekommt Abstand unten.

3. **Segment-Schalter "Nicht eingep…" abgeschnitten** (Screenshot 02) – cosmetic
   - Der Text "Nicht eingeplant" wird bei großer Schrift mit "…" gekürzt (im Filterblatt Screenshot 04 steht er voll).

4. **Keine Sprachauswahl in Einstellungen → Darstellung** (Screenshots 14–16) – minor
   - Die Zeile heißt "Hell · Deutsch", das Untermenü "Darstellung" enthält aber nur Design (System/Hell/Dunkel) und "Dynamische Farben". Jonas fand keine Möglichkeit, die Sprache zu prüfen oder zu ändern. Erwartet: Sprachauswahl oder Hinweis "folgt Systemsprache".

5. **Rückgängig-Meldung sehr kurz** (Screenshots 09, 10, 12) – cosmetic/minor
   - Nach "Erledigen" erscheint "Aufgabe erledigt / Rückgängig". Ein Tipp in der nächsten Aktion (nach ca. 10 s) traf die Stelle nicht mehr und öffnete stattdessen die darunterliegende Aufgabe "Belastingaangifte" (Screenshot 10) – für langsame Nutzer riskant. Im selben Aufruf funktioniert Rückgängig (Screenshot 12: "Rückgängig gemacht", Zähler wieder 9), also kein Fehler, nur kurz. Die Meldung liegt zudem über der Liste und verdeckt Karten.

6. **Accessibility** (Screenshot 04) – minor
   - Im Filterblatt "Aufgaben filtern" ein Schalter ganz unten ohne Beschriftung (`NO LABEL`, 312x51 bei 204,1254), nicht benannt für Screenreader. Auch ein unbenanntes Element im Aufgabendetail (Screenshot 10, 360,1021).

7. **Erledigen-Dialog** (Screenshot 08) – positiv
   - Vor dem Erledigen kommt "Aufgabe erledigen?" mit Abbrechen/Erledigen. Gut, aber zusammen mit Rückgängig doppelt; beim Abhaken einer Aufgabe ein Extra-Schritt.

## Geräte-spezifisch
- Siehe 1–3: große Schrift auf 720x1280 führt zu abgeschnittenen Texten im Kalenderkopf und zu knappem Platz in der Aufgabenliste.
- Dunkles Design (Screenshot 16): Kontraste gut, Umschalten greift sofort. Nach Zurück auf Hell wieder gesetzt.
- Benachrichtigungen (Screenshot 18): lesbar, Warnkarte "Erinnerungen können ein paar Minuten zu spät kommen" hat guten Kontrast; Folgetext "Folgt den Erinnerungen jedes Termins…" wird am Rand des Bildschirms abgeschnitten, man muss scrollen (normal).

## Meinung von Jonas
"Die Aufgaben habe ich gefunden und die Rückfrage vor dem Erledigen gefällt mir. Der Kalender oben ist bei meiner großen Schrift aber ein Durcheinander – Zahlen laufen ineinander, und die Liste sehe ich nur zur Hälfte. Die Sprache konnte ich nirgends einstellen. Ich würde es mit Geduld weiter nutzen, wenn die große Schrift sauber dargestellt wird." – **7/10**
