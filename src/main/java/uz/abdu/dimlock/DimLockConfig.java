package uz.abdu.dimlock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON configuration for DimLock stored at /config/dimlock.json.
 */
public class DimLockConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get().resolve("dimlock.json");

    public String blockedMessage = "&c%dimension% hozircha yopiq!";
    public Map<String, Boolean> lockedDimensions = new LinkedHashMap<>();

    public static DimLockConfig load() {
        DimLockConfig cfg = null;
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                cfg = GSON.fromJson(reader, DimLockConfig.class);
            } catch (Exception e) {
                System.err.println("[DimLock] Failed to read config, using defaults: " + e.getMessage());
            }
        }
        if (cfg == null) {
            cfg = new DimLockConfig();
        }
        if (cfg.blockedMessage == null || cfg.blockedMessage.isEmpty()) {
            cfg.blockedMessage = "&c%dimension% hozircha yopiq!";
        }
        if (cfg.lockedDimensions == null) {
            cfg.lockedDimensions = new LinkedHashMap<>();
        }
        if (cfg.lockedDimensions.isEmpty()) {
            cfg.lockedDimensions.put("minecraft:overworld", false);
            cfg.lockedDimensions.put("minecraft:the_nether", false);
            cfg.lockedDimensions.put("minecraft:the_end", false);
        }
        cfg.save();
        return cfg;
    }

    /**
     * Ensures every dimension registered on the server appears in the config map (default unlocked).
     */
    public void syncServerDimensions(MinecraftServer server) {
        boolean changed = false;
        for (ResourceKey<Level> key : server.levelKeys()) {
            String id = key.location().toString();
            if (!lockedDimensions.containsKey(id)) {
                lockedDimensions.put(id, false);
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    public boolean isLocked(String dimensionId) {
        return lockedDimensions.getOrDefault(dimensionId, false);
    }

    public void setLocked(String dimensionId, boolean locked) {
        lockedDimensions.put(dimensionId, locked);
        save();
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            System.err.println("[DimLock] Failed to save config: " + e.getMessage());
        }
    }
}
