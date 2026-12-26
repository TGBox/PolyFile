# PolyFile

An Android App to read many different document file types.

## Übersicht & Konfiguration

- **Application-ID / Package:** `com.example.polyfile`
- **Architektur:** `navigation_mvvm` (MVVM + `StateFlow`)
- **Min SDK:** API 26 | **Target / Compile SDK:** API 35
- **Dependency Injection:** `hilt`
- **Lokale Datenbank (Room):** Deaktiviert
- **Networking (Retrofit + Serialization):** Deaktiviert
- **Tests:** Unit- & Compose UI-Tests
- **Autor:** Daniel Rösch (daniel.roesch91@gmail.com)
## Projektstruktur

```text
PolyFile/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/polyfile/
│       │   │   ├── MainActivity.kt
│       │   │   ├── data/repository/SampleRepository.kt
│       │   │   ├── di/AppModule.kt
│       │   │   └── ui/ (MainViewModel, MainUiState, screens/, theme/, navigation/)
│       │   └── res/
│       ├── test/java/com/example/polyfile/MainViewModelTest.kt
│       └── androidTest/java/com/example/polyfile/MainScreenTest.kt
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
├── build.gradle.kts
└── settings.gradle.kts
```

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
