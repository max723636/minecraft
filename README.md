# MineChess 0.2.0 — Paper 26.3 / Java 25

Schach in Minecraft: 3D-Brett in der Welt oder Inventar-Ansicht, gegen Mitspieler oder Stockfish.

## Bauen
JDK 25 und Maven 3.9+:

```bash
mvn clean package
```

`target/minechess-0.2.0-SNAPSHOT.jar` nach `plugins/` kopieren und Paper neu starten.

Ohne eigenes JDK: den Projektordner in ein GitHub-Repository hochladen. Unter „Actions“ baut
„Build MineChess“ automatisch, die fertige `.jar` liegt danach als Artefakt „MineChess-jar“ zum Download bereit.

## Befehle
| Befehl | Wirkung |
| --- | --- |
| `/chess create [white\|black]` | Brett vor dir aufstellen und auf einen Gegner warten |
| `/chess invite <Spieler>` | Spieler einladen (stellt bei Bedarf ein Brett auf) |
| `/chess accept` | Einladung annehmen |
| `/chess join <ID>` | Offener Partie beitreten |
| `/chess bot [0-20] [white\|black]` | Gegen Stockfish spielen |
| `/chess gui` | Inventar-Ansicht öffnen |
| `/chess draw` | Remis anbieten oder annehmen |
| `/chess leave` / `resign` | Aufgeben bzw. wartendes Brett entfernen |
| `/chess info` | Eigene Züge und offene Partien |
| `/chess connect` | Hinweis zu Chess.com |
| `/chess stockfish` | Engine testen (Admin) |
| `/chess remove <ID>` | Brett entfernen (Admin) |

## Ziehen
Eigene Figur anklicken (Ziele werden grün), dann das Zielfeld. **Rechtsklick** in der Nähe,
**Linksklick** auch aus der Entfernung (bis 20 Blöcke).

## Konfiguration (`plugins/MineChess/config.yml`)
- `stockfish.enabled` / `path`: Stockfish muss separat auf dem Server installiert sein.
- `stockfish.skill-level`, `move-time-ms`: Spielstärke und Bedenkzeit der Engine.
- `clock.*`: Bedenkzeit (Standard 10 Minuten + 5 Sekunden) oder ganz aus.
- `board.remove-after-finish-seconds`: wie lange ein beendetes Brett stehen bleibt.

Änderungen wirken nach einem Neustart sicher.

## Speicherung
Laufende Partien stehen in `plugins/MineChess/games.yml`, samt den Blöcken unter jedem Brett.
Sie überleben Neustarts. Die Datei nicht löschen, solange Bretter stehen.
Vor dem Deinstallieren des Plugins alle Bretter beenden oder mit `/chess remove` entfernen.

## Chess.com
Nicht umgesetzt: Die öffentliche PubAPI kann nur lesen, und eine autorisierte
Connected-Board-Schnittstelle liegt nicht vor.

## Stand und bekannte Lücken
- Die reine Logik (Brettgeometrie, Uhr, Figurenformen) ist mit Tests geprüft. Gegen Paper und Chesslib
  wurde das Plugin **noch nicht kompiliert und nicht auf einem Server gespielt** – zuerst auf einem Testserver
  ausprobieren und Kompilierfehler bitte melden.
- Verlässt ein Spieler den Server mitten in der Partie, läuft sie weiter; seine Uhr tickt, bis er zurück ist.
- Stockfish wird nicht mitgeliefert und muss unter `stockfish.path` erreichbar sein.
- Chess.com-Synchronisierung fehlt (siehe oben).
