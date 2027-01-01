# QuranApp – Funktionswünsche und Anforderungen

Sammlung der Wünsche des Projektinhabers für diesen Fork (Basis: quran_android).
Neue Wünsche hier eintragen, mit Status und, wo nötig, den Details der Umsetzung.
Fertige APK nach jedem Push auf `main`: <https://github.com/TalipV/QuranApp/releases/tag/latest>

Status: ✅ umgesetzt · 🧪 umgesetzt, noch nicht am Gerät bestätigt · ⏳ offen

---

## Auslieferung

| # | Wunsch | Status |
|---|--------|--------|
| A1 | Änderungen direkt auf `main`; jede Änderung baut automatisch eine APK. | ✅ |
| A2 | Immer derselbe Link mit der aktuellen APK (Release `latest`, alte Releases werden entfernt). | ✅ |
| A5 | **Nie Vollbildmodus, Leisten immer sichtbar:** Im Leser werden weder Status- und Navigationsleiste (Softkeys) noch die App-eigenen Leisten (Titelleiste oben, Audio-/Rezitationsleiste unten) ausgeblendet – nicht per Antippen und nicht automatisch (seit 0.10.0). Die Seite liegt dazwischen statt darunter, damit keine Zeilen verdeckt werden. (`PagerActivity.toggleActionBar`, `keepPageBetweenBars`) | 🧪 |
| A6 | **Update-Check:** Beim Öffnen des Hauptbildschirms (höchstens alle 5 Minuten, im Hintergrund) wird das Release `latest` abgefragt (`api.github.com/repos/TalipV/QuranApp/releases/tags/latest`, Timeout 15 s). Die Version kommt aus dem Release-Titel, ein Release ohne Assets wird ignoriert, Fehler werden nur geloggt. Ist sie neuer als die installierte (numerischer Vergleich je Segment), erscheint ein nicht abbrechbarer Dialog „Update verfügbar – Installiert: X / Neu: Y“ mit „Downloadseite öffnen“ (Dialog bleibt offen) und „Version überspringen“ (seit 0.7.1 statt „3 Stunden stumm“: diese Version wird nicht mehr gemeldet, erst wieder eine neuere). Die gefundene Version wird gespeichert, damit der Dialog beim nächsten Start sofort kommt. Texte auf Deutsch und Englisch. Code: `app/.../quranapp/UpdateChecker.kt`. | 🧪 |
| A7 | **Kein automatisches Scrollen auf der Startseite:** Suren- und Juz-Liste sprangen beim Anzeigen zur Sure bzw. zum Juz der zuletzt gelesenen Seite (Verhalten der Original-App, nicht der Tracker). Seit 0.10.1 beginnen beide Listen oben; weiterlesen geht über die Tracker-Karten. Der Upstream-Merge in 0.18.0 hatte den Sprung neu eingebaut (über `latestPageFlow` in `onViewCreated`); in 0.20.1 wieder entfernt. Bei künftigen Upstream-Merges darauf achten. (`SuraListFragment`/`JuzListFragment`) | 🧪 |
| A8 | **Aya-Menü auf Deutsch, unabhängig von der Gerätesprache** (0.14.1): Die Standardtexte des neuen Aya-Menüs (aus quran_android) sind deutsch, wie die übrigen QuranApp-Texte. (`feature/ayahmenu/src/main/res/values/strings.xml`) | 🧪 |
| A4 | Versionsnummern und APK-Namen wie bei PrayerTimeEngine: eigene Version `0.x.y` (von Claude pro Push erhöht), versionCode aus der Build-Nummer, APK `QuranApp-<Version>.apk`, Release-Titel `<Version> (Build N, Datum)`. Regeln in `CLAUDE.md`. | ✅ |
| A3 | Eigene App-ID/eigener Name („QuranApp“), damit die App neben dem Original installierbar ist. | ✅ |

## Rezitationserkennung allgemein (Tilawa, offline)

