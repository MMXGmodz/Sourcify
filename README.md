<p align="center">
  <img src="assets/readme/sourcify-logo.png" alt="Sourcify Logo" width="136">
</p>

<h1 align="center">Sourcify</h1>

<p align="center">
  <strong>Dein Sound. Dein Moment.</strong><br>
  Musikplayer für Android, Android TV und Windows mit Canvas-Videos, Lyrics und Offline-Musik.
</p>

<p align="center">
  <a href="#einblicke">Einblicke</a> ·
  <a href="#download">Download</a> ·
  <a href="#alle-funktionen">Alle Funktionen</a> ·
  <a href="#canvas">Canvas</a> ·
  <a href="#lyrics">Lyrics</a> ·
  <a href="#playlists-importieren">Playlist-Import</a> ·
  <a href="#projektstand">Projektstand</a> ·
  <a href="#dokumentation">Dokumentation</a>
</p>

---

## Einblicke

<p align="center">
  <img src="assets/readme/windows-start.jpg" alt="Startseite von Sourcify für Windows mit zuletzt gehörten Songs und Canvas" width="820">
</p>

<p align="center">
  <img src="assets/readme/windows-vollbild.jpg" alt="Vollbild-Player von Sourcify für Windows mit Cover und Dynamic progressbar" width="820">
</p>

<p align="center"><sub>Oberfläche der Windows-Version 1.3.3, aufgenommen mit erfundenen Beispielsongs.</sub></p>

## Funktionen

- **Player:** Canvas-Videos, Musikvideos, Dynamic progressbar und Farben passend zum Cover.
- **Lyrics:** Mitlaufende Songtexte, Vollbild, Übersetzung und Teilen als Bild.
- **Offline:** Downloads mit Cover, Songinfos und Lyrics sowie eigene FLAC- und WAV-Dateien.
- **Entdecken:** Künstlerseiten, Neuerscheinungen, Konzerte und Empfehlungen.

## Download

