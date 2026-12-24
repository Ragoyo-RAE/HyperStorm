package dev.ragoyo.hyperstorm;

import com.mojang.brigadier.Command;
import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-authoritative storm motion, network state and orbiting rendered debris.
 * The storm and tornado travel through the world; clients only render synced state.
 */
public final class StormController {
    private static boolean stormActive;
    private static boolean tornadoActive;
    private static ServerWorld stormWorld;
    private static ServerWorld tornadoWorld;
    private static Vec3d stormCenter = Vec3d.ZERO;
    private static Vec3d tornadoCenter = Vec3d.ZERO;
    private static long ticks;

    // Unit horizontal wind vector. Drift rates are blocks per server tick.
    private static double windX = 1.0;
    private static double windZ = 0.0;
    private static double tornadoWindX = 1.0;
    private static double tornadoWindZ = 0.0;
    private static final double STORM_DRIFT = 0.014;
    private static final double TORNADO_DRIFT = 0.038;

    private static final List<Debris> debris = new ArrayList<>();

    private record Debris(
        BlockDisplayEntity entity, double radius, double phase, double height, double speed
    ) {}

    private StormController() {}

    public static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("hyperstorm")
                .then(net.minecraft.server.command.CommandManager.literal("storm")
                    .then(net.minecraft.server.command.CommandManager.literal("start")
                        .executes(context -> startStorm(context.getSource())))
                    .then(net.minecraft.server.command.CommandManager.literal("stop")
                        .executes(context -> stopStorm(context.getSource()))))
                .then(net.minecraft.server.command.CommandManager.literal("tornado")
                    .then(net.minecraft.server.command.CommandManager.literal("start")
                        .executes(context -> startTornado(context.getSource())))
                    .then(net.minecraft.server.command.CommandManager.literal("stop")
                        .executes(context -> stopTornado(context.getSource()))))
                .then(net.minecraft.server.command.CommandManager.literal("status")
                    .executes(context -> status(context.getSource())))));
    }

    private static int startStorm(ServerCommandSource source) {
        stormWorld = source.getWorld();
        stormCenter = source.getPosition();
        double heading = (ticks * 0.017453292519943295 + 1.137) % (Math.PI * 2.0);
        windX = Math.cos(heading);
        windZ = Math.sin(heading);
        stormActive = true;
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal(
            "[HyperStorm] Supercell started; it will drift with its own wind field."
        ), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stopStorm(ServerCommandSource source) {
        stormActive = false;
        stormWorld = null;
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal("[HyperStorm] Storm stopped."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int startTornado(ServerCommandSource source) {
        if (tornadoActive) discardDebris();
        tornadoWorld = source.getWorld();
        tornadoCenter = source.getPosition();
        tornadoWindX = stormActive && stormWorld == tornadoWorld ? windX : Math.cos(ticks * 0.013 + 0.73);
        tornadoWindZ = stormActive && stormWorld == tornadoWorld ? windZ : Math.sin(ticks * 0.013 + 0.73);
        tornadoActive = true;
        createDebris(tornadoWorld);
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal(
            "[HyperStorm] Tornado started with a moving track and orbiting block debris."
        ), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int stopTornado(ServerCommandSource source) {
        tornadoActive = false;
        tornadoWorld = null;
        discardDebris();
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado stopped."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal(
            "[HyperStorm] Storm: " + (stormActive ? "ON" : "OFF")
                + " | Tornado: " + (tornadoActive ? "ON" : "OFF")
                + " | Debris blocks: " + debris.size()
                + " | Wind: " + String.format(java.util.Locale.ROOT, "%.2f, %.2f", windX, windZ)
        ), false);
        return Command.SINGLE_SUCCESS;
    }

    public static void tick(MinecraftServer server) {
        ticks++;

        if (stormActive && stormWorld != null) {
            advanceStorm();
        }
        if (tornadoActive && tornadoWorld != null) {
            advanceTornado();
            if (ticks % 2 == 0) updateDebris();
        }

        // Ten updates per second keeps moving volumes and their debris visually smooth
        // without sending a packet every simulation tick.
        if (ticks % 2 == 0) sync(server);
    }

    private static void advanceStorm() {
        // Very slow heading drift gives the storm a gently curving track rather than
        // moving as a perfectly straight, artificial box.
        double heading = Math.atan2(windZ, windX) + Math.sin(ticks * 0.0017) * 0.00055;
        windX = Math.cos(heading);
        windZ = Math.sin(heading);
        stormCenter = stormCenter.add(windX * STORM_DRIFT, 0.0, windZ * STORM_DRIFT);
    }

    private static void advanceTornado() {
        double directionX = stormActive && stormWorld == tornadoWorld ? windX : tornadoWindX;
        double directionZ = stormActive && stormWorld == tornadoWorld ? windZ : tornadoWindZ;
        double crossX = -directionZ;
        double crossZ = directionX;
        double lateralSway = Math.sin(ticks * 0.009) * 0.006;
        tornadoCenter = tornadoCenter.add(
            directionX * TORNADO_DRIFT + crossX * lateralSway,
            0.0,
            directionZ * TORNADO_DRIFT + crossZ * lateralSway
        );
        tornadoWindX = directionX;
        tornadoWindZ = directionZ;
    }

    private static void createDebris(ServerWorld world) {
        BlockState[] states = {
            Blocks.OAK_LOG.getDefaultState(), Blocks.OAK_LEAVES.getDefaultState(),
            Blocks.OAK_LEAVES.getDefaultState(), Blocks.OAK_LEAVES.getDefaultState(),
            Blocks.SPRUCE_LOG.getDefaultState(), Blocks.SPRUCE_LEAVES.getDefaultState(),
            Blocks.SPRUCE_LEAVES.getDefaultState(), Blocks.SPRUCE_LEAVES.getDefaultState(),
            Blocks.BIRCH_LOG.getDefaultState(), Blocks.BIRCH_LEAVES.getDefaultState(),
            Blocks.BIRCH_LEAVES.getDefaultState(), Blocks.BIRCH_LEAVES.getDefaultState(),
            Blocks.COBBLESTONE.getDefaultState(), Blocks.MOSS_BLOCK.getDefaultState(),
            Blocks.DIRT.getDefaultState(), Blocks.GRAVEL.getDefaultState(),
            Blocks.OAK_PLANKS.getDefaultState(), Blocks.SPRUCE_PLANKS.getDefaultState(),
            Blocks.STONE.getDefaultState(), Blocks.COARSE_DIRT.getDefaultState()
        };

        for (int index = 0; index < states.length; index++) {
            BlockDisplayEntity display = EntityType.BLOCK_DISPLAY.create(world);
            if (display == null) continue;

            NbtCompound nbt = new NbtCompound();
            nbt.put("block_state", NbtHelper.fromBlockState(states[index]));
            display.readNbt(nbt);
            display.setNoGravity(true);
            display.setInvulnerable(true);
            display.setSilent(true);
            display.addCommandTag("hyperstorm_debris");

            double phase = Math.PI * 2.0 * index / states.length;
            double radius = 2.8 + (index % 5) * 1.15;
            double height = 0.8 + (index % 6) * 0.7;
            double speed = 0.018 + (index % 4) * 0.002;
            display.setPosition(
                tornadoCenter.x + Math.cos(phase) * radius,
                tornadoCenter.y + height,
                tornadoCenter.z + Math.sin(phase) * radius
            );
            if (world.spawnEntity(display)) {
                debris.add(new Debris(display, radius, phase, height, speed));
            }
        }
    }

    private static void updateDebris() {
        for (Debris fragment : debris) {
            if (fragment.entity().isRemoved()) continue;

            double angle = fragment.phase() + ticks * fragment.speed();
            double radius = fragment.radius() + Math.sin(ticks * 0.035 + fragment.phase()) * 0.65;
            double height = tornadoCenter.y + fragment.height()
                + Math.sin(ticks * 0.055 + fragment.phase() * 2.0) * 0.8;
            fragment.entity().setPosition(
                tornadoCenter.x + Math.cos(angle) * radius,
                height,
                tornadoCenter.z + Math.sin(angle) * radius
            );
            fragment.entity().setYaw((float) Math.toDegrees(angle));
        }
    }

    private static void discardDebris() {
        for (Debris fragment : debris) {
            if (!fragment.entity().isRemoved()) fragment.entity().discard();
        }
        debris.clear();
    }

    private static void sync(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            boolean playerStorm = stormActive && player.getServerWorld() == stormWorld;
            boolean playerTornado = tornadoActive && player.getServerWorld() == tornadoWorld;
            double playerWindX = playerStorm ? windX : (playerTornado ? tornadoWindX : 1.0);
            double playerWindZ = playerStorm ? windZ : (playerTornado ? tornadoWindZ : 0.0);
            ServerPlayNetworking.send(player, new StormStatePayload(
                playerStorm, playerTornado,
                stormCenter.x, stormCenter.y, stormCenter.z,
                tornadoCenter.x, tornadoCenter.y, tornadoCenter.z,
                (float) playerWindX, (float) playerWindZ, ticks
            ));
        }
    }

    public static void reset(MinecraftServer server) {
        discardDebris();
        stormActive = false;
        tornadoActive = false;
        stormWorld = null;
        tornadoWorld = null;
        stormCenter = Vec3d.ZERO;
        tornadoCenter = Vec3d.ZERO;
        windX = 1.0;
        windZ = 0.0;
        tornadoWindX = 1.0;
        tornadoWindZ = 0.0;
        ticks = 0;
        sync(server);
    }
}