| # | Wunsch | Status |
|---|--------|--------|
| R1 | Live-Rezitation im Mushaf-Leser: aktuelle Aya und aktuelles Wort markieren, Seite blättert mit. | ✅ |
| R2 | Eigener Rezitationsmodus (unten rechts in der Audioleiste ein/aus), getrennt von der Wiedergabe. | ✅ |
| R3 | Ladefortschritt des Modells sichtbar (Prozent); Start während des Ladens wird nachgeholt. | ✅ |
| R4 | Modell nur einmal laden – Suren-Liste und Leser teilen sich eine Engine. | ✅ |
| R5 | Hifẓ-Modus: noch nicht rezitierte Ayat ausblenden. Seit 0.29.1 wird die laufende Aya Wort für Wort aufgedeckt (bis zum gerade erkannten Wort, samt Pausenzeichen danach verdeckt), nicht mehr als Ganzes, sobald sie erkannt ist; verdeckte Ayat reichen bis an den Seitenrand und etwas über ihre Glyphen hinaus (vorher blieben am Zeilenrand Pünktchen sichtbar). | 🧪 |
| R6 | **Erkennung verbessern: Umstieg auf Tilawa 1.0.0-rc.0** (neue Engine, verfolgt Wort für Wort, Modell `lite` mit 25 MB). Die Vokalprüfung (Ḥaraka), die Erkennung von Wiederholungen und „Aya nicht verständlich“ fallen vorerst weg, weil 1.0 sie noch nicht kann. Der Inhaber hat zugestimmt, zuerst ohne sie zu testen. | 🧪 |
| R8 | Modell `full` (68 MB) statt `lite`: Das Zielgerät (Galaxy S24 Ultra) hat genug Leistung, Genauigkeit geht vor Größe. | 🧪 |
| R9 | Tilawa auf 1.0.0-rc.1 aktualisiert (gleiche Modelle; Engine-Fehlerbehebungen: aʿūḏu billāh wird nicht mehr als 2:67/16:98 erkannt, weniger Fehlalarme bei Ikhfāʾ/Iqlāb und schneller Rezitation, keine doppelte „Stelle übersprungen“-Meldung). Unsere eigene Einleitungs-Erkennung bleibt als zweite Sicherung. | 🧪 |
| R10 | Tilawa 2.0.1 mit den **v2-Modellen** (`tilawa-v2-full`, Referenz `ref-v3`) und onnxruntime 1.30.0. Laut Entwickler deutlich weniger Fehlalarme (Dauer-Rezitation Juz 1–13: full 26–28 statt 88 Warnungen; Präzision ~92 %, Trefferquote ~81 %). Gleiche vier Fehlerarten, weiterhin keine Vokal-/Tajwīd-Prüfung. Brücke: „ambiguous“ mit klarem Vorsprung (≥ 80 %, Konkurrenz ≤ 30 %) zählt wie „locked“, weil v2 z. B. bei 1:2/6:1 lange mehrdeutig bleibt. Die Referenz wählt `build.mjs` passend zum Modell und legt sie als `reference.json` ab. | 🧪 |
| R11 | Modell `lite` (`tilawa-v2-lite`, 25 MB) statt `full` – auf Wunsch des Inhabers, weil `full` auf dem Handy zu langsam war (Version 0.8.0). Laut Entwickler hat `lite` v2 sogar etwas weniger Fehlalarme (Präzision 93,3 %, Trefferquote 80,0 %). Umschalten: `recitation-web/src/model.json`. | 🧪 |
| R12 | Tilawa 2.1.0 (Version 0.9.0): Engine etwa doppelt so schnell bei gleichen Ergebnissen, vorgegebene Passagen werden früher erkannt, weniger falsche Sprünge. Modelle unverändert (`lite` v2). | 🧪 |
| R13 | **Tilawa 2.4.0 mit v3-Modellen, beide Stufen in der App, Einstellungen an einer Stelle** (Version 0.14.0): `lite` und `full` (v3) sind beide enthalten und in der App umschaltbar. Laut Entwickler v3: Präzision 98 % (statt 93 %), keine falschen Warnungen bei freier Rezitation fehlerfreier Aufnahmen, viel genauere Wortanfänge. Einstellungs-Knopf (Zahnrad) in der Rezitationsleiste: Modell, Modus (Korrektur / nur mitlesen), gemeldete Gedächtnisfehler (4 Arten), Aussprache-Modus an/aus mit 14 Regeln (Vokal, Shadda, Madd, Ghunna, Qalqala, Tafkhīm, 8 Konsonantenpaare). Code: `TilawaSettings.kt`, `TilawaSettingsDialog.kt`. | 🧪 |
| R14 | **Aussprache-Hinweise nennen den Buchstaben** (0.15.0): z. B. „2. Rā (ر) – zu hell gesprochen (Tafkhīm fehlt)“; bei mehreren gleichen Buchstaben im Wort mit Ordnungszahl. Fehlerhinweise erscheinen als Einblendung oben auf der Seite (statt Toast): Wort groß in arabischer Schrift, betroffener Buchstabe rot. Auf der Mushaf-Seite selbst lässt sich nur das ganze Wort markieren (die Seite ist ein Bild mit Wort-Umrissen). Technik: Build-Patch an `@tilawa/core` liefert die Lautposition (`sitePos`, `build.mjs`), `recitation-web/src/site.ts` bestimmt Buchstabe, Nummer und Stelle im Wort, `MistakeBanner.kt` zeigt es an. | 🧪 |
| R15 | **Fehlerhistorie** (0.16.0): Knopf (Ausrufezeichen im Kreis) in der Rezitationsleiste öffnet eine scrollbare Übersicht der Fehler der aktuellen bzw. letzten Rezitation, gruppiert nach Fehlerart (häufigste zuerst), Abschnitte ein-/ausklappbar; je Eintrag Vers, Wortnummer, Wort, Uhrzeit und bei Aussprache-Fehlern der Buchstabe. Antippen springt zur Stelle. Die Historie bleibt nach dem Beenden erhalten, bis eine neue Rezitation beginnt. Gestaltung soll später noch verfeinert werden. (`MistakeHistoryDialog.kt`) | 🧪 |
| R16 | **Wort-Markierung blieb am Aya-Ende beim vorletzten Wort stehen** (0.16.0): Die Engine meldet das letzte Wort zuverlässig (geprüft mit vier Rezitatoren). Ursache in der App: Beim Einlesen der Wort-Umrisse galt die letzte Glyphe jeder Aya pauschal als Aya-Endzeichen. Jetzt entscheidet die Wortanzahl der Aya (`AyahWordCounts`, aus der Tilawa-Referenz; stimmt bei allen 6.236 Ayat mit der Seitenzählung überein): Glyphen = Wörter → kein Endzeichen, alle sind Wörter. | 🧪 |
| R17 | **Madd wurde praktisch nie geprüft** (0.17.0): Tilawa beurteilt eine Madd-Länge erst, nachdem in derselben Aufnahme 5 natürliche Madds (2 Harakat) gemessen wurden, um das Tempo zu kennen. Jedes Mikrofon-Starten beginnt neu, daher wurden z. B. in 2:20 nur 3 von 14 Madd-Stellen beurteilt, Madd Muttasil nie. Behoben per Build-Patch (`build.mjs`, `duration.js`): Fehlt diese Basis, dient das allgemeine Sprechtempo (Vokaldauer ×2) als Maßstab. Test: Madd Muttasil in 2:20 (أَضَآءَ) auf 2 Harakat gekürzt → als zu kurz gemeldet (Alafasy, Husary, Minshawy; lite und full; Sicherheit 0,92–0,98). Korrekte Rezitation 2:19–23 (2–3,5 Min.) ergab bei allen drei und beiden Modellen keinen einzigen Aussprache-Hinweis. Nur im Aussprache-Modus aktiv. | 🧪 |
| R18 | **Aufnahme pausiert beim Verlassen** (0.17.0): Seite verlassen, anderer Bildschirm, App in den Hintergrund oder Bildschirm aus → die Aufnahme pausiert, die Sitzung bleibt erhalten (weiter mit dem Mikrofon-Knopf). Auch „Stelle finden“ hört im Hintergrund nicht weiter. | 🧪 |
| R19 | **Tilawa 2.5.0** (0.19.0): neuer Tilawa-v5-Wortprüfer (2,2 MB, mitgeliefert als `word-verifier.onnx`) prüft im Aussprache-Modus jedes fertige Wort samt Umgebung (Vokale, Konsonanten, Shadda, Tajwīd). Madd-Hinweise nennen jetzt die gehaltene Länge, z. B. „Madd Muttaṣil zu kurz: ca. 2 statt 4–5 Ḥarakāt“. Außerdem laut Tilawa: Sprünge über mehrere Ayat und Auslassungen werden schneller gemeldet, vertauschte Verb-Präfixe (تستوي/يستوي) als falsches Wort erkannt. Eigene Tests: gekürzter Muttaṣil in 2:20 bei 3 Rezitatoren × 2 Modellen 6/6 gemeldet; korrekte Rezitation 2:19–23 mit Wortprüfer 3 Hinweise auf ca. 900 Wörter (ohne: 0), alle bei Minshawy. Buchstaben-Patch (`build.mjs`) an 2.5 angepasst. | 🧪 |
| R20 | **Alle Tilawa-Funktionen einzeln schaltbar** (0.20.0): Wunsch des Inhabers, Feature für Feature testen zu können. Zusätzlich zu Modell, Modus, Gedächtnisfehler- und Aussprache-Klassen jetzt in den Einstellungen: *Fehler melden* (beim nächsten Wort / nach 2,5 s wie Tilawa-Standard), *Wortprüfer (Tilawa V5)* an/aus, *Madd ab Aufnahmebeginn prüfen* (eigene Ergänzung aus R17) an/aus. Alles standardmäßig an bzw. „nächstes Wort“. Nicht eingebaut: Tilawas Feinregler (Schwellwerte) und interne Verfolgungsregeln, die keine eigene Funktion sind. | 🧪 |
| R21 | **Fehlerhinweise überdecken die Seite nicht mehr** (0.23.1): Der feste Hinweisbereich aus 0.22.0 (Seite rückte nach unten) gefiel dem Inhaber nicht und ist wieder entfernt. Jetzt: Es wird nichts mehr eingeblendet; ein Fehler macht das Wort rot (und das Handy vibriert kurz). Antippen des roten Wortes öffnet ein Pop-up über dem Wort mit Wort (betroffener Buchstabe rot), Fehlerart(en) und Erklärung; nochmals antippen (oder daneben tippen) schließt es. Immer höchstens ein Pop-up offen, Fehlermarkierungen unbegrenzt. Mehrere Fehler am selben Wort (z. B. Gedächtnis- und Aussprachefehler) stehen zusammen im Pop-up. (`MistakePopup.kt`, `RecitationPresenter.onWordTapped`, `AyahTrackerPresenter.handleTap`) | 🧪 |
| R22 | **Nur das aktuelle Wort markieren** (0.22.0): Die Markierung der ganzen Aya beim Rezitieren entfällt; markiert wird nur das gerade rezitierte Wort (und Fehler rot). (`RecitationHighlightsPresenterImpl`) | 🧪 |
| R23 | **Fehler-Pop-up: Buchstabe und Madd-Länge** (0.23.2): Der rot markierte Buchstabe war fett gesetzt, das zerlegte das arabische Wort (Buchstaben verbanden sich nicht mehr). Jetzt nur Farbe, mit den Vokalzeichen des Buchstabens. Die Madd-Länge wurde auf ganze Ḥarakāt gerundet („ca. 2 statt 2–6“ bei gemessenen 1,6); jetzt mit einer Nachkommastelle. | ✅ |
| R24 | **Tilawa v6** (npm `@tilawa/core` 3.0.0, Version 0.24.0): komplett neue Engine, nur noch **Lite** (26 MB) plus Pflicht-Prüfer (14 MB), MIT-Lizenz. Damit entfallen in den Einstellungen die Wahl Lite/Full, der Wortprüfer-Schalter (der Prüfer ist jetzt immer an) und „Madd ab Aufnahmebeginn“ (die Madd-Messung von 2.x gibt es nicht mehr; v6 meldet nur „zu kurz“ mit Madd-Art und Soll-Länge, keine gemessene Länge). Beide QuranApp-Patches an Tilawa entfallen: Die Stelle im Wort kommt jetzt aus den Tajwīd-Markierungen der Referenz. Neue Fehlerklassen: langer Vokal, Vokallänge, ظ/ذ, خ/ح, ش/س, anderer Konsonant (bei bisherigen Nutzern automatisch an). Verdopplung/Ghunna am Wortanfang ohne Šadda wird als Idġām über die Wortgrenze erklärt. Vergleich auf den Testaufnahmen (`npm run regress`, 2:19–23 und gekürzter Muttaṣil 2:20) gegenüber 2.5.1: gekürzter Muttaṣil Husary erkannt, Alafasy **nicht mehr** (vorher beide); Fehlalarme 2 je Rezitator auf 98 Wörter (vorher Husary 0, Minshawy 1–2), alle Idġām über die Wortgrenze; Rechenzeit etwas höher (Husary 208 s in 25 s statt 16–19 s auf dem Server). Laut Tilawa-Entwickler: weniger Fehlalarme in langen Rezitationen, mehr gefundene Fehler bei simulierten Handy-Aufnahmen, aber weniger bei echten Lernenden (42/70 statt 58/70). | 🧪 |
| R25 | **Wiederholung einer Stelle zeigt das neue Ergebnis** (0.25.0): Geht die Rezitation zu einer früheren Stelle zurück, werden markierte Fehler dazwischen blass rot („wird gerade wiederholt“). Kommt beim neuen Versuch wieder ein Fehler, wird das Wort wieder kräftig rot (mit Vibration; Pop-up und Historie zeigen „2. Versuch“). Ist die Rezitation 2 Wörter (bzw. die Aya) weiter und 3 s lang kein neuer Fehler gekommen, wird das Wort grün („beim 2. Versuch richtig“). Tilawa selbst meldet richtige Wiederholungen nicht; das leitet die App ab. (`TilawaRecitationState.startRetry/onProgress`) | 🧪 |
| R26 | **Zurückspringen erzeugt keine Fehler an der verlassenen Stelle** (0.25.0): Mit Aussprache-Modus bewertete v6 das abgebrochene Wort (und manchmal das Wort des Neueinsatzes) als falsch ausgesprochen; nachgestellt mit zusammengeschnittenen Aufnahmen. Diese Hinweise kommen erst nach dem Rücksprung an; die Brücke verwirft Hinweise zum abgebrochenen Wort, dem Wort danach und dem Wort des Neueinsatzes, die bis 2 s nach dem Sprung eintreffen. Schon vorher gemeldete Fehler bleiben (das kann der Grund für das Zurückgehen sein). Geprüft in `npm run regress`. | 🧪 |
| R27 | **Lese-Verlauf im Korrekturmodus** (0.26.0): Während der Aufnahme werden schon gelesene Stellen dezent eingefärbt (ganze Ayat in einem Stück, die angefangene Aya bis zum aktuellen Wort). Fehlerhafte oder ausgelassene Wörter bleiben rot, bei Wiederholung richtig nachgeholte grün (R25). Anhalten der Aufnahme (Mikrofon) entfernt den Verlauf; rote und grüne Markierungen bleiben. Sie bleiben jetzt auch nach dem Beenden der Sitzung stehen, bis eine neue beginnt (vorher wurden sie dabei gelöscht). | 🧪 |
| R28 | **Tilawa 3.1.0** (0.28.0, gleiche v6-Modelle): weniger falsche Aussprache-Hinweise (Ghunna/Šadda/Madd nur, wenn das Wort selbst gehört wurde; keine Verdopplung durch Verbindung nach einem Halt), bessere Erkennung übersprungener Stellen nach Neustart, Wort durch früheres Wort der Passage ersetzt wird als falsches Wort gemeldet, و/ف am Wortanfang schneller bestätigt. Regressionstest: Fehlalarme auf 2:19–23 von 2/2 auf 0/0 (die Idġām-Fehlalarme sind weg), Rechenzeit 208 s Husary in 13 s statt 22–25 s; gekürzter Muttaṣil Husary weiterhin erkannt, Alafasy weiterhin nicht. Rücksprung-Testfall korrigiert (kürzte den Madd vorher nur auf noch korrekte Länge). | 🧪 |
| R29 | **Fehler anhören** (0.29.0): Während der Rezitation wird durchgehend mitgeschnitten (16 kHz mono, nur im App-Cache auf dem Gerät, beim Start der nächsten Sitzung überschrieben). Zu jedem Fehler gibt es im Pop-up und in der Fehlerhistorie „▶ Anhören“: ein Ausschnitt von etwa 4 s vor dem Wort bis 1,5 s nach der Meldung (mindestens 5 s; bei Auslassungen ab dem letzten davor gelesenen Wort). So lässt sich prüfen, ob es ein Erkennungs- oder ein Rezitationsfehler war. Abspielen hält eine laufende Aufnahme an (sonst hört die Erkennung den Lautsprecher). In der Fehlerhistorie auch nach dem Beenden der Sitzung abspielbar. | 🧪 |
| R30 | **Tilawa 3.2.0** (0.30.0, gleiche v6-Modelle): Wer im Korrekturmodus in eine andere Sure rutscht oder mehr als ein Wort überspringt, dessen Markierung wartet an der verlassenen Stelle, bis die Rezitation dorthin zurückkommt; Ausgelassenes wird weiter gemeldet. Rückkehr wird schneller erkannt, Audio-Vorverarbeitung etwa halb so aufwendig (laut Entwickler). Die Brücke wertet das Warten nicht als Rücksprung (sonst würden Hinweise verworfen und Fehler fälschlich als wiederholt gelten). Regressionstest sonst wie 3.1.0; gekürzter Muttaṣil Alafasy weiterhin nicht erkannt. | 🧪 |
| R7 | Vokalprüfung (Ḥaraka) zurückholen, sobald Tilawa sie wieder unterstützt. Seit 0.14.0 über den Aussprache-Modus von Tilawa 2.4.0 (siehe R13). | 🧪 |