| Plattform | Version | Download |
| --- | --- | --- |
| **Android** | 13.8.27, Vorabversion | [Sourcify.apk](https://github.com/MMXGmodz/Sourcify/releases/tag/v13.8.27-preview.1) |
| **Android TV / Google TV** | 13.7.2, Vorschau | [Sourcify-TV.apk](https://github.com/MMXGmodz/Sourcify/releases/tag/android-tv-v13.7.2-preview.1) |
| **Windows 10/11 (x64)** | 1.3.3 | [Installer oder ZIP](https://github.com/MMXGmodz/Sourcify/releases/tag/windows-v1.3.3) |

### Auf Android installieren

1. **Sourcify.apk** herunterladen. Benötigt wird Android 8.0 oder neuer.
2. Die Datei öffnen und bei Bedarf die Installation aus dieser Quelle erlauben.
3. Spätere Updates findest du im Profilmenü unter **Check for updates**.

> [!IMPORTANT]
> **Du nutzt noch 13.8.12 oder älter?** Ab 13.8.13 gilt ein neuer Signaturschlüssel, deshalb ist einmalig eine Neuinstallation nötig. Exportiere vorher deine App-Daten über die Sicherungsfunktion und bewahre die Sicherung außerhalb der App auf. Beim Deinstallieren können lokale Daten und Downloads verloren gehen.

Der Windows-Installer ist nicht digital signiert, Windows kann deshalb eine SmartScreen-Rückfrage anzeigen.

## Alle Funktionen

Die Liste beschreibt die **Android-App**. Android TV und Windows haben eigene Oberflächen und enthalten nur einen Teil davon.

### Player

- **Dynamic progressbar:** Fortschrittsbalken mit Wellen, die auf die Musik reagieren und die Coverfarbe übernehmen.
- **Musikvideo:** Zwischen Song und Video wechseln, mit Qualitätswahl, Vollbild und Bild im Bild.
- **Querformat:** Eigene Ansicht mit Künstlerbild, eigenem Bild oder Video als Hintergrund.
- **Warteschlange:** Manuell hinzugefügte Songs laufen zuerst, auch bei Shuffle.
- **Connect:** Zeigt die aktive Audioausgabe und verfügbare Geräte, mit eigenen Namen, Symbolen und Farben.
- **Schlaftimer, Crossfade und Equalizer:** Im Player und in den Einstellungen.

### Bibliothek und Playlists

- **Playlists:** Anpinnen, eigenes Cover, eigener Coverstil und eigene Hauptfarbe.
- **Import und Export:** Playlists aus anderen Diensten übernehmen oder als ZIP sichern; [Details unten](#playlists-importieren).
- **Song bearbeiten:** Titel lokal umbenennen, ohne die Quelle zu verändern.
- **Eigene Dateien:** FLAC, WAV, MP3, AAC und Ogg/Opus importieren und offline hören; [Anleitung](docs/AUDIO.md).

### Entdecken

- **Suche:** Kategorien, Genres, Stimmungen und Playlists zum Stöbern.
- **Künstlerseiten:** Top-Songs, neue Veröffentlichungen, deine Favoriten und kommende Konzerte.
- **Empfehlungen:** Passende Künstler und Songs zur Auswahl, ohne die laufende Wiedergabe zu ändern.
- **Songinfos und Credits:** Mitwirkende aus YouTube Music, ergänzt durch MusicBrainz.
- **Statistik und Hörverlauf:** Gehörte Minuten, Top-Künstler und Top-Songs.

### Daten und Speicher

- **Datensparmodus:** Schont das mobile Datenvolumen und ist standardmäßig an.
- **Medienqualität:** Getrennte Einstellungen für WLAN, Mobilfunk und Downloads.
- **Offline-Daten ergänzen:** Lädt fehlende Cover, Lyrics und Songinfos auf Wunsch automatisch im WLAN nach.
- **Downloadordner:** Eigener Ordner oder automatische Auswahl.

### Gemeinsam und unterwegs

- **Listen Together:** Raum erstellen, Code teilen und mit Freunden hören.
- **Song und Lyrics teilen:** Karte mit Cover und eigener Farbe als Bild.
- **Widgets und Android Auto:** Steuerung vom Startbildschirm und im Auto.

## Genauer erklärt

### Canvas

**Menü:** `Einstellungen → Canvas`

- Kurze, stumme Videoschleifen laufen hinter dem Player. Ein Tipp auf das Video öffnet das Vollbild.
- Wähle ein Video aus der Suche oder aus deinem Gerätespeicher und schneide einen Ausschnitt von bis zu acht Sekunden zu.
- Helligkeit, Zoom und Qualität sind einstellbar, und Canvas lässt sich für jeden Song einzeln abschalten.
- Online-Videos laden standardmäßig nur im WLAN oder LAN. Das lässt sich umstellen.
- Sourcify lädt keine offiziellen Spotify-Canvas-Dateien.

### Lyrics

- Die aktuelle Zeile läuft unter dem Cover oder im Vollbild mit. Ein Tipp auf eine Zeile springt an diese Stelle.
- Passt der Text nicht, suche einen anderen, bearbeite ihn oder blende ihn für den Song aus.
- Die Übersetzung braucht einen eigenen Zugang zu einem Übersetzungsdienst wie DeepL oder OpenRouter.
- Bis zu fünf Zeilen lassen sich als Bild teilen.

### Playlists importieren

**Menü:** `Bibliothek → + → Playlist importieren`

- **Spotify:** Mit eigener Spotify-Client-ID verbinden und den Playlist-Link einfügen. Spotify bestimmt, auf welche Playlists du zugreifen darfst.
- **Deezer und YouTube:** Öffentlichen Playlist-Link einfügen.
- **Apple Music und andere:** Als CSV- oder M3U-Datei importieren.
- Du prüfst die Treffer vor dem Speichern. Pro Import sind bis zu 200 Songs möglich.

## Projektstand

Sourcify ist in aktiver Entwicklung. Die Android-Versionen sind **Vorabversionen**: Builds und automatisierte Tests laufen, ein vollständiger Test auf echten Geräten steht noch aus. Einen gemeinsamen Sourcify-Account mit Cloud-Sync zwischen den Plattformen gibt es noch nicht.

Songs, Streams und Empfehlungen kommen von YouTube Music und hängen davon ab, was dort verfügbar ist.

## Selbst bauen

Mit JDK 21 und Android SDK 37:

```bash
chmod +x gradlew
./gradlew --no-configuration-cache :app:assembleFossDebug :app:testFossDebugUnitTest
```

Selbst gebaute Apps haben eine andere Paketkennung und werden neben der veröffentlichten App installiert. Mehr dazu unter [Android bauen](docs/ANDROID.md).

<details>
<summary><strong>Projektstruktur</strong></summary>

```text
app/                 Android- und Android-TV-App, Player, Datenbank und Tests
innertube/           Anbindung an YouTube Music
platforms/windows/   Windows-App
docs/                Anleitungen, Release-Ablauf und Projektstatus
assets/              Logo, Bilder und weitere Projektressourcen
fastlane/            Übernommene Android-Metadaten
.github/workflows/   Automatische Builds, Tests und Releases
```

</details>

## Dokumentation

- [Android bauen und testen](docs/ANDROID.md)
- [Android TV: Bedienung und Grenzen](docs/ANDROID-TV.md)
- [Windows-Anleitung](docs/WINDOWS.md) (Stand 1.2.0)
- [Audioquellen und eigene Dateien](docs/AUDIO.md)
- [Release-Ablauf](docs/RELEASES.md)
- [Projektstatus](docs/PROJECT_STATUS.md) (Stand Oktober 2026)
- [Changelog](changelog.md), neuere Änderungen stehen in den [Releases](https://github.com/MMXGmodz/Sourcify/releases)

## Herkunft und Lizenz

Sourcify baut auf [Metrolist](https://github.com/MetrolistGroup/Metrolist) auf und steht unter der GPL-3.0. Alle Urheber- und Lizenzhinweise bleiben erhalten, siehe [LICENSE](LICENSE) und [NOTICE](NOTICE). Sourcify ist unabhängig und keine offizielle Veröffentlichung von Metrolist, Spotify, Apple oder Google.
