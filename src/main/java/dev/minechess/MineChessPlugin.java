package dev.minechess;

import dev.minechess.arena.ArenaService;
import dev.minechess.chess.ChessManager;
import dev.minechess.chesscom.ChessComService;
import dev.minechess.chess.GameStore;
import dev.minechess.command.ChessCommand;
import dev.minechess.engine.ChessEngine;
import dev.minechess.engine.FallbackEngine;
import dev.minechess.engine.SimpleEngine;
import dev.minechess.engine.StockfishClient;
import dev.minechess.listener.ChessListener;
import dev.minechess.listener.ProtectionListener;
import dev.minechess.render.BoardRenderer;
import java.util.Objects;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class MineChessPlugin extends JavaPlugin {
    private ChessManager games;
    private ChessComService chessCom;
    private BoardRenderer renderer;
    private ArenaService arena;

    @Override public void onEnable() {
        saveDefaultConfig();
        renderer = new BoardRenderer(this);
        ChessEngine engine = new SimpleEngine();
        if (getConfig().getBoolean("stockfish.enabled")) {
            engine = new FallbackEngine(new StockfishClient(getConfig().getString("stockfish.path", "stockfish")),
                engine, message -> getLogger().warning(message));
        }
        chessCom = new ChessComService(this);
        arena = new ArenaService(this);
        games = new ChessManager(this, renderer, arena, new GameStore(getDataFolder(), getLogger()), engine);
        arena.bind(games::games, games::gameById);
        ChessCommand command = new ChessCommand(this, games);
        PluginCommand chess = Objects.requireNonNull(getCommand("chess"), "chess fehlt in plugin.yml");
        chess.setExecutor(command);
        chess.setTabCompleter(command);
        getServer().getPluginManager().registerEvents(new ChessListener(this, games, renderer), this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(renderer, arena), this);
        games.load();
        getServer().getScheduler().runTaskTimer(this, games::tick, 10L, 10L);
        getLogger().info("MineChess aktiv. Computergegner: " + engine.name() + ".");
    }

    @Override public void onDisable() {
        if (games != null) games.shutdown();
        if (chessCom != null) chessCom.shutdown();
    }

    public ChessManager games() { return games; }
    public ChessComService chessCom() { return chessCom; }
    public BoardRenderer renderer() { return renderer; }
    public ArenaService arena() { return arena; }
}
