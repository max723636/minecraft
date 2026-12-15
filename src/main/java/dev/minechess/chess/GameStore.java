package dev.minechess.chess;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Reads and writes games.yml. */
public final class GameStore {
    private final File file;
    private final Logger logger;

    public GameStore(File dataFolder, Logger logger) {
        this.file = new File(dataFolder, "games.yml");
        this.logger = logger;
    }

    public Map<String, Map<String, Object>> read() {
        Map<String, Map<String, Object>> records = new LinkedHashMap<>();
        if (!file.exists()) return records;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            // Keep the broken file: it is the only record of the terrain under the boards.
            File backup = new File(file.getParentFile(), "games.yml.broken-" + System.currentTimeMillis());
            logger.log(Level.SEVERE, "games.yml ist nicht lesbar, Sicherung: " + backup.getName(), ex);
            if (!file.renameTo(backup)) logger.severe("games.yml konnte nicht gesichert werden.");
            return records;
        }
        ConfigurationSection games = yaml.getConfigurationSection("games");
        if (games == null) return records;
        for (String id : games.getKeys(false)) {
            ConfigurationSection game = games.getConfigurationSection(id);
            if (game != null) records.put(id, game.getValues(false));
        }
        return records;
    }

    public void write(Map<String, Map<String, Object>> records) {
        YamlConfiguration yaml = new YamlConfiguration();
        records.forEach((id, record) -> yaml.createSection("games." + id, record));
        try {
            Files.createDirectories(file.getParentFile().toPath());
            File temp = new File(file.getParentFile(), "games.yml.tmp");
            Files.writeString(temp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            logger.log(Level.SEVERE, "Partien konnten nicht gespeichert werden.", ex);
        }
    }
}
