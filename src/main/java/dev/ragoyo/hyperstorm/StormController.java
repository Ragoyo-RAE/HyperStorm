package dev.ragoyo.hyperstorm;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

/**
 * Server-side storm state and commands.
 *
 * Rendering is deliberately not performed here. HyperStorm visuals must be
 * produced by its own client renderer (custom geometry/materials/shaders),
 * never by vanilla weather or vanilla particle effects.
 */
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
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado simulation started. Custom rendering is handled client-side."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stopTornado(ServerCommandSource source) {
        tornadoActive = false;
        tornadoWorld = null;
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado simulation stopped."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(ServerCommandSource source) {
        String message = "[HyperStorm] Storm: " + (stormActive ? "ON" : "OFF")
            + " | Tornado: " + (tornadoActive ? "ON" : "OFF");
        source.sendFeedback(() -> Text.literal(message), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Advances simulation state only. No vanilla particles or weather visuals. */
    public static void tick(MinecraftServer server) {
        ticks++;
        // Future storm dynamics (cell motion, rotation, intensity and lifecycle)
        // are advanced here and replicated to the custom client renderer.
    }

    public static boolean isStormActive() {
        return stormActive;
    }

    public static boolean isTornadoActive() {
        return tornadoActive;
    }

    public static Vec3d getTornadoCenter() {
        return tornadoCenter;
    }

    public static long getTicks() {
        return ticks;
    }

    public static void reset() {
        stormActive = false;
        tornadoActive = false;
        tornadoWorld = null;
        tornadoCenter = Vec3d.ZERO;
        ticks = 0;
    }
}