**Umsetzung R6:** Die Brücke (`recitation-web/src/engine.ts`) übersetzt die neuen Tilawa-Ereignisse in die
bisherigen Nachrichten der App. Die Android-Seite bleibt dadurch fast unverändert.
- Korrekturmodus: `startMemorization` (Passage ab Start-Aya bis Surenende).
- Nur Mitlesen und „Stelle finden“: `startFreeRecitation`.
- Fehler gelten als bestätigt, sobald das nächste Wort beginnt.
- Fehler vor der ersten sicher erkannten Stelle werden verworfen. Damit gilt auch K3 (Fortsetzen nach Pause).
- `npm run smoke` prüft das alles im CI mit echtem Modell und echter Rezitation.

## Korrekturmodus (Fehlererkennung)

| # | Wunsch | Status |
|---|--------|--------|
| K1 | Fehler rot markieren; Hinweis nennt Aya, Wortposition und den Wortlaut. | ✅ |
| K2 | Strenge Prüfung: nicht gehörte Wörter einer Aya als „Wort ausgelassen“ melden. | ✅ |
| K3 | **Nach Pause frisch erkennen:** Beim Fortsetzen nicht blind die zuletzt erkannte Aya erwarten. Die Stelle wird neu gesucht (die letzte Aya ist nur ein Hinweis); kein Fehler, nur weil man schon in der nächsten Aya weiterliest. | 🧪 |
| K6 | **Einleitung nicht als Quranstelle nehmen:** Aʿūḏu billāhi mina š-šayṭāni r-raǧīm und die Basmala vor der Rezitation dürfen weder im Korrekturmodus noch bei „Stelle finden“ als gesuchte Stelle gelten. (Vorher wurde aʿūḏu billāh als 2:67 erkannt.) | 🧪 |
| K4 | **Sichtbar machen, wenn die Auswertung hinterherhängt:** Wenn die Erkennung nicht mitkommt, muss das klar angezeigt werden (Text + Animation), statt still auf einem Wort zu verharren und später viele Wörter weiterzuspringen. | 🧪 |
| K5 | **Automatisch umblättern** am Ende der letzten Aya einer Seite – nicht erst, wenn die nächste Aya erkannt ist. | 🧪 |

