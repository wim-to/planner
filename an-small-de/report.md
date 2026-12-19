# Testbericht Planner – Android (Persona Jonas, de-DE, Schrift 1,5×)

**Gerät:** Android-Emulator 720x1280, Dichte 320, Schriftgröße 1,5×, Demo-Modus, hell, Deutsch.

## Zusammenfassung
1. Ziel teilweise erreicht: "Facturen nakijken" ließ sich mit "Aufgabe erledigen?" erledigen. "Rückgängig" konnte ich nicht belegen: Die Meldung war bei meinem Tipp schon weg (Screenshot 06 zeigt sie).
2. Einstellungen (Darstellung, Sprache, Benachrichtigungen) sind vollständig auf Deutsch. Hell/Dunkel funktioniert (13, 14).
3. Mit großer Schrift ist die Aufgabenübersicht überladen und die Wochenansicht stark abgeschnitten.
4. Bei der ClickUp-Aufgabe "Homepage ontwerp" öffnet der Kreis den Editor statt "Aufgabe erledigen?".
5. Dazu kommen einige Abschneidungen und fehlende Beschriftungen (siehe unten).

## Probleme (schwerste zuerst)

### 1. Kreis einer ClickUp-Aufgabe erledigt nicht, sondern öffnet den Editor – major
- Screenshots: 07, 09, 19, 21 (Liste in 20)
- Schritte: Aufgaben → Abschnitt "Morgen" → Kreis links von "Homepage ontwerp" (Website herwerken, ClickUp) antippen.
- Ist: Der Aufgaben-Editor öffnet sich, in vier Versuchen nie die Rückfrage "Aufgabe erledigen?". Im Elementbaum ist der Kreis eine "View" ("Homepage ontwerp erledigen"), bei Facturen und Presentatie ein "Button".
- Soll: Wie bei "Facturen nakijken" erscheint "Aufgabe erledigen?".
- Hinweis: Ob es am Quellsystem (ClickUp) oder am Element liegt, habe ich nicht geklärt.

### 2. Kreis der überfälligen Aufgabe "Presentatie…" reagierte nicht – minor (unsicher)
- Screenshots: 22, 23
- Schritte: Liste scrollen, bis die Karte direkt unter der Überschrift "Überfällig" liegt; den Kreis bei (92,238) antippen.
- Ist: Keine Rückfrage zu sehen. Der folgende Tipp landete vermutlich auf der Karte "Homepage ontwerp", deren Editor sich öffnete. Wahrscheinlich liegt die klebende Überschrift "Überfällig" über dem Kreis (siehe Punkt 4); sicher bin ich nicht.
- Soll: Die Rückfrage erscheint.

### 3. Rückgängig nicht verifiziert – minor (Testeinschränkung)
- Screenshots: 05, 06, 07
- "Erledigen" tippen zeigt die Meldung "Aufgabe erledigt" mit "Rückgängig" (06). Mein Tipp danach, in einem weiteren Aufruf, kam zu spät. Einen zweiten Versuch in einem Aufruf konnte ich nicht durchführen, weil die Aufgaben aus Punkt 1 und 2 nicht reagierten.
- Ich kann daher nicht sagen, ob Rückgängig funktioniert. "Facturen nakijken" blieb erledigt und ist aus der Liste verschwunden.
- Für Nutzer mit großer Schrift ist die Meldung (6 s, bei 1,5× Schrift zweizeilig) knapp bemessen. Das ist die Entscheidung des Besitzers, ich erwähne es nur.

### 4. Klebende Überschrift "Überfällig" überdeckt Karten – minor
- Screenshots: 04, 06, 20
- Beim Scrollen bleibt "Überfällig 1" oben stehen und schneidet die Karte "Presentatie…" ab (Titel in 04 oben angeschnitten). Der Kreis liegt dann unter der Überschrift.
- Erwartet: Die Überschrift verdeckt keine Bedienelemente.

### 5. Übersichtskarte füllt fast den ganzen Bildschirm – minor
- Screenshot: 02
- Bei 1,5× Schrift sieht man nach dem Öffnen von "Aufgaben" fast nur die Karte, die Liste ist nicht sichtbar. Der Text "0 eingeplant · 3 noch nicht" wird vom Timerbalken abgeschnitten. Ich musste die Karte per Pfeil zuklappen (03). Der Pfeil hat im Elementbaum keine Beschriftung.
- Erwartet: Die Liste ist erreichbar, ohne dass man die Karte zuklappen muss.

### 6. Timer-Pfeil fehlt bei "Facturen nakijken" – cosmetic
- Screenshot: 04
- "Presentatie…" hat einen Start-Pfeil (Timer). "Facturen nakijken" hat keinen (im Elementbaum fehlt er auch). Erwartet: Beide Karten bieten "Start".

### 7. Lange Namen abgeschnitten – cosmetic
- Screenshots: 02, 04, 06
- "Administratie met e…", "Presentatie voorbereiden voor…". Die Namen sind Demo-Daten, werden aber nirgends ganz lesbar angezeigt.

## Gerätespezifisch (kleines Telefon, 1,5× Schrift)
- Wochenansicht (01): Die Kopfzeile ist abgeschnitten ("2Std.30", "1Std.41", "Tea…", "Kerstvakan…", "Verj…"), die Zeitleiste zeigt nur wenige Stunden. Schwer lesbar. Mehrere Elemente ohne Label (NO LABEL).
- Der Timer-Balken und das "+" decken ab 17:00 einen Teil der Zeitleiste ab (01).
- Der Filterchip "Klant Delta · 15 Std. 49" ist abgeschnitten, daneben ein halber Chip (01).
- Einstellungen: "4 von 4 sichtbar" bricht in der Kachel um (10), unschön, aber lesbar.

## Zugänglichkeit
- NO LABEL: mehrere Views im Kalender (01); die "Fälligkeit"-Symbole sind 28x28 px (04, 20), also unter 48 px.

## Positiv
- Alle App-Texte, die Rückfrage "Aufgabe erledigen?" mit "Erledigen/Abbrechen" und die Einstellungen sind auf Deutsch, keine rohen Schlüssel.
- Dunkelmodus gut lesbar (13). Die Einstellung bleibt nach dem Verlassen erhalten ("Hell · Deutsch", 16).
- Benachrichtigungen (17) klar gegliedert. Die Sprachliste (15) zeigt alle Sprachen mit eigenem Namen.

## Meinung von Jonas
"Die Texte sind verständlich und auf Deutsch, die Einstellungen finde ich gut. Aber ich tippe einen Kreis an, und es öffnet sich etwas ganz anderes. In der Buchhaltung muss ich mich darauf verlassen können, dass ein Haken auch einer ist, und das Rückgängig war mir zu schnell weg. Auf meinem kleinen Telefon ist die Wochenansicht kaum lesbar. Ich würde es mit Vorbehalt weiter probieren." **Note: 5/10**
