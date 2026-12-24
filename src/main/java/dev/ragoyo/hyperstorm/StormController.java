package dev.ragoyo.hyperstorm;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

public final class StormController {
    private static boolean stormActive;
    private static boolean tornadoActive;
    private static ServerWorld tornadoWorld;
    private static Vec3d tornadoCenter = Vec3d.ZERO;
    private static long ticks;

    private StormController() {}

    public static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("hyperstorm")
                .then(net.minecraft.server.command.CommandManager.literal("storm")
                    .then(net.minecraft.server.command.CommandManager.literal("start").executes(context -> startStorm(context.getSource())))
                    .then(net.minecraft.server.command.CommandManager.literal("stop").executes(context -> stopStorm(context.getSource()))))
                .then(net.minecraft.server.command.CommandManager.literal("tornado")
                    .then(net.minecraft.server.command.CommandManager.literal("start").executes(context -> startTornado(context.getSource())))
                    .then(net.minecraft.server.command.CommandManager.literal("stop").executes(context -> stopTornado(context.getSource()))))
                .then(net.minecraft.server.command.CommandManager.literal("status").executes(context -> status(context.getSource())))
            )
        );
    }

    private static int startStorm(ServerCommandSource source) {
        stormActive = true;
        source.sendFeedback(() -> Text.literal("[HyperStorm] Storm simulation enabled."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stopStorm(ServerCommandSource source) {
        stormActive = false;
        source.sendFeedback(() -> Text.literal("[HyperStorm] Storm simulation disabled."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int startTornado(ServerCommandSource source) {
        tornadoWorld = source.getWorld();
        tornadoCenter = source.getPosition();
        tornadoActive = true;
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado visual started at your current position."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stopTornado(ServerCommandSource source) {
        tornadoActive = false;
        tornadoWorld = null;
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado visual stopped."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(ServerCommandSource source) {
        String message = "[HyperStorm] Storm: " + (stormActive ? "ON" : "OFF")
            + " | Tornado: " + (tornadoActive ? "ON" : "OFF");
        source.sendFeedback(() -> Text.literal(message), false);
        return Command.SINGLE_SUCCESS;
    }

    public static void tick(MinecraftServer server) {
        ticks++;
        if (stormActive && ticks % 8 == 0) {
            for (ServerWorld world : server.getWorlds()) {
                world.getPlayers().forEach(player -> {
                    double x = player.getX();
                    double y = player.getY() + 12.0;
                    double z = player.getZ();
                    world.spawnParticles(ParticleTypes.CLOUD, x, y, z, 5, 9.0, 2.0, 9.0, 0.015);
                    world.spawnParticles(ParticleTypes.SMOKE, x, y + 2.0, z, 2, 7.0, 1.0, 7.0, 0.005);
                });
            }
        }
        if (tornadoActive && tornadoWorld != null && ticks % 2 == 0) {
            double baseY = tornadoCenter.y;
            for (int i = 0; i < 18; i++) {
                double height = (i / 18.0) * 24.0;
                double radius = 1.2 + (height / 24.0) * 5.0;
                double angle = (ticks * 0.22) + (i * 0.72);
                double x = tornadoCenter.x + Math.cos(angle) * radius;
                double z = tornadoCenter.z + Math.sin(angle) * radius;
                tornadoWorld.spawnParticles(ParticleTypes.CLOUD, x, baseY + height, z, 2, 0.25, 0.35, 0.25, 0.02);
                if (i % 3 == 0) {
                    tornadoWorld.spawnParticles(ParticleTypes.LARGE_SMOKE, x, baseY + height, z, 1, 0.15, 0.2, 0.15, 0.01);
                }
            }
        }
    }

    public static void reset() {
        stormActive = false;
        tornadoActive = false;
        tornadoWorld = null;
        tornadoCenter = Vec3d.ZERO;
        ticks = 0;
    }
}