**Umsetzung K3:** Seit Tilawa 1.x (R6) gilt: Fehler vor der ersten sicher erkannten Stelle einer Sitzung
werden verworfen. Wer nach einer Pause schon in der nächsten Aya weiterliest, bekommt also keinen
Fehler für die Wörter davor.

**Umsetzung K4:** Die Brücke meldet, wie viele Sekunden Audio noch nicht ausgewertet sind
(`{type:"backlog"}`). Ab ~1 s Rückstand wird der Status in der Rezitationsleiste rot, mit laufendem
Balken und „Wertet aus … (n s im Rückstand)“.
Die frühere Warnung „Kommt nicht mit – seit n s kein Wort erkannt“ ist **entfernt**. Sie sprang auch
bei Stille bzw. Hintergrundgeräuschen an, und mit Tilawa 1.x ist sie laut Inhaber nicht mehr nötig.

**Umsetzung K6** (`recitation-web/src/engine.ts`):
- *Stelle finden / nur Mitlesen:* Eine neue Stelle zählt erst, wenn die Rezitation dort sicher
  2 Wörter fortlaufend weitergeht. Danach gilt sie rückwirkend ab ihrem Beginn. Einleitungen gehen
  nie in 2:67 bzw. 1:1 weiter und werden so nie bestätigt.
