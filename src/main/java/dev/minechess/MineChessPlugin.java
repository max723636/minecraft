package dev.minechess;

import dev.minechess.chess.ChessManager;
import dev.minechess.chess.GameStore;
import dev.minechess.command.ChessCommand;
import dev.minechess.engine.StockfishClient;
import dev.minechess.listener.ChessListener;
import dev.minechess.listener.ProtectionListener;
import dev.minechess.render.BoardRenderer;
import java.util.Objects;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class MineChessPlugin extends JavaPlugin {
    private ChessManager games;

    @Override public void onEnable() {
        saveDefaultConfig();
        BoardRenderer renderer = new BoardRenderer(this);
        StockfishClient engine = getConfig().getBoolean("stockfish.enabled")
            ? new StockfishClient(getConfig().getString("stockfish.path"))
            : null;
        games = new ChessManager(this, renderer, new GameStore(getDataFolder(), getLogger()), engine);
        ChessCommand command = new ChessCommand(this, games);
        PluginCommand chess = Objects.requireNonNull(getCommand("chess"), "chess fehlt in plugin.yml");
        chess.setExecutor(command);
        chess.setTabCompleter(command);
        getServer().getPluginManager().registerEvents(new ChessListener(this, games, renderer), this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(renderer), this);
        games.load();
        getServer().getScheduler().runTaskTimer(this, games::tick, 10L, 10L);
        getLogger().info("MineChess aktiv. Chess.com-Schreibzugriff ist nicht vorhanden.");
    }

    @Override public void onDisable() {
        if (games != null) games.shutdown();
    }

    public ChessManager games() { return games; }
}
