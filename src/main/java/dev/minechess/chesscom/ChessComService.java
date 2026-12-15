package dev.minechess.chesscom;

import dev.minechess.MineChessPlugin;
import dev.minechess.text.Msg;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * Links Minecraft players to Chess.com accounts. Chess.com offers no way to make moves from outside,
 * so the link only shows ratings. Ownership is proven by a code the player puts into their profile.
 */
public final class ChessComService {
    private static final long CODE_MILLIS = 15 * 60_000L;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private record Pending(String name, String code, long expires) {}

    private final MineChessPlugin plugin;
    private final ChessComClient client = new ChessComClient();
    private final File file;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, String> links = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final ExecutorService web = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "MineChess-chesscom");
        thread.setDaemon(true);
        return thread;
    });

    public ChessComService(MineChessPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
        load();
    }

    public String linkedName(UUID player) { return links.get(player); }

    /** Shows the link and the current ratings. */
    public void status(Player player) {
        String name = links.get(player.getUniqueId());
        if (name == null) {
            Msg.info(player, "Kein Chess.com-Konto verknüpft. /chess connect <Benutzername>");
            return;
        }
        Msg.info(player, "Chess.com: " + name + " (bestätigt). Lade Wertungen …");
        async(player, () -> {
            String text = client.fetchRatings(name).describe();
            return () -> Msg.ok(player, "Wertungen von " + name + ": " + text);
        });
    }

    /** First call hands out a code; the second call, after the code is in the profile, links the account. */
    public void connect(Player player, String name) {
        UUID id = player.getUniqueId();
        if (!ChessComClient.validName(name)) {
            Msg.error(player, "Das ist kein gültiger Chess.com-Benutzername.");
            return;
        }
        Pending open = pending.get(id);
        boolean proving = open != null && open.name().equalsIgnoreCase(name) && open.expires() > now();
        String code = proving ? open.code() : newCode();
        async(player, () -> {
            ChessComClient.Profile profile;
            try {
                profile = client.fetchProfile(name);
            } catch (ChessComClient.NotFoundException ex) {
                return () -> Msg.error(player, "Ein Konto mit dem Namen " + name + " gibt es auf Chess.com nicht.");
            }
            if (!proving) {
                return () -> {
                    pending.put(id, new Pending(profile.username(), code, now() + CODE_MILLIS));
                    Msg.warn(player, "Zum Bestätigen, dass dir das Konto gehört: Trage " + code
                        + " bei Chess.com im Profil unter „Standort“ ein.");
                    Msg.info(player, "Danach noch einmal /chess connect " + profile.username()
                        + " eingeben. Der Code gilt 15 Minuten.");
                };
            }
            if (!profile.location().toUpperCase(Locale.ROOT).contains(code)) {
                return () -> Msg.error(player, "Der Code " + code + " steht noch nicht im Standort-Feld deines Profils. "
                    + "Speichere es bei Chess.com und versuche es erneut.");
            }
            String ratings = client.fetchRatings(name).describe();
            return () -> {
                pending.remove(id);
                for (Map.Entry<UUID, String> entry : links.entrySet()) {
                    if (!entry.getKey().equals(id) && entry.getValue().equalsIgnoreCase(profile.username())) {
                        Msg.error(player, "Dieses Konto ist schon mit einem anderen Spieler verknüpft.");
                        return;
                    }
                }
                links.put(id, profile.username());
                save();
                Msg.ok(player, "Verknüpft mit Chess.com-Konto " + profile.username() + ". Wertungen: " + ratings);
                Msg.info(player, "Du kannst den Code jetzt aus dem Profil entfernen.");
            };
        });
    }

    public void disconnect(Player player) {
        pending.remove(player.getUniqueId());
        if (links.remove(player.getUniqueId()) != null) {
            save();
            Msg.ok(player, "Die Verknüpfung wurde entfernt.");
        } else {
            Msg.info(player, "Es war kein Konto verknüpft.");
        }
    }

    public void shutdown() { web.shutdownNow(); }

    /** The work returns what to show; it runs here on the web thread, the result on the main thread. */
    private interface Work { Runnable run() throws IOException; }

    private void async(Player player, Work work) {
        try {
            web.execute(() -> {
                Runnable result;
                try {
                    result = work.run();
                } catch (IOException ex) {
                    String reason = ex.getMessage();
                    result = () -> Msg.error(player, "Chess.com ist gerade nicht erreichbar: " + reason);
                }
                Runnable shown = result;
                if (!plugin.isEnabled()) return;
                try {
                    Bukkit.getScheduler().runTask(plugin, shown);
                } catch (RuntimeException ignored) {
                    // The plugin was disabled in the meantime.
                }
            });
        } catch (RejectedExecutionException ex) {
            Msg.error(player, "Chess.com-Anbindung ist beendet.");
        }
    }

    private String newCode() {
        StringBuilder code = new StringBuilder("MC-");
        for (int i = 0; i < 6; i++) code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return code.toString();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        var section = yaml.getConfigurationSection("links");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            try {
                links.put(UUID.fromString(key), section.getString(key, ""));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("players.yml: ungültige UUID " + key);
            }
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        links.forEach((id, name) -> yaml.set("links." + id, name));
        try {
            Files.createDirectories(file.getParentFile().toPath());
            File temp = new File(file.getParentFile(), "players.yml.tmp");
            Files.writeString(temp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "players.yml konnte nicht gespeichert werden.", ex);
        }
    }

    private static long now() { return System.nanoTime() / 1_000_000; }
}