- *Korrekturmodus:* Es zählen nur Stellen innerhalb der Passage.
- Während der Einleitung wird auch nichts *vermutet*: Treffer in Ayat, die dieselben Wörter
  enthalten (2:67, 11:47, 19:18, 16:98 … bzw. 1:1, 27:30), erscheinen nicht als „Vermutlich: …“.
  Der Dialog „Stelle finden“ zeigt stattdessen „Aʿūḏu / Basmala erkannt – rezitiere weiter …“.
- Getestet mit echter Rezitation (aʿūḏu + Basmala + Yā-Sīn, Basmala + Al-Baqara) in `npm run smoke`.
- Bekannte Grenze: Einzelbuchstaben-Ayat wie 36:1 „Yā-Sīn“ oder 2:1 „Alif-Lām-Mīm“ erkennt Tilawa
  allein nicht. Die Stelle wird dann ab der folgenden Aya erkannt.

**Umsetzung K5:** Erreicht `word_progress` das letzte Wort einer Aya und liegt die nächste Aya auf
einer anderen Seite, wird sofort zu dieser Seite geblättert.
Offen bleibt: Ayat, die selbst über einen Seitenumbruch gehen, blättern erst mit der nächsten Aya.

## „Stelle per Rezitation finden“ (Übersichtsseite)

