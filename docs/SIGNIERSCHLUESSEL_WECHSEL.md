# Wechsel des Signierschlüssels

Stand: 2026-12-31. Status: vorbereitet, noch nicht umgestellt.

## Problem

`signing/debug.keystore` liegt mit Passwort (`android`) in diesem öffentlichen Repository. Jeder kann damit eine APK
signieren, die Android als Update der installierten App annimmt und die dann alle App-Daten lesen kann. Dafür müsste
die fremde APK aber erst auf dem Handy installiert werden.

Den Keystore nur zu löschen hilft nicht: Er bleibt in der Git-Historie, und die installierte App vertraut ihm weiter.
Erst der Schlüsselwechsel auf dem Handy macht ihn wertlos. Danach muss die Historie nicht umgeschrieben werden.

## Lösung: Rotation (APK Signature Scheme v3, ab Android 9)

Der alte Schlüssel beglaubigt den neuen. Die nächste APK installiert als normales Update, ohne Deinstallation.
Paket-ID und Datenordner bleiben gleich, also auch alle Einstellungen, Lesezeichen und Lesefortschritte.

- `--rotation-min-sdk-version 28` ist nötig, sonst wechselt `apksigner` den Schlüssel erst ab Android 13.
- Der alte Schlüssel bekommt kein Rollback-Recht (Standard). Nach dem Update lehnt Android APKs ab, die nur mit ihm
  signiert sind.

## Was ein Neuinstallieren kosten würde

| Daten | Speicherort | Export in der App |
|---|---|---|
| Lesezeichen, Sammlungen, letzte Seiten | Datenbank | ja |
| Einstellungen | Standard-SharedPreferences | nein |
| Einstellungen je Installation | `com.quran.labs.androidquran.per_installation` | nein, auch nicht im Google-Backup |
| Lesefortschritt (Tracker) | `quranapp_reading_progress` | nein |
| Rezitationserkennung | `quranapp_tilawa_settings` | nein |

Deshalb Rotation statt Neuinstallation.

## Ablauf

1. **Android-Version prüfen:** mindestens Android 9.
2. **Schlüssel anlegen (Inhaber):** `new-keystore.ps1` aus dem Skill `tavu-apps`. Es legt
   `%USERPROFILE%\Keystores\QuranApp.p12` an und trägt die vier Secrets `ANDROID_*` ein. Datei und Passwort
   zusätzlich sichern: Gehen sie verloren, sind keine Updates mehr möglich.
3. **Übergangs-APK pushen:** Schritt „Rotate signing key“ in `release-apk.yml` und Version 0.29.2. Ohne Secrets oder
   ohne wirksame Rotation bricht der Build ab, bevor er das Release ersetzt.
4. **Sichern:** in der App die Lesezeichen exportieren und die Datei außerhalb der App ablegen.
5. **Installieren (Inhaber):** APK über den Release-Link laden und über die alte App installieren.
   **Bei einer Fehlermeldung nicht deinstallieren.** Ein abgelehntes Update lässt App und Daten unverändert.
6. **Prüfen:** Version 0.29.2, Einstellungen, Tracker und Lesezeichen sind da.
7. **Aufräumen, erst nach Schritt 6:**
   - `signing/debug.keystore` und die Signaturwerte in `app/gradle.properties` und `app/build.gradle.kts` entfernen.
   - Im Workflow nur noch mit dem neuen Schlüssel signieren, ohne `rotate` und `--lineage`.
   - Ausnahme „QuranApp“ im Skill `tavu-apps` streichen.
   - Version erhöhen.

Vor Schritt 7 muss die Übergangs-APK installiert sein. Eine nur mit dem neuen Schlüssel signierte APK lässt sich nicht
über die heutige App installieren.

## Notfallweg

Lehnt das Handy die Rotation ab, geht es über `adb`: Mit dem alten Schlüssel eine debugbare APK derselben App bauen, als
Update installieren, den Datenordner mit `run-as` sichern, neu installieren und zurückspielen. Das ist deutlich
riskanter und braucht für jeden Schritt am Handy die ausdrückliche Freigabe des Inhabers.

## Geprüft und offen

- Geprüft mit einer Test-APK, Wegwerf-Schlüsseln und dem echten alten Keystore: Die rotierte APK ist ab API 28 mit dem
  neuen Schlüssel gültig signiert, der alte steht ohne Rollback-Recht in der Kette.
- Geprüft im Android-14-Quellcode (`PackageManagerServiceUtils.verifySignatures`): Übergangs-APK und danach die APK nur
  mit neuem Schlüssel werden als Update angenommen.
- Offen: Installation auf einem Gerät, Lauf im CI mit den echten Secrets.
