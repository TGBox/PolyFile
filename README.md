# PolyFile

Einfacher, werbefreier Dokumentenleser für Android. Die App zeigt Dateien nur an und verändert sie nicht. Sie hat keine Internet-Berechtigung, Dokumente verlassen das Gerät also nicht.

## Unterstützte Formate

| Art | Formate | Darstellung |
|---|---|---|
| PDF | pdf | Originalseiten mit Zoom |
| Textdokumente | docx, odt, rtf | Fließtext mit Überschriften, Listen, Tabellen und Bildern, ohne Seitenlayout |
| Tabellen | xlsx, ods, csv, tsv | Raster mit Tabellenblättern und Suche |
| Präsentationen | pptx, odp | Text, Tabellen und Bilder je Folie, ohne Folienlayout |
| E-Books | epub (ohne Kopierschutz) | Fließtext |
| Text und Code | txt, log, xml, yaml, Quellcode | Text mit Suche |
| Strukturiert | md, json, html | formatiert |
| Bilder | png, jpg, gif, webp, bmp, svg | mit Zoom |

Das Hilfe-Symbol auf der Startseite öffnet eine durchsuchbare Liste aller Dateiendungen.

Nicht unterstützt: HEIC-Fotos, doc, xls und ppt (Office 97–2003), passwortgeschützte Dateien sowie die Textsuche in PDFs.

## Übersicht & Konfiguration

- **Application-ID / Package:** `com.example.polyfile`
- **Architektur:** MVVM + `StateFlow`, eine Activity, zwei Ansichten (Start und Dokument)
- **Min SDK:** API 26 | **Target / Compile SDK:** API 35
- **Dependency Injection:** `hilt`
- **Lokale Datenbank (Room):** Deaktiviert
- **Networking (Retrofit + Serialization):** Deaktiviert
- **Tests:** Unit- & Compose UI-Tests
- **Autor:** Daniel Rösch (daniel.roesch91@gmail.com)

## Projektstruktur

```text
app/src/main/java/com/example/polyfile/
├── data/document/          Formaterkennung und Anzeigemodell
│   └── parser/             ein Parser je Format, ohne Android-Abhängigkeiten
├── data/repository/        Dateizugriff und zuletzt geöffnete Dateien
├── di/                     Hilt-Modul
└── ui/
    ├── help/               Hilfe mit unterstützten Dateitypen
    ├── screens/            Start- und Dokumentansicht
    └── viewer/             Anzeige für PDF, Tabellen und Webseiten (WebView)
```

Ein neues Format braucht einen Eintrag in `DocumentFormat`, einen Parser und einen Zweig in `DocumentParser`.

## Releases

Sobald die Tests auf `main` grün sind, veröffentlicht der Workflow `Release` die App als signierte APK, wenn es zu ihrer `versionName` noch kein Release gibt.

Dafür braucht es einmalig einen Signaturschlüssel. Dieser Befehl legt ihn an und hinterlegt ihn als GitHub-Secret:

```powershell
powershell -ExecutionPolicy Bypass -File tools\create_signing_key.ps1
```

Schlüsseldatei und Passwort gehören in ein Backup. Ohne sie lassen sich keine Updates für bereits installierte Versionen mehr erstellen.

## UI-Tests mit echten Dokumenten

`tools/create_samples.py` erzeugt Beispieldokumente mit den üblichen Office-Bibliotheken. Ohne sie werden die Tests übersprungen. GitHub Actions führt sie bei jedem Push im Emulator aus und legt Screenshots im Artefakt `emulator-results` ab.

## Erste Schritte

1. **Android Studio öffnen:** Öffne das Projektverzeichnis in Android Studio. Android Studio führt automatisch den Gradle Sync durch und lädt fehlende SDKs/Abhängigkeiten.
2. **Gradle Wrapper erzeugen (optional für CLI-Builds):**

   ```bash
   gradle wrapper --gradle-version 8.11.1
   ```

3. **Wichtige Gradle-Befehle:**

   ```bash
   # Debug-APK bauen
   ./gradlew assembleDebug

   # Unit-Tests ausführen
   ./gradlew testDebugUnitTest

   # Android Lint prüfen
   ./gradlew lintDebug

   # Auf verbundenem Gerät oder Emulator installieren
   ./gradlew installDebug
   ```

   *(Ohne erzeugten Wrapper kann direkt `gradle <task>` verwendet werden, sofern Gradle im `PATH` liegt.)*