| # | Wunsch | Status |
|---|--------|--------|
| F1 | Mikrofon-Knopf in der Suren-Liste: rezitierte Stelle erkennen und dorthin springen. | ✅ |
| F3 | **Nach „Stelle finden“ direkt weitermachen:** Nach dem Sprung zur gefundenen Stelle startet sofort der Rezitationsmodus (mit Korrektur) ab dieser Aya und verfolgt Wort für Wort weiter. | 🧪 |
| F2 | **Sichtbares Feedback im Dialog:** Es muss klar sein, wann er bereit ist zuzuhören, wann er Sprache aufnimmt und wann er sie verarbeitet. Gelöst mit einem animierten Mikrofon: grau = lädt, Pulsieren = bereit, Ringe nach Lautstärke = hört zu, drehender Bogen + Balken = wertet aus, grünes Häkchen = gefunden. Dazu Statustext und die vermutete Stelle. | 🧪 |

## Fortschritts-Tracker (Laufende Rezitationen)

| # | Wunsch | Status |
|---|--------|--------|
| L1 | Eine Sure (z. B. Al-Kahf) entspannt in mehreren Etappen lesen: Stelle markieren, beim nächsten Öffnen der App sofort dorthin. | 🧪 |
| L2 | **Benannte Tracker:** Beim Markieren fragt die App, in welchem Tracker gemerkt wird. Anfangs gibt es nur „Standard“, über „＋“ lassen sich neue anlegen (z. B. „Suratul Kahf“, „Runde mit Freunden“, „Private Khatma“). | 🧪 |
| L3 | **Geltungsbereich je Tracker:** ganzer Koran oder nur bestimmte Suren. Ein Tracker für bestimmte Suren erscheint beim Markieren nur in diesen Suren (z. B. ein „Suratul Kahf“-Tracker nicht in Al-Baqara). | 🧪 |
| L4 | **Startseite kompakt:** Statt einer Karte je Tracker nur eine Zeile „Tracker“ (Anzahl, zuletzt benutzte Stelle); Antippen öffnet ein Pop-up mit allen Trackern (antippen = zur Stelle springen, „⋮“ = Menü). | 🧪 |
| L5 | **Auf Anfang der Sure setzen:** Bei Trackern mit Suren-Bereich setzt ein Menüpunkt die Stelle mit einem Druck auf Aya 1 der (ersten) Sure im Bereich. | 🧪 |
| L6 | **Seitenzahl im Dialog „Fortschritt merken in …“** (0.18.1): unter jedem Tracker steht neben Sure und Aya auch die Seite (z. B. „Fāṭir, Aya 39 · Seite 439“). | 🧪 |

