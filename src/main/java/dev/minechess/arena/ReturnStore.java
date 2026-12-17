package dev.minechess.arena;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Where each player stood before the arena took them up, kept in returns.yml so a restart does not lose it. */
public final class ReturnStore {
    public record Entry(String world, double x, double y, double z, float yaw, float pitch, String gameId) {}

    private final File file;
    private final Logger logger;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    public ReturnStore(File dataFolder, Logger logger) {
        this.file = new File(dataFolder, "returns.yml");
        this.logger = logger;
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            logger.log(Level.WARNING, "returns.yml ist nicht lesbar und wird ignoriert.", ex);
            return;
        }
        ConfigurationSection section = yaml.getConfigurationSection("returns");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) continue;
            try {
                entries.put(UUID.fromString(key), new Entry(entry.getString("world", ""), entry.getDouble("x"),
                    entry.getDouble("y"), entry.getDouble("z"), (float) entry.getDouble("yaw"),
                    (float) entry.getDouble("pitch"), entry.getString("game", "")));
            } catch (IllegalArgumentException ex) {
                logger.warning("Ungültiger Eintrag in returns.yml: " + key);
            }
        }
    }

    public synchronized Entry get(UUID player) { return entries.get(player); }

    public synchronized Map<UUID, Entry> all() { return new LinkedHashMap<>(entries); }

    public synchronized void put(UUID player, Entry entry) {
        entries.put(player, entry);
        save();
    }

    public synchronized void remove(UUID player) {
        if (entries.remove(player) != null) save();
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        entries.forEach((id, entry) -> {
            String base = "returns." + id;
            yaml.set(base + ".world", entry.world());
            yaml.set(base + ".x", entry.x());
            yaml.set(base + ".y", entry.y());
            yaml.set(base + ".z", entry.z());
            yaml.set(base + ".yaw", entry.yaw());
            yaml.set(base + ".pitch", entry.pitch());
            yaml.set(base + ".game", entry.gameId());
        });
        try {
            Files.createDirectories(file.getParentFile().toPath());
            File temp = new File(file.getParentFile(), "returns.yml.tmp");
            Files.writeString(temp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            logger.log(Level.SEVERE, "returns.yml konnte nicht geschrieben werden.", ex);
        }
    }
}
