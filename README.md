# MineChess 0.2.0 — Paper 26.3 / Java 25

Schach in Minecraft: 3D-Brett in der Welt oder Inventar-Ansicht, gegen Mitspieler oder gegen den
eingebauten Computergegner. Stockfish ist **nicht nötig**, aber optional möglich.

## Installation
Die fertige `.jar` liegt nach jedem Build auf GitHub:

- unter **Actions → letzter Lauf → Artefakt „MineChess-jar“**, oder
- im Branch **`build-output`** (Datei `minechess-0.2.0-SNAPSHOT.jar`).

In den Ordner `plugins/` kopieren und Paper (26.3, Java 25) neu starten.
Selbst bauen: JDK 25 und Maven 3.9+, dann `mvn clean package`.

## Befehle
| Befehl | Wirkung |
| --- | --- |
| `/chess create [white\|black]` | Brett vor dir aufstellen und auf einen Gegner warten |
| `/chess invite <Spieler>` | Spieler einladen (stellt bei Bedarf ein Brett auf) |
| `/chess accept` | Einladung annehmen |
| `/chess join <ID>` | Offener Partie beitreten |
| `/chess bot [0-20] [white\|black]` | Gegen den Computer spielen (Stufe 0 schwach, 20 stark) |
| `/chess gui` | Inventar-Ansicht öffnen |
| `/chess draw` | Remis anbieten oder annehmen |
| `/chess leave` / `resign` | Aufgeben bzw. wartendes Brett entfernen |
| `/chess info` | Eigene Züge, Chess.com-Konto, offene Partien |
| `/chess connect [Name]` / `disconnect` | Chess.com-Konto verknüpfen bzw. lösen |
| `/chess engine` | Computergegner testen (Admin) |
| `/chess selftest` | Prüft Brett, Züge und Aufräumen mit einer Testpartie am Weltspawn (Admin) |
| `/chess remove <ID>` | Brett entfernen (Admin) |

## Ziehen
Eigene Figur anklicken (Ziele werden grün), dann das Zielfeld. **Rechtsklick** in der Nähe,
**Linksklick** auch aus der Entfernung (bis 20 Blöcke). Bei der Bauernumwandlung öffnet sich eine Auswahl.

## Computergegner
Eingebaut: Alpha-Beta-Suche mit Schlagabtausch-Suche und Stellungsbewertung. Niedrige Stufen suchen
flacher und machen glaubhafte Fehler. Mit `stockfish.enabled: true` und `stockfish.path` wird stattdessen
ein installiertes Stockfish genutzt; startet es nicht, spielt automatisch die eingebaute KI.

## Verbindungsabbruch
Solange ein Mensch offline ist, steht die Uhr. Bleibt in einer Partie zwischen zwei Menschen einer länger
als `game.disconnect-forfeit-seconds` weg, gewinnt der andere. Gegen den Computer wartet die Partie.
Laufende Partien überstehen auch Serverneustarts.

## Chess.com
Chess.com bietet keine Schnittstelle, über die ein Plugin Züge senden oder Partien synchronisieren könnte –
die öffentliche API ist nur lesbar. Umgesetzt ist deshalb die Verknüpfung des Kontos:

1. `/chess connect <Chess.com-Name>` gibt einen Code aus.
2. Den Code bei Chess.com im Profil unter „Standort“ eintragen und speichern.
3. `/chess connect <Chess.com-Name>` noch einmal eingeben – das Konto ist bestätigt, die Wertungen
   (Rapid, Blitz, Bullet, Daily) werden angezeigt.

Der Server braucht dafür Zugriff auf `api.chess.com`. Die Zuordnung steht in `plugins/MineChess/players.yml`.

## Konfiguration (`plugins/MineChess/config.yml`)
- `bot.skill-level`, `bot.move-time-ms`: Standardstärke und Bedenkzeit.
- `stockfish.enabled` / `path`: optionales Stockfish.
- `clock.*`: Bedenkzeit (Standard 10 Minuten + 5 Sekunden) oder ganz aus.
- `game.disconnect-forfeit-seconds`: Frist bei Verbindungsabbruch (0 = nie).
- `board.remove-after-finish-seconds`: wie lange ein beendetes Brett stehen bleibt.

Änderungen wirken nach einem Neustart sicher.

## Speicherung
Laufende Partien stehen in `plugins/MineChess/games.yml`, samt den Blöcken unter jedem Brett.
Die Datei nicht löschen, solange Bretter stehen. Vor dem Deinstallieren des Plugins alle Bretter beenden
oder mit `/chess remove` entfernen.

## Geprüft
Bei jedem Push baut GitHub das Plugin gegen die echte Paper-API, führt 32 Tests aus (Regeln, Matt, Patt,
Wiederholung, Umwandlung, Speicherstand, KI, Uhr, Chess.com-Auswertung) und startet einen echten
Paper-26.3-Server mit dem Plugin, auf dem `/chess selftest` eine Testpartie spielt.
Nicht automatisch geprüft: Mausklicks echter Spieler und die Inventar-Klicks.