**Umsetzung (Stand 0.5.0):**
- *Markieren:* Im Leser lange auf eine Aya tippen, in der Aya-Leiste das Fähnchen wählen. Der Dialog „Fortschritt merken in …“
  zeigt die Tracker, die für die Sure der gedrückten Aya gelten (unter dem Namen klein die gemerkte Stelle), dazu „＋ Neuer Tracker“.
- *Anlegen / Bearbeiten (ein Dialog):* Namensfeld, direkt darunter „Ganzer Koran“ / „Nur bestimmte Suren“ und die Liste aller
  114 Suren zum Ankreuzen. Die Liste ist nur bei „Nur bestimmte Suren“ bedienbar, sonst ausgegraut. Beim Umschalten wird die
  aktuelle Sure vorgewählt. OK geht nur mit Namen. „Standard“ gilt immer für den ganzen Koran (Bereich nicht änderbar).
- *Startseite (seit 0.11.0):* eine Zeile „Tracker“ mit Anzahl und zuletzt benutzter Stelle. Antippen öffnet ein Pop-up mit allen
  Trackern (mit Stelle zuerst, z. B. „Runde mit Freunden – Al-Baqara, Aya 142 · Seite 22 · vor 3 Tagen“). Antippen springt zur Aya
  (hervorgehoben). „⋮“: **Bearbeiten** (Name, Geltungsbereich), **Auf Anfang der Sure setzen** (nur mit Suren-Bereich) und
  **Tracker löschen** (nicht bei „Standard“).
- *Runden:* Bei Trackern mit Suren-Bereich schließt das Markieren der letzten Aya der letzten Sure im Bereich die Runde ab
  (zählt mit, „bisher n× abgeschlossen“). „Runde abschließen“ und „Stelle zurücksetzen“ im Menü wurden auf Wunsch entfernt (0.5.0).
- *Übernahme aus 0.2.0:* Die damals je Sure gemerkten Rezitationen werden einmalig zu Trackern mit dem Namen der Sure
  und dieser Sure als Geltungsbereich.
- *Speicherung:* lokal (SharedPreferences `quranapp_reading_progress`, Schlüssel `trackers`, JSON).
- *Code:* `app/.../quranapp/ReadingProgressStore.kt`, `ReadingProgressDialogs.kt`, `ReadingProgressHomeSection.kt`;
  Menüpunkt `cab_mark_progress` in `common/toolbar`.
- *Idee für später:* Im Rezitationsmodus beim Pausieren die erkannte Stelle automatisch in einem Tracker merken.
