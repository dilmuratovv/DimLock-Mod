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

    public static class DimensionRule {
        public boolean locked;
        public long unlockAt;
        public long totalMillis;

        public DimensionRule() {
        }

        public DimensionRule(boolean locked, long unlockAt, long totalMillis) {
            this.locked = locked;
            this.unlockAt = unlockAt;
            this.totalMillis = totalMillis;
        }
    }

    public String blockedMessage = "&c%dimension% hozircha yopiq! &7(%time%)";
    public String displayMode = "bossbar"; // "bossbar", "scoreboard", or "off"
    public Map<String, DimensionRule> dimensions = new LinkedHashMap<>();

    // Legacy v1.0.0 field for automatic migration
    public Map<String, Boolean> lockedDimensions;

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
            cfg.blockedMessage = "&c%dimension% hozircha yopiq! &7(%time%)";
        }
        if (cfg.displayMode == null || cfg.displayMode.isEmpty()) {
            cfg.displayMode = "bossbar";
        }
        if (cfg.dimensions == null) {
            cfg.dimensions = new LinkedHashMap<>();
        }
        // Migrate v1.0.0 lockedDimensions if present
        if (cfg.lockedDimensions != null && !cfg.lockedDimensions.isEmpty()) {
            for (Map.Entry<String, Boolean> entry : cfg.lockedDimensions.entrySet()) {
                cfg.dimensions.putIfAbsent(
                        entry.getKey(),
                        new DimensionRule(Boolean.TRUE.equals(entry.getValue()), 0L, 0L)
                );
            }
            cfg.lockedDimensions = null;
        }
        if (cfg.dimensions.isEmpty()) {
            cfg.dimensions.put("minecraft:overworld", new DimensionRule(false, 0L, 0L));
            cfg.dimensions.put("minecraft:the_nether", new DimensionRule(false, 0L, 0L));
            cfg.dimensions.put("minecraft:the_end", new DimensionRule(false, 0L, 0L));
        }
        cfg.save();
        return cfg;
    }

    public void syncServerDimensions(MinecraftServer server) {
        boolean changed = false;
        for (ResourceKey<Level> key : server.levelKeys()) {
            String id = key.location().toString();
            if (!dimensions.containsKey(id)) {
                dimensions.put(id, new DimensionRule(false, 0L, 0L));
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    public DimensionRule getRule(String dimensionId) {
        return dimensions.getOrDefault(dimensionId, new DimensionRule(false, 0L, 0L));
    }

    public boolean isLocked(String dimensionId) {
        DimensionRule rule = dimensions.get(dimensionId);
        return rule != null && rule.locked;
    }

    public void lockPermanent(String dimensionId) {
        dimensions.put(dimensionId, new DimensionRule(true, 0L, 0L));
        save();
    }

    public void lockTimed(String dimensionId, long durationMillis) {
        long unlockAt = System.currentTimeMillis() + durationMillis;
        dimensions.put(dimensionId, new DimensionRule(true, unlockAt, durationMillis));
        save();
    }

    public void unlock(String dimensionId) {
        dimensions.put(dimensionId, new DimensionRule(false, 0L, 0L));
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
