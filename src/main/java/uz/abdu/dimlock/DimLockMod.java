package uz.abdu.dimlock;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod(DimLockMod.MODID)
public class DimLockMod {
    public static final String MODID = "dimlock";
    private static final long MESSAGE_COOLDOWN_MS = 3_000L;
    private static final String OBJECTIVE_NAME = "dimlock_hud";
    private static final Pattern DURATION_PART = Pattern.compile("(\\d+)([smhdw])", Pattern.CASE_INSENSITIVE);

    private DimLockConfig config;
    private final Map<UUID, Long> lastNoticeMillis = new ConcurrentHashMap<>();
    private final Map<String, ServerBossEvent> bossBars = new ConcurrentHashMap<>();
    private final Set<String> lastScoreboardLines = new HashSet<>();
    private int tickCounter = 0;

    public DimLockMod() {
        this.config = DimLockConfig.load();
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        this.config = DimLockConfig.load();
        this.config.syncServerDimensions(event.getServer());
        this.lastNoticeMillis.clear();
        clearAllDisplays(event.getServer());
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && "bossbar".equalsIgnoreCase(config.displayMode)) {
            for (ServerBossEvent bar : bossBars.values()) {
                bar.addPlayer(player);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            for (ServerBossEvent bar : bossBars.values()) {
                bar.removePlayer(player);
            }
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        MinecraftServer server = event.getServer();
        long now = System.currentTimeMillis();
        boolean changed = false;

        for (Map.Entry<String, DimLockConfig.DimensionRule> entry : config.dimensions.entrySet()) {
            DimLockConfig.DimensionRule rule = entry.getValue();
            if (rule.locked && rule.unlockAt > 0L && now >= rule.unlockAt) {
                rule.locked = false;
                rule.unlockAt = 0L;
                rule.totalMillis = 0L;
                changed = true;
                String pretty = prettyDimName(entry.getKey());
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("§a§l[DimLock] §e" + pretty + " §aendi ochildi!"),
                        false
                );
            }
        }
        if (changed) {
            config.save();
        }

        updateHud(server, now);
    }

