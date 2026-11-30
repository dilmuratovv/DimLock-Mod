package uz.abdu.endlock;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod(EndLockMod.MODID)
public class EndLockMod {
    public static final String MODID = "endlock";
    private static final long MESSAGE_COOLDOWN_MS = 3_000L;

    private EndLockConfig config;
    private final Map<UUID, Long> lastNoticeMillis = new ConcurrentHashMap<>();

    public EndLockMod() {
        this.config = EndLockConfig.load();
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        this.config = EndLockConfig.load();
        this.config.syncServerDimensions(event.getServer());
        this.lastNoticeMillis.clear();
    }

    @SubscribeEvent
    public void onDimensionTravel(EntityTravelToDimensionEvent event) {
        String dimId = event.getDimension().location().toString();
        if (!config.isLocked(dimId)) {
            return;
        }

        event.setCanceled(true);

        if (event.getEntity() instanceof ServerPlayer player) {
            long now = System.currentTimeMillis();
            Long prev = lastNoticeMillis.get(player.getUUID());
            if (prev == null || now - prev >= MESSAGE_COOLDOWN_MS) {
                lastNoticeMillis.put(player.getUUID(), now);
                String msg = config.blockedMessage
                        .replace("&", "§")
                        .replace("%dimension%", dimId);
                player.displayClientMessage(Component.literal(msg), true);
                player.sendSystemMessage(Component.literal(msg));
            }
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(buildCommand("dimlock"));
        event.getDispatcher().register(buildCommand("endlock"));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildCommand(String rootName) {
        return Commands.literal(rootName)
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("lock")
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(ctx -> {
                                    ServerLevel level = DimensionArgument.getDimension(ctx, "dimension");
                                    String dimId = level.dimension().location().toString();
                                    config.setLocked(dimId, true);
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("§c" + dimId + " yopildi!"),
                                            true
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("unlock")
                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                .executes(ctx -> {
                                    ServerLevel level = DimensionArgument.getDimension(ctx, "dimension");
                                    String dimId = level.dimension().location().toString();
                                    config.setLocked(dimId, false);
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("§a" + dimId + " ochildi!"),
                                            true
                                    );
                                    return 1;
                                })))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            config.syncServerDimensions(server);
                            StringBuilder sb = new StringBuilder("§e--- Dimensionlar holati ---");
                            for (ResourceKey<Level> key : server.levelKeys()) {
                                String dimId = key.location().toString();
                                String state = config.isLocked(dimId) ? "§cYopiq" : "§aOchiq";
                                sb.append("\n§7- §f").append(dimId).append("§7: ").append(state);
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                            return 1;
                        }))
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            config = EndLockConfig.load();
                            config.syncServerDimensions(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("§aDimension lock konfiguratsiyasi qayta yuklandi!"),
                                    true
                            );
                            return 1;
                        }));
    }
}
