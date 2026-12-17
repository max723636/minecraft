package dev.minechess.chess;

import com.github.bhlangonijr.chesslib.move.Move;
import dev.minechess.MineChessPlugin;
import dev.minechess.arena.ArenaService;
import dev.minechess.engine.ChessEngine;
import dev.minechess.render.BoardLayout;
import dev.minechess.render.BoardRenderer;
import dev.minechess.text.Fx;
import dev.minechess.text.Msg;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;

/** Lifecycle of all games. Everything here runs on the server's main thread. */
public final class ChessManager {
    private static final long INVITE_MILLIS = 60_000;
    private static final double CLOCK_VIEW_DISTANCE = 32;

    private record Invite(UUID from, String gameId, long expires) {}

    private final MineChessPlugin plugin;
    private final BoardRenderer renderer;
    private final ArenaService arena;
    private final GameStore store;
    private final ChessEngine engine;
    private final ExecutorService engineThread = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "MineChess-engine");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, ChessGame> games = new LinkedHashMap<>();
    /** Saved games whose world is not loaded; written back unchanged. */
    private final Map<String, Map<String, Object>> unloaded = new LinkedHashMap<>();
    private final Map<UUID, String> playerGames = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    /** When a human player of a running game went away. */
    private final Map<UUID, Long> offlineSince = new HashMap<>();

    public ChessManager(MineChessPlugin plugin, BoardRenderer renderer, ArenaService arena, GameStore store,
                        ChessEngine engine) {
        this.plugin = plugin;
        this.renderer = renderer;
        this.arena = arena;
        this.store = store;
        this.engine = engine;
    }

    public Collection<ChessGame> games() { return Collections.unmodifiableCollection(games.values()); }
    public ChessGame gameById(String id) { return games.get(id); }
    public boolean anyBoard() { return !games.isEmpty(); }

    /** The waiting or running game of a player, or null. */
    public ChessGame gameOf(UUID player) {
        String id = playerGames.get(player);
        return id == null ? null : games.get(id);
    }

    // ---- starting and ending ------------------------------------------------

    /** @param botLevel 0-20 to play the computer, -1 to wait for a human */
    public ChessGame create(Player player, boolean asWhite, int botLevel) {
        if (busy(player)) return null;
        boolean inSky = arena.enabled();
        World world;
        BoardLayout layout;
        if (inSky) {
            world = arena.world();
            layout = arena.allocate(world);
            if (layout == null) {
                Msg.error(player, "Alle Plätze der Himmels-Arena sind belegt. Versuche es später noch einmal.");
                return null;
            }
        } else {
            world = player.getWorld();
            Location at = player.getLocation();
            layout = BoardLayout.inFrontOf(at.getBlockX(), at.getBlockY(), at.getBlockZ(), at.getYaw(), asWhite);
            ChessGame own = gameOf(player.getUniqueId());
            for (ChessGame other : games.values()) {
                if (other != own && other.world().equals(world.getName()) && other.layout().overlaps(layout)) {
                    Msg.error(player, "Hier steht schon ein Schachbrett. Geh ein Stück weiter.");
                    return null;
                }
            }
            if (!renderer.hasRoom(world, layout)) {
                Msg.error(player, "Vor dir ist nicht genug Platz für ein 8×8-Brett (ebener Boden, 2 Blöcke Luft).");
                return null;
            }
        }
        closeOpenBoard(player);
        String id;
        do {
            id = UUID.randomUUID().toString().substring(0, 6);
        } while (games.containsKey(id) || unloaded.containsKey(id));
        ChessGame game = new ChessGame(id, world.getName(), layout, inSky ? List.of() : renderer.snapshot(world, layout), inSky);
        game.seat(player.getUniqueId(), asWhite);
        game.setName(asWhite, player.getName());
        games.put(id, game);
        playerGames.put(player.getUniqueId(), id);
        if (botLevel >= 0) {
            game.setBotLevel(botLevel);
            game.seat(ChessGame.BOT, !asWhite);
            game.setName(!asWhite, "Computer (Stufe " + botLevel + ")");
            start(game);
        }
        save(); // before any block changes, so the old terrain survives a crash
        if (inSky) arena.build(world, layout);
        refresh(game);
        if (inSky) arena.enter(player, game, asWhite ? ArenaService.Seat.WHITE : ArenaService.Seat.BLACK);
        if (ChessGame.BOT.equals(game.playerToMove())) requestBotMove(game);
        return game;
    }

    public void join(Player player, String id) {
        ChessGame game = games.get(id.toLowerCase(Locale.ROOT));
        if (game == null || game.status() != ChessGame.Status.WAITING) {
            Msg.error(player, "Partie nicht gefunden oder schon voll.");
            return;
        }
        if (game.isParticipant(player.getUniqueId())) {
            Msg.error(player, "Das ist deine eigene Partie.");
            return;
        }
        if (busy(player)) return;
        closeOpenBoard(player);
        boolean asWhite = game.white() == null;
        game.seat(player.getUniqueId(), asWhite);
        game.setName(asWhite, player.getName());
        playerGames.put(player.getUniqueId(), game.id());
        start(game);
        save();
        refresh(game);
        if (game.arena()) arena.enter(player, game, asWhite ? ArenaService.Seat.WHITE : ArenaService.Seat.BLACK);
        Msg.ok(player, "Du spielst " + color(asWhite) + ". Die Partie beginnt!");
        Msg.ok(online(game.opponent(player.getUniqueId())), player.getName() + " ist beigetreten. Die Partie beginnt!");
    }

    public void invite(Player player, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            Msg.error(player, name + " ist nicht online.");
            return;
        }
        if (target.equals(player)) {
            Msg.error(player, "Du kannst dich nicht selbst einladen.");
            return;
        }
        if (busy(player)) return;
        ChessGame game = gameOf(player.getUniqueId());
        if (game == null) game = create(player, true, -1);
        if (game == null) return;
        invites.put(target.getUniqueId(), new Invite(player.getUniqueId(), game.id(), now() + INVITE_MILLIS));
        Msg.ok(player, "Einladung an " + target.getName() + " gesendet.");
        Msg.button(target, player.getName() + " lädt dich zum Schach ein"
            + (game.arena() ? " (Himmels-Arena)." : "."), "Annehmen", "/chess accept");
    }

    public void accept(Player player) {
        Invite invite = invites.remove(player.getUniqueId());
        if (invite == null || invite.expires() < now()) {
            Msg.error(player, "Du hast keine offene Einladung.");
            return;
        }
        join(player, invite.gameId());
    }

    /** Closes a waiting board; in a running game this is resigning. */
    public void leave(Player player) {
        ChessGame game = gameOf(player.getUniqueId());
        if (game == null) {
            Msg.error(player, "Du bist in keiner Partie.");
        } else if (game.status() == ChessGame.Status.WAITING) {
            remove(game, true);
            Msg.info(player, "Brett entfernt.");
        } else if (game.ply() < 2) {
            finish(game, new ChessGame.Outcome(null, "Partie abgebrochen."));
        } else {
            UUID winner = game.opponent(player.getUniqueId());
            finish(game, new ChessGame.Outcome(winner,
                color(winner.equals(game.white())) + " gewinnt durch Aufgabe."));
        }
    }

    public void draw(Player player) {
        UUID id = player.getUniqueId();
        ChessGame game = gameOf(id);
        if (game == null || game.status() != ChessGame.Status.ACTIVE) {
            Msg.error(player, "Du hast keine laufende Partie.");
        } else if (game.againstBot()) {
            Msg.error(player, "Der Computer nimmt keine Remisangebote an.");
        } else if (id.equals(game.drawOffer())) {
            Msg.info(player, "Dein Angebot liegt schon vor.");
        } else if (game.drawOffer() != null) {
            finish(game, new ChessGame.Outcome(null, "Remis durch Einigung."));
        } else {
            game.offerDraw(id);
            Msg.info(player, "Remis angeboten.");
            Msg.button(online(game.opponent(id)), player.getName() + " bietet Remis an.", "Annehmen", "/chess draw");
        }
    }

    public void removeByAdmin(CommandSender sender, String id) {
        ChessGame game = games.get(id.toLowerCase(Locale.ROOT));
        if (game == null) {
            Msg.error(sender, "Keine Partie mit dieser ID.");
            return;
        }
        Msg.warn(online(game.white()), "Deine Partie wurde von einem Admin entfernt.");
        Msg.warn(online(game.black()), "Deine Partie wurde von einem Admin entfernt.");
        remove(game, true);
        Msg.ok(sender, "Brett " + game.id() + " entfernt.");
    }

    /** A board nobody has joined disappears with its owner. */
    public void quit(Player player) {
        UUID id = player.getUniqueId();
        closeOpenBoard(player); // the way back stays saved and is used at the next login
        invites.remove(id);
        ChessGame game = gameOf(id);
        if (game == null || game.status() != ChessGame.Status.ACTIVE) return;
        offlineSince.put(id, now());
        syncClock(game, id);
        if (!game.againstBot()) {
            int grace = plugin.getConfig().getInt("game.disconnect-forfeit-seconds");
            Msg.warn(online(game.opponent(id)), player.getName() + " hat die Verbindung verloren. Die Uhr ist angehalten"
                + (grace > 0 ? "; nach " + grace + " Sekunden gewinnst du kampflos." : "."));
        }
    }

    /** A player came back: restart the clock and point to the running game. */
    public void joined(Player player) {
        UUID id = player.getUniqueId();
        offlineSince.remove(id);
        String up = arena.returnGameId(id);
        if (up != null && games.get(up) == null) {
            // The platform is gone while the player was away: bring them back down before they fall.
            arena.returnPlayer(player);
            Msg.info(player, "Deine Arena-Partie ist beendet. Willkommen zurück!");
        }
        ChessGame game = gameOf(id);
        if (game == null) return;
        if (game.status() == ChessGame.Status.ACTIVE) {
            syncClock(game, null);
            Msg.warn(player, "Deine Partie " + game.id() + " läuft noch.");
            if (!game.againstBot()) Msg.info(online(game.opponent(id)), player.getName() + " ist wieder da.");
        } else if (game.status() == ChessGame.Status.WAITING) {
            Msg.warn(player, "Dein Brett " + game.id() + " wartet noch auf einen Gegner.");
        }
    }

    // ---- moving -------------------------------------------------------------

    /** A click on the 3D board: a square, a promotion piece ("promo:q") or a button ("btn:draw"). */
    public void handle(Player player, ChessGame game, String target) {
        if (target.startsWith("btn:")) button(player, game, target.substring(4));
        else if (target.startsWith("promo:")) promote(player, game, target.substring(6));
        else click(player, game, target);
    }

    /** A click on a square of the board. */
    public void click(Player player, ChessGame game, String square) {
        UUID id = player.getUniqueId();
        if (game.status() == ChessGame.Status.FINISHED) {
            Msg.info(player, "Die Partie ist beendet.");
        } else if (!game.isParticipant(id)) {
            Msg.error(player, "Du bist nicht Teil dieser Partie.");
            Fx.deny(player);
        } else if (game.status() == ChessGame.Status.WAITING) {
            Msg.warn(player, "Warte auf einen Gegner: /chess join " + game.id());
        } else if (!id.equals(game.playerToMove())) {
            Msg.warn(player, "Der Gegner ist am Zug.");
            Fx.deny(player);
        } else if (game.promotionPending()) {
            // Any click on the board while the choice is open takes it back.
            game.clearPromotion();
            game.select(null);
            refresh(game);
        } else if (square.equals(game.selected())) {
            game.select(null);
            refresh(game);
        } else if (game.isOwnPiece(square, id)) {
            game.select(square);
            refresh(game);
            Fx.select(player);
            if (game.targets().isEmpty()) Msg.warn(player, "Diese Figur kann gerade nicht ziehen.");
        } else if (game.selected() == null) {
            Msg.warn(player, "Wähle zuerst eine deiner Figuren.");
        } else if (!game.targets().contains(square)) {
            Msg.error(player, "Dorthin kann diese Figur nicht ziehen.");
            Fx.deny(player);
        } else if (game.needsPromotion(game.selected(), square)) {
            game.setPromotion(game.selected(), square);
            refresh(game);
            Msg.info(player, "Wähle die neue Figur über dem Brett.");
        } else {
            Move move = game.findMove(game.selected() + square);
            if (move != null) play(game, move);
        }
    }

    /** @param piece q, r, b or n */
    public void promote(Player player, ChessGame game, String piece) {
        if (game.status() != ChessGame.Status.ACTIVE || !game.promotionPending()
                || !player.getUniqueId().equals(game.playerToMove())) return;
        Move move = game.findMove(game.promotionFrom() + game.promotionTo() + piece.toLowerCase(Locale.ROOT));
        if (move != null) {
            Fx.ok(player);
            play(game, move);
        }
    }

    private void button(Player player, ChessGame game, String id) {
        UUID who = player.getUniqueId();
        switch (id) {
            case "join" -> join(player, game.id());
            case "cancel" -> {
                if (game.status() == ChessGame.Status.WAITING && game.isParticipant(who)) {
                    remove(game, true);
                    Msg.info(player, "Brett entfernt.");
                } else {
                    Msg.error(player, "Nur der Besitzer kann das Brett schließen.");
                }
            }
            case "close" -> {
                if (game.status() == ChessGame.Status.FINISHED && game.isParticipant(who)) remove(game, true);
                else Msg.error(player, "Nur die Spieler können das Brett schließen.");
            }
            case "draw" -> draw(player);
            case "resign" -> {
                if (game.status() != ChessGame.Status.ACTIVE || !game.isParticipant(who)) {
                    Msg.error(player, "Du spielst hier nicht mit.");
                } else if (game.resignArmed(who, now())) {
                    game.armResign(null, 0);
                    leave(player);
                } else {
                    game.armResign(who, now() + 4000);
                    refresh(game);
                    Msg.warn(player, "Klicke noch einmal auf „Aufgeben“, um die Partie zu verlieren.");
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (games.get(game.id()) == game) refresh(game);
                    }, 90L);
                }
            }
            case "back" -> back(player);
            default -> { }
        }
        Fx.select(player);
    }

    /** Leaves the platform: a waiting board is closed, a running game has to be resigned first. */
    public void back(Player player) {
        ChessGame own = gameOf(player.getUniqueId());
        if (own != null && own.status() == ChessGame.Status.ACTIVE) {
            Msg.error(player, "Du bist noch in einer Partie. Gib zuerst auf (/chess leave).");
        } else if (own != null && own.status() == ChessGame.Status.WAITING) {
            remove(own, true);
            Msg.info(player, "Brett entfernt.");
        } else if (!arena.returnPlayer(player)) {
            Msg.error(player, "Du bist nicht in der Arena.");
        }
    }

    /** Takes a player to the platform of a game to watch it. */
    public void watch(Player player, String id) {
        ChessGame game = games.get(id.toLowerCase(Locale.ROOT));
        ChessGame own = gameOf(player.getUniqueId());
        if (game == null || !game.arena()) {
            Msg.error(player, "Diese Partie gibt es nicht oder sie steht nicht in der Himmels-Arena.");
        } else if (own != null && own.status() == ChessGame.Status.ACTIVE) {
            Msg.error(player, "Du bist selbst in einer Partie.");
        } else {
            arena.enter(player, game, ArenaService.Seat.SPECTATOR);
            Msg.ok(player, "Du schaust Partie " + game.id() + " zu. „⌂ Zurück“ oder /chess back bringt dich zurück.");
        }
    }

    private void play(ChessGame game, Move move) {
        if (game.clock() != null && game.clock().flagged(now())) {
            finish(game, game.timeout());
            return;
        }
        renderer.finishAnimation(game);
        UUID mover = game.playerToMove();
        game.apply(move);
        if (game.clock() != null) game.clock().press(now());
        renderer.moved(game);
        String san = game.sans().get(game.sans().size() - 1);
        ChessGame.Outcome outcome = game.result();
        if (outcome != null) {
            Msg.info(online(game.opponent(mover)), "Letzter Zug: " + san);
            finish(game, outcome);
            return;
        }
        save();
        refresh(game);
        Player next = online(game.playerToMove());
        Msg.ok(next, "Gegner: " + san + " – du bist am Zug.");
        if (game.inCheck()) Msg.title(next, "Schach!", "Dein König steht im Schach");
        if (ChessGame.BOT.equals(game.playerToMove())) requestBotMove(game);
    }

    // ---- engine -------------------------------------------------------------

    private void requestBotMove(ChessGame game) {
        List<String> history = game.moves();
        int level = game.botLevel();
        int moveTime = Math.clamp(plugin.getConfig().getInt("bot.move-time-ms"), 50, 10_000);
        engineThread.execute(() -> {
            try {
                String answer = engine.bestMove(history, level, moveTime);
                onMainThread(() -> botMoved(game, history.size(), answer));
            } catch (IOException ex) {
                onMainThread(() -> botFailed(game, history.size(), ex.getMessage()));
            }
        });
    }

    /** False if the game ended or changed while the engine was thinking. */
    private boolean current(ChessGame game, int ply) {
        return games.get(game.id()) == game && game.status() == ChessGame.Status.ACTIVE && game.ply() == ply;
    }

    private void botMoved(ChessGame game, int ply, String uci) {
        if (!current(game, ply)) return;
        Move move = game.findMove(uci);
        if (move == null) botFailed(game, ply, "Unerwartete Antwort: " + uci);
        else play(game, move);
    }

    private void botFailed(ChessGame game, int ply, String reason) {
        if (!current(game, ply)) return;
        plugin.getLogger().warning("Computergegner: " + reason);
        finish(game, new ChessGame.Outcome(null, "Partie abgebrochen: Der Computergegner antwortet nicht."));
    }

    public void testEngine(CommandSender sender) {
        engineThread.execute(() -> {
            try {
                engine.ensureStarted();
                String name = engine.name();
                onMainThread(() -> Msg.ok(sender, "Computergegner bereit: " + name + "."));
            } catch (IOException ex) {
                onMainThread(() -> Msg.error(sender, "Der Computergegner startet nicht: " + ex.getMessage()));
            }
        });
    }

    private void onMainThread(Runnable task) {
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTask(plugin, task);
        } catch (IllegalPluginAccessException ignored) {
            // The plugin was disabled in the meantime.
        }
    }

    // ---- periodic work and persistence --------------------------------------

    public void tick() {
        long time = now();
        for (ChessGame game : new ArrayList<>(games.values())) {
            if (game.status() == ChessGame.Status.ACTIVE && game.clock() != null) {
                if (game.clock().flagged(time)) {
                    finish(game, game.timeout());
                } else {
                    updateClocks(game, time);
                    showClock(game, time);
                }
            } else if (game.status() == ChessGame.Status.FINISHED && time >= game.removeAt()) {
                remove(game, true);
            }
        }
        invites.values().removeIf(invite -> invite.expires() < time);
        checkForfeits(time);
        arena.tick();
    }

    /** A player who stays away loses, but only if the opponent is there to win. */
    private void checkForfeits(long time) {
        long grace = plugin.getConfig().getInt("game.disconnect-forfeit-seconds") * 1000L;
        if (grace <= 0) return;
        for (ChessGame game : new ArrayList<>(games.values())) {
            if (game.status() != ChessGame.Status.ACTIVE || game.againstBot()) continue;
            boolean whiteAway = online(game.white()) == null;
            boolean blackAway = online(game.black()) == null;
            if (whiteAway == blackAway) continue;
            UUID away = whiteAway ? game.white() : game.black();
            Long since = offlineSince.get(away);
            if (since != null && time - since >= grace) {
                finish(game, new ChessGame.Outcome(game.opponent(away),
                    color(!whiteAway) + " gewinnt – der Gegner hat die Verbindung verloren."));
            }
        }
    }

    public void load() {
        unloaded.putAll(store.read());
        for (World world : Bukkit.getWorlds()) worldLoaded(world);
    }

    public void worldLoaded(World world) {
        boolean changed = false;
        for (String id : new ArrayList<>(unloaded.keySet())) {
            Map<String, Object> record = unloaded.get(id);
            if (record == null || !world.getName().equals(record.get("world"))) continue;
            ChessGame game;
            try {
                game = ChessGame.fromRecord(id, record, incrementMillis());
            } catch (RuntimeException ex) {
                plugin.getLogger().severe("Partie " + id + " ist nicht ladbar und bleibt in games.yml: " + ex);
                continue;
            }
            unloaded.remove(id);
            changed = true;
            if (game.status() == ChessGame.Status.FINISHED) {
                renderer.remove(game, world);
                if (game.arena()) arena.clear(world, game.layout());
                continue;
            }
            games.put(id, game);
            register(game.white(), id);
            register(game.black(), id);
            if (game.status() == ChessGame.Status.ACTIVE) {
                for (UUID seated : new UUID[] {game.white(), game.black()}) {
                    if (seated != null && !seated.equals(ChessGame.BOT) && online(seated) == null) {
                        offlineSince.putIfAbsent(seated, now());
                    }
                }
                syncClock(game, null);
            }
            if (game.arena() && !arena.isBuilt(world, game.layout())) arena.build(world, game.layout());
            refresh(game);
            if (game.status() == ChessGame.Status.ACTIVE && ChessGame.BOT.equals(game.playerToMove())) {
                requestBotMove(game);
            }
        }
        if (changed) save();
    }

    public void shutdown() {
        save();
        renderer.despawnAll();
        if (engine != null) engine.close();
        engineThread.shutdownNow();
    }

    private void save() {
        Map<String, Map<String, Object>> records = new LinkedHashMap<>(unloaded);
        long time = now();
        games.forEach((id, game) -> records.put(id, game.toRecord(time)));
        store.write(records);
    }

    // ---- helpers ------------------------------------------------------------

    private void start(ChessGame game) {
        game.setStatus(ChessGame.Status.ACTIVE);
        if (!plugin.getConfig().getBoolean("clock.enabled")) return;
        long initial = Math.max(10, plugin.getConfig().getInt("clock.initial-seconds")) * 1000L;
        game.setClock(new ChessClock(initial, initial, incrementMillis()));
        syncClock(game, null);
    }

    private void finish(ChessGame game, ChessGame.Outcome outcome) {
        game.setStatus(ChessGame.Status.FINISHED);
        game.setResultText(outcome.text());
        if (game.clock() != null) game.clock().stop(now());
        game.select(null);
        game.offerDraw(null);
        int delay = Math.max(1, plugin.getConfig().getInt("board.remove-after-finish-seconds"));
        game.setRemoveAt(now() + delay * 1000L);
        release(game);
        for (UUID side : new UUID[] {game.white(), game.black()}) {
            Player player = online(side);
            if (player == null) continue;
            Msg.warn(player, outcome.text());
            String headline = outcome.winner() == null ? "Remis" : outcome.winner().equals(side) ? "Gewonnen!" : "Verloren";
            Msg.title(player, headline, outcome.text());
        }
        save();
        refresh(game);
    }

    private void remove(ChessGame game, boolean bringPlayersDown) {
        release(game);
        games.remove(game.id());
        if (bringPlayersDown) arena.returnAll(game);
        World world = Bukkit.getWorld(game.world());
        if (world != null) {
            renderer.remove(game, world);
            if (game.arena()) arena.clear(world, game.layout());
        } else {
            // Restore the terrain once the world is back.
            game.setStatus(ChessGame.Status.FINISHED);
            unloaded.put(game.id(), game.toRecord(now()));
        }
        save();
    }

    /** The clock runs only while every human player of the game is online. */
    private void syncClock(ChessGame game, UUID leaving) {
        ChessClock clock = game.clock();
        if (clock == null || game.status() != ChessGame.Status.ACTIVE) return;
        boolean present = true;
        for (UUID id : new UUID[] {game.white(), game.black()}) {
            if (id == null || id.equals(ChessGame.BOT)) continue;
            if (id.equals(leaving) || online(id) == null) present = false;
        }
        if (present && !clock.isRunning()) clock.start(game.whiteToMove(), now());
        else if (!present && clock.isRunning()) clock.stop(now());
    }

    private void release(ChessGame game) {
        offlineSince.remove(game.white());
        offlineSince.remove(game.black());
        playerGames.values().removeIf(game.id()::equals);
        invites.values().removeIf(invite -> invite.gameId().equals(game.id()));
    }

    private void refresh(ChessGame game) {
        World world = Bukkit.getWorld(game.world());
        if (world == null) return;
        renderer.render(game, world);
        updateClocks(game, now());
    }

    private void updateClocks(ChessGame game, long time) {
        ChessClock clock = game.clock();
        if (clock == null) return;
        renderer.clock(game, clock.remaining(true, time), clock.remaining(false, time));
    }

    private void showClock(ChessGame game, long time) {
        ChessClock clock = game.clock();
        boolean whiteToMove = game.whiteToMove();
        Component bar = Component.text((whiteToMove ? "▶ " : "") + "Weiß " + ChessClock.format(clock.remaining(true, time)),
                whiteToMove ? NamedTextColor.WHITE : NamedTextColor.GRAY)
            .append(Component.text("   |   ", NamedTextColor.DARK_GRAY))
            .append(Component.text((whiteToMove ? "" : "▶ ") + "Schwarz " + ChessClock.format(clock.remaining(false, time)),
                whiteToMove ? NamedTextColor.GRAY : NamedTextColor.WHITE));
        for (UUID id : new UUID[] {game.white(), game.black()}) {
            Player player = online(id);
            if (player != null && isWatching(player, game)) player.sendActionBar(bar);
        }
    }

    private boolean isWatching(Player player, ChessGame game) {
        if (game.arena()) return true;
        Location at = player.getLocation();
        BoardLayout board = game.layout();
        if (!player.getWorld().getName().equals(game.world())) return false;
        double dx = at.getX() - (board.minX() + 4), dz = at.getZ() - (board.minZ() + 4);
        return dx * dx + dz * dz <= CLOCK_VIEW_DISTANCE * CLOCK_VIEW_DISTANCE;
    }

    private boolean busy(Player player) {
        ChessGame game = gameOf(player.getUniqueId());
        if (game == null || game.status() != ChessGame.Status.ACTIVE) return false;
        Msg.error(player, "Du bist noch in einer Partie. Beende sie zuerst mit /chess leave.");
        return true;
    }

    private void closeOpenBoard(Player player) {
        ChessGame game = gameOf(player.getUniqueId());
        if (game != null && game.status() == ChessGame.Status.WAITING) remove(game, false);
    }

    private void register(UUID player, String gameId) {
        if (player != null && !player.equals(ChessGame.BOT)) playerGames.put(player, gameId);
    }

    private long incrementMillis() {
        return Math.max(0, plugin.getConfig().getInt("clock.increment-seconds")) * 1000L;
    }

    private static Player online(UUID id) { return id == null ? null : Bukkit.getPlayer(id); }
    private static String color(boolean white) { return white ? "Weiß" : "Schwarz"; }
    private static long now() { return System.nanoTime() / 1_000_000; }
}
