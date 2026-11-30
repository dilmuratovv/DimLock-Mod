package uz.abdu.endlock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * JSON configuration for EndLock stored at /config/endlock.json.
 */
public class EndLockConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get().resolve("endlock.json");

    public boolean endLocked = true;
    public String blockedMessage = "&cThe End hozircha yopiq!";

    public static EndLockConfig load() {
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                EndLockConfig loaded = GSON.fromJson(reader, EndLockConfig.class);
                if (loaded != null) {
                    if (loaded.blockedMessage == null || loaded.blockedMessage.isEmpty()) {
                        loaded.blockedMessage = "&cThe End hozircha yopiq!";
                    }
                    return loaded;
                }
            } catch (Exception e) {
                System.err.println("[EndLock] Failed to read config, using defaults: " + e.getMessage());
            }
        }
        EndLockConfig defaults = new EndLockConfig();
        defaults.save();
        return defaults;
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            System.err.println("[EndLock] Failed to save config: " + e.getMessage());
        }
    }
}