    @SubscribeEvent
    public void onDimensionTravel(EntityTravelToDimensionEvent event) {
        String dimId = event.getDimension().location().toString();
        DimLockConfig.DimensionRule rule = config.getRule(dimId);
        if (!rule.locked) {
            return;
        }

        event.setCanceled(true);

        if (event.getEntity() instanceof ServerPlayer player) {
            long now = System.currentTimeMillis();
            Long prev = lastNoticeMillis.get(player.getUUID());
            if (prev == null || now - prev >= MESSAGE_COOLDOWN_MS) {
                lastNoticeMillis.put(player.getUUID(), now);
                String timeText = rule.unlockAt > now
                        ? formatDuration(rule.unlockAt - now)
                        : "Doimiy";
                String msg = config.blockedMessage
                        .replace("&", "§")
                        .replace("%dimension%", prettyDimName(dimId))
                        .replace("%time%", timeText);
                player.displayClientMessage(Component.literal(msg), true);
                player.sendSystemMessage(Component.literal(msg));
            }
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("dimlock")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("lock")
                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                        .executes(ctx -> {
                                            ServerLevel level = DimensionArgument.getDimension(ctx, "dimension");
                                            String dimId = level.dimension().location().toString();
                                            config.lockPermanent(dimId);
                                            updateHud(ctx.getSource().getServer(), System.currentTimeMillis());
                                            ctx.getSource().sendSuccess(
                                                    () -> Component.literal("§c" + dimId + " doimiy yopildi!"),
                                                    true
                                            );
                                            return 1;
                                        })
                                        .then(Commands.argument("duration", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerLevel level = DimensionArgument.getDimension(ctx, "dimension");
                                                    String dimId = level.dimension().location().toString();
                                                    String rawDuration = StringArgumentType.getString(ctx, "duration");
                                                    long millis = parseDurationMillis(rawDuration);
                                                    if (millis <= 0L) {
                                                        ctx.getSource().sendFailure(Component.literal(
                                                                "Noto'g'ri vaqt formati! Masalan: 30d, 12h, 45m, 1d12h"
                                                        ));
                                                        return 0;
                                                    }
                                                    config.lockTimed(dimId, millis);
                                                    updateHud(ctx.getSource().getServer(), System.currentTimeMillis());
                                                    ctx.getSource().sendSuccess(
                                                            () -> Component.literal("§c" + dimId + " §e" + formatDuration(millis) + " §cga yopildi!"),
                                                            true
                                                    );
                                                    return 1;
                                                }))))
                        .then(Commands.literal("unlock")
                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                        .executes(ctx -> {
                                            ServerLevel level = DimensionArgument.getDimension(ctx, "dimension");
                                            String dimId = level.dimension().location().toString();
                                            config.unlock(dimId);
                                            updateHud(ctx.getSource().getServer(), System.currentTimeMillis());
                                            ctx.getSource().sendSuccess(
                                                    () -> Component.literal("§a" + dimId + " ochildi!"),
                                                    true
                                            );
                                            return 1;
                                        })))
                        .then(Commands.literal("display")
                                .then(Commands.literal("bossbar").executes(ctx -> setDisplayMode(ctx.getSource().getServer(), ctx.getSource(), "bossbar")))
                                .then(Commands.literal("scoreboard").executes(ctx -> setDisplayMode(ctx.getSource().getServer(), ctx.getSource(), "scoreboard")))
                                .then(Commands.literal("off").executes(ctx -> setDisplayMode(ctx.getSource().getServer(), ctx.getSource(), "off"))))
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    MinecraftServer server = ctx.getSource().getServer();
                                    config.syncServerDimensions(server);
                                    long now = System.currentTimeMillis();
                                    StringBuilder sb = new StringBuilder("§e--- Dimensionlar holati ---");
                                    for (ResourceKey<Level> key : server.levelKeys()) {
                                        String dimId = key.location().toString();
                                        DimLockConfig.DimensionRule rule = config.getRule(dimId);
                                        String state;
                                        if (!rule.locked) {
                                            state = "§aOchiq";
                                        } else if (rule.unlockAt > now) {
                                            state = "§cYopiq §7(" + formatDuration(rule.unlockAt - now) + " qoldi)";
                                        } else {
                                            state = "§cYopiq (Doimiy)";
                                        }
                                        sb.append("\n§7- §f").append(dimId).append("§7: ").append(state);
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                                    return 1;
                                }))
                        .then(Commands.literal("reload")
                                .executes(ctx -> {
                                    config = DimLockConfig.load();
                                    config.syncServerDimensions(ctx.getSource().getServer());
                                    clearAllDisplays(ctx.getSource().getServer());
                                    updateHud(ctx.getSource().getServer(), System.currentTimeMillis());
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("§aDimLock konfiguratsiyasi qayta yuklandi!"),
                                            true
                                    );
                                    return 1;
                                }))
        );
    }

    private int setDisplayMode(MinecraftServer server, net.minecraft.commands.CommandSourceStack src, String mode) {
        config.displayMode = mode;
        config.save();
        clearAllDisplays(server);
        updateHud(server, System.currentTimeMillis());
        src.sendSuccess(() -> Component.literal("§aDimLock ko'rinishi: §f" + mode), true);
        return 1;
    }

    private void updateHud(MinecraftServer server, long now) {
        String mode = config.displayMode.toLowerCase(Locale.ROOT);
        if ("off".equals(mode)) {
            clearAllDisplays(server);
            return;
        }

        if ("scoreboard".equals(mode)) {
            clearBossBars();
            updateScoreboard(server, now);
            return;
        }

        // Default: bossbar
        clearScoreboard(server);
        updateBossBars(server, now);
    }

    private void updateBossBars(MinecraftServer server, long now) {
        Set<String> activeTimedDims = new HashSet<>();
        for (Map.Entry<String, DimLockConfig.DimensionRule> entry : config.dimensions.entrySet()) {
            DimLockConfig.DimensionRule rule = entry.getValue();
            if (rule.locked && rule.unlockAt > now) {
                String dimId = entry.getKey();
                activeTimedDims.add(dimId);
                long remaining = rule.unlockAt - now;
                float progress = rule.totalMillis > 0
                        ? Math.max(0.0F, Math.min(1.0F, (float) remaining / (float) rule.totalMillis))
                        : 1.0F;
                Component title = Component.literal(
                        "§e" + prettyDimName(dimId) + " §7— §f" + formatDuration(remaining)
                );
                ServerBossEvent bar = bossBars.computeIfAbsent(dimId, id -> {
                    ServerBossEvent created = new ServerBossEvent(
                            title,
                            BossEvent.BossBarColor.YELLOW,
                            BossEvent.BossBarOverlay.PROGRESS
                    );
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        created.addPlayer(p);
                    }
                    return created;
                });
                bar.setName(title);
                bar.setProgress(progress);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (!bar.getPlayers().contains(p)) {
                        bar.addPlayer(p);
                    }
                }
            }
        }

        Iterator<Map.Entry<String, ServerBossEvent>> it = bossBars.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ServerBossEvent> entry = it.next();
            if (!activeTimedDims.contains(entry.getKey())) {
                entry.getValue().removeAllPlayers();
                it.remove();
            }
        }
    }

    private void updateScoreboard(MinecraftServer server, long now) {
        ServerScoreboard scoreboard = server.getScoreboard();
        Objective obj = scoreboard.getObjective(OBJECTIVE_NAME);

        Set<String> newLines = new HashSet<>();
        int score = 15;
        for (Map.Entry<String, DimLockConfig.DimensionRule> entry : config.dimensions.entrySet()) {
            DimLockConfig.DimensionRule rule = entry.getValue();
            if (rule.locked && rule.unlockAt > now) {
                if (obj == null) {
                    obj = scoreboard.addObjective(
                            OBJECTIVE_NAME,
                            ObjectiveCriteria.DUMMY,
                            Component.literal("§6§lOchilish vaqti"),
                            ObjectiveCriteria.RenderType.INTEGER,
                            false,
                            null
                    );
                    scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, obj);
                }
                String line = "§e" + prettyDimName(entry.getKey()) + "§7: §f" + formatDuration(rule.unlockAt - now);
                newLines.add(line);
                ScoreAccess access = scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(line), obj);
                access.set(score--);
            }
        }

        if (newLines.isEmpty()) {
            clearScoreboard(server);
            return;
        }

        if (obj != null) {
            for (String oldLine : lastScoreboardLines) {
                if (!newLines.contains(oldLine)) {
                    scoreboard.resetSinglePlayerScore(ScoreHolder.forNameOnly(oldLine), obj);
                }
            }
        }
        lastScoreboardLines.clear();
        lastScoreboardLines.addAll(newLines);
    }

    private void clearAllDisplays(MinecraftServer server) {
        clearBossBars();
        clearScoreboard(server);
    }

    private void clearBossBars() {
        for (ServerBossEvent bar : bossBars.values()) {
            bar.removeAllPlayers();
        }
        bossBars.clear();
    }

    private void clearScoreboard(MinecraftServer server) {
        ServerScoreboard scoreboard = server.getScoreboard();
        Objective obj = scoreboard.getObjective(OBJECTIVE_NAME);
        if (obj != null) {
            scoreboard.removeObjective(obj);
        }
        lastScoreboardLines.clear();
    }

    private static long parseDurationMillis(String input) {
        Matcher matcher = DURATION_PART.matcher(input.trim());
        long total = 0L;
        int matchedLength = 0;
        while (matcher.find()) {
            matchedLength += matcher.group(0).length();
            long val = Long.parseLong(matcher.group(1));
            String unit = matcher.group(2).toLowerCase(Locale.ROOT);
            switch (unit) {
                case "s" -> total += val * 1_000L;
                case "m" -> total += val * 60_000L;
                case "h" -> total += val * 3_600_000L;
                case "d" -> total += val * 86_400_000L;
                case "w" -> total += val * 604_800_000L;
            }
        }
        return matchedLength == input.trim().length() ? total : 0L;
    }

    private static String formatDuration(long millis) {
        long totalSec = Math.max(1L, (millis + 999L) / 1000L);
        long days = totalSec / 86400L;
        long hours = (totalSec % 86400L) / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;
        if (days > 0) {
            return String.format("%dk %ds %dd", days, hours, minutes);
        }
        if (hours > 0) {
            return String.format("%ds %dd %dson", hours, minutes, seconds);
        }
        if (minutes > 0) {
            return String.format("%dd %dson", minutes, seconds);
        }
        return seconds + "son";
    }

    private static String prettyDimName(String dimId) {
        return switch (dimId) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "The End";
            default -> dimId;
        };
    }
}
