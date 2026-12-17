# MineChess 0.2.0 — Paper 26.3 / Java 25

Schach in Minecraft: ein 3D-Brett auf einer **Plattform hoch in der Luft** (per Config auch auf dem Boden),
Figuren aus gedrehten Profilen, Zug- und Schlag-Animationen und eine Oberfläche direkt **in der Welt**
statt im Inventar. Gegen Mitspieler oder gegen den eingebauten Computergegner. Stockfish ist **nicht nötig**,
aber optional möglich.

## Installation
Die fertige `.jar` liegt nach jedem Build auf GitHub:

- unter **Actions → letzter Lauf → Artefakt „MineChess-jar“**, oder
- im Branch **`build-output`** (Datei `minechess-0.2.0-SNAPSHOT.jar`).

In den Ordner `plugins/` kopieren und Paper (26.3, Java 25) neu starten.
Selbst bauen: JDK 25 und Maven 3.9+, dann `mvn clean package`.

## Befehle
| Befehl | Wirkung |
| --- | --- |
| `/chess` / `/chess menu` | Menü im Chat mit anklickbaren Knöpfen (neue Partie, offene Partien, Zuschauen) |
| `/chess create [white\|black]` | Brett aufstellen (in der Arena oder vor dir) und auf einen Gegner warten |
| `/chess invite <Spieler>` | Spieler einladen (stellt bei Bedarf ein Brett auf) |
| `/chess accept` | Einladung annehmen |
| `/chess join <ID>` | Offener Partie beitreten |
| `/chess bot [0-20] [white\|black]` | Gegen den Computer spielen (Stufe 0 schwach, 20 stark) |
| `/chess watch <ID>` | Einer Arena-Partie zuschauen |
| `/chess back` | Von der Plattform zurück an den alten Ort |
| `/chess draw` | Remis anbieten oder annehmen |
| `/chess leave` / `resign` | Aufgeben bzw. wartendes Brett entfernen |
| `/chess info` | Eigene Züge, Chess.com-Konto, offene Partien |
| `/chess connect [Name]` / `disconnect` | Chess.com-Konto verknüpfen bzw. lösen |
| `/chess engine` | Computergegner testen (Admin) |
| `/chess selftest` | Spielt vier Testpartien auf vier Plattformen und prüft Welt, Notation und Aufräumen (Admin) |
| `/chess remove <ID>` | Brett entfernen (Admin) |

## Himmels-Arena
Jedes Brett steht auf einer eigenen Plattform (Standard: Höhe 250 über dem Weltspawn, 40 Blöcke Abstand).
Wer ein Brett erstellt oder beitritt, wird nach oben gebracht, Weiß und Schwarz stehen auf je einem Podest
an den Brettenden und schauen schräg von oben auf das Brett. Zuschauer kommen mit `/chess watch <ID>` an die
Seite. Danach bringt „⌂ Zurück“ (oder `/chess back`, oder das Ende der Partie) alle an den alten Ort zurück;
der Ort wird in `plugins/MineChess/returns.yml` gemerkt und auch nach Neustarts oder Abmelden benutzt.
Die Plattform ist geschützt (kein Abbauen, Bauen, Sprengen), Fallschaden gibt es dort nicht, es spawnen keine
Monster. Mit `arena.enabled: false` steht das Brett wie früher auf dem Boden vor dir.

## Ziehen und Oberfläche
Eigene Figur anklicken (sie hebt sich und leuchtet, Ziele werden grün markiert, Schlagfelder rot), dann das
Zielfeld. **Rechtsklick** in der Nähe, **Linksklick** auch aus der Entfernung. Alles Weitere ist in der Welt:

- **Namenstafeln** an beiden Brettenden mit Uhr und den geschlagenen Figuren samt Materialvorteil.
- **Statustafel** (wer ist am Zug, Schach, Ergebnis) und **Zugliste** in Standardnotation neben dem Brett.
- **Knöpfe** zum Anklicken: Beitreten, Abbrechen, Remis, Aufgeben (zweimal klicken zur Sicherheit),
  Brett schließen, Zurück.
- **Bauernumwandlung:** vier schwebende Figuren über dem Brett, die gewünschte anklicken.
- Letzter Zug (gelb), Schach (rot) und mögliche Züge sind direkt auf dem Brett markiert.

## Animationen
Figuren werden angehoben, gleiten zum Ziel und setzen mit Geräusch und Staub auf; der Springer springt.
Beim Schlagen holt die Figur aus, trifft (Funken, Schlaggeräusch), die geschlagene Figur kippt weg und
zerspringt, dann rückt die schlagende nach. Auch Rochade, en passant, Umwandlung (Aufleuchten), Schach
(Glocke) und Matt (der König kippt um) sind animiert. Kommt der nächste Zug früher, springt die laufende
Animation zum Ende.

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
- `board.theme`: `classic` (Sandstein/Grün), `wood` oder `slate` – Brett, Rahmen und Plattform.
- `arena.enabled`, `arena.world`, `arena.height`, `arena.use-spawn` / `center-x` / `center-z`, `arena.spacing`:
  Himmels-Arena (Höhe wird auf das beschränkt, was die Welt erlaubt).
- `pieces.detail`: `low` (ca. 350 Anzeigeteile je Brett), `medium` (ca. 900, Standard) oder `high` (ca. 1400).
  Bei schwachen Rechnern oder vielen gleichzeitigen Brettern `low` nehmen.
- `animations.enabled`, `animations.speed`: Animationen an/aus und Tempo (2.0 = doppelt so schnell).
- `effects.sounds`: Geräusche der Animationen.
- `hud.enabled`: Tafeln und Knöpfe in der Welt.

Änderungen wirken nach einem Neustart sicher.

## Speicherung
Laufende Partien stehen in `plugins/MineChess/games.yml` (Bretter am Boden samt den Blöcken darunter),
die Rückkehrorte in `returns.yml`. Die Dateien nicht löschen, solange Bretter stehen. Vor dem Deinstallieren des Plugins alle Bretter beenden
oder mit `/chess remove` entfernen.

## Geprüft
Bei jedem Push baut GitHub das Plugin gegen die echte Paper-API, führt 54 Tests aus (Regeln, Matt, Patt,
Wiederholung, Umwandlung, Zugnotation, Plattform-Geometrie, Figurenmodelle, Speicherstand, KI, Uhr,
Chess.com-Auswertung) und startet einen echten Paper-26.3-Server mit dem Plugin. Dort spielt
`/chess selftest` vier Partien gleichzeitig auf vier Plattformen (Schnellpartie mit Umwandlung, langsame Partie mit
Rochade und en passant, Narrenmatt, Partie gegen den Computer) und prüft Plattformen, Figuren, Klickflächen,
Oberfläche, Notation und restloses Aufräumen.
Nicht automatisch prüfbar (nur im Spiel): wie Figuren, Animationen und Tafeln tatsächlich aussehen, und
Mausklicks echter Spieler.
