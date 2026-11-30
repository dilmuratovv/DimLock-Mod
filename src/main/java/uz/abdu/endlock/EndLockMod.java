package uz.abdu.endlock;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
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
        this.lastNoticeMillis.clear();
    }

    @SubscribeEvent
    public void onDimensionTravel(EntityTravelToDimensionEvent event) {
        if (!config.endLocked) {
            return;
        }
        if (!Level.END.equals(event.getDimension())) {
            return;
        }

        event.setCanceled(true);

        if (event.getEntity() instanceof ServerPlayer player) {
            long now = System.currentTimeMillis();
            Long prev = lastNoticeMillis.get(player.getUUID());
            if (prev == null || now - prev >= MESSAGE_COOLDOWN_MS) {
                lastNoticeMillis.put(player.getUUID(), now);
                String msg = config.blockedMessage.replace('&', '§');
                player.displayClientMessage(Component.literal(msg), true);
                player.sendSystemMessage(Component.literal(msg));
            }
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("endlock")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("lock")
                                .executes(ctx -> {
                                    config.endLocked = true;
                                    config.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§cThe End yopildi!"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("unlock")
                                .executes(ctx -> {
                                    config.endLocked = false;
                                    config.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§aThe End ochildi!"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("status")
                                .executes(ctx -> {
                                    String state = config.endLocked ? "§cYopiq" : "§aOchiq";
                                    ctx.getSource().sendSuccess(() -> Component.literal("§eThe End holati: " + state), false);
                                    return 1;
                                }))
                        .then(Commands.literal("reload")
                                .executes(ctx -> {
                                    config = EndLockConfig.load();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§aEndLock konfiguratsiyasi qayta yuklandi!"), true);
                                    return 1;
                                }))
        );
    }
}
