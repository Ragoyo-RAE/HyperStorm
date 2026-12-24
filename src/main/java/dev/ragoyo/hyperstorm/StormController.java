package dev.ragoyo.hyperstorm;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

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
    private static int tornadoEf = 2;
    private static long damagedBlocks;
    private static final float[] EF_WIND_MPH = {75, 98, 123, 150, 183, 220};
    private static final float[] EF_PRESSURE_HPA = {4, 8, 14, 22, 32, 45};

    // Unit horizontal wind vector. Drift rates are blocks per server tick.
    private static double windX = 1.0;
    private static double windZ = 0.0;
    private static double tornadoWindX = 1.0;
    private static double tornadoWindZ = 0.0;
    private static final double STORM_DRIFT = 0.014;
    private static final double TORNADO_DRIFT = 0.038;

    private static final List<Debris> debris = new ArrayList<>();

    // Fragments are spawned from the exact block state removed by the damage pass.
    private record Debris(
        BlockDisplayEntity entity, double vx, double vy, double vz,
        double spin, int age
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
                        .executes(context -> stopTornado(context.getSource())))
                    .then(net.minecraft.server.command.CommandManager.literal("intensity")
                        .then(net.minecraft.server.command.CommandManager.argument(
                            "ef", IntegerArgumentType.integer(0, 5))
                            .executes(context -> setIntensity(context.getSource(),
                                IntegerArgumentType.getInteger(context, "ef"))))))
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
        damagedBlocks = 0;
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal(
            "[HyperStorm] Tornado started at EF" + tornadoEf + " with a moving track and damage field."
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

    private static int setIntensity(ServerCommandSource source, int ef) {
        tornadoEf = ef;
        sync(source.getServer());
        source.sendFeedback(() -> Text.literal("[HyperStorm] Tornado set to EF" + ef
            + " | estimated wind " + Math.round(EF_WIND_MPH[ef]) + " mph"
            + " | pressure deficit " + EF_PRESSURE_HPA[ef] + " hPa."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(ServerCommandSource source) {
        int ef = tornadoEf;
        source.sendFeedback(() -> Text.literal(
            "[HyperStorm] Storm: " + (stormActive ? "ON" : "OFF")
                + " | Tornado: " + (tornadoActive ? "ON" : "OFF")
                + " | EF: " + ef + " | Wind estimate: " + Math.round(EF_WIND_MPH[ef]) + " mph"
                + " | Pressure deficit: " + EF_PRESSURE_HPA[ef] + " hPa"
                + " | Debris: " + debris.size() + " | Damaged blocks: " + damagedBlocks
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
            if (ticks % 10 == 0) applyTornadoDamage();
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
        double lateralSway = Math.sin(ticks * 0.009) * (0.003 + tornadoEf * 0.0012);
        double intensityDrift = TORNADO_DRIFT * (0.78 + tornadoEf * 0.12);
        tornadoCenter = tornadoCenter.add(
            directionX * intensityDrift + crossX * lateralSway,
            0.0,
            directionZ * intensityDrift + crossZ * lateralSway
        );
        tornadoWindX = directionX;
        tornadoWindZ = directionZ;
    }

    private static void applyTornadoDamage() {
        ServerWorld world = tornadoWorld;
        if (world == null) return;
        int rays = 18 + tornadoEf * 5;
        double chance = 0.035 + tornadoEf * 0.095;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int ray = 0; ray < rays; ray++) {
            double angle = Math.PI * 2.0 * ray / rays + ticks * (0.013 + tornadoEf * 0.0015);
            // Irregular, widening damage swath rather than a perfect circular cut-out.
            double radius = 3.0 + ((ray * 7 + (int) (ticks / 10)) % (9 + tornadoEf * 3));
            int x = (int) Math.floor(tornadoCenter.x + Math.cos(angle) * radius);
            int z = (int) Math.floor(tornadoCenter.z + Math.sin(angle) * radius);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            int surfaceY = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
            for (int dy = 0; dy < 16; dy++) {
                int y = surfaceY - 1 + dy;
                if (y < world.getBottomY() || y >= world.getTopY()) continue;
                pos.set(x, y, z);
                BlockState state = world.getBlockState(pos);
                String path = Registries.BLOCK.getId(state.getBlock()).getPath();
                boolean leaves = state.isIn(BlockTags.LEAVES);
                boolean timber = state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.PLANKS);
                boolean fabric = state.isIn(BlockTags.WOOL) || path.contains("carpet");
                boolean glassLike = isGlassLike(state);
                boolean lightStructure = path.contains("fence") || path.contains("gate")
                    || path.contains("door") || path.contains("trapdoor")
                    || path.contains("sign") || path.contains("banner")
                    || path.contains("scaffolding");
                boolean roofOrWall = path.contains("slab") || path.contains("stairs")
                    || path.contains("wall") || path.contains("pane");
                if (!(leaves || timber || fabric || glassLike || lightStructure || roofOrWall)) continue;
                float hardness = state.getHardness(world, pos);
                if (hardness < 0 || hardness > 2.5f + tornadoEf * 2.2f) continue;
                double heightFactor = dy <= 2 ? 1.0 : Math.max(0.18, 1.0 - dy * 0.052);
                double materialFactor = leaves ? 1.65 : glassLike ? 1.8
                    : fabric ? 1.5 : lightStructure ? 1.35 : roofOrWall ? 0.82 : 1.0;
                double hardnessFactor = 1.0 / (1.0 + Math.max(0.0, hardness) * 0.22);
                double localChance = Math.min(0.88,
                    chance * heightFactor * materialFactor * hardnessFactor);
                long hash = (long) x * 341873128712L ^ (long) y * 132897987541L
                    ^ (long) z * 42317861L ^ ticks * 0x9E3779B97F4A7C15L;
                double roll = ((hash >>> 11) & 0x1FFFFF) / (double) 0x200000;
                if (roll < localChance) {
                    BlockState brokenState = state;
                    if (world.breakBlock(pos, true)) {
                        damagedBlocks++;
                        if (((hash >>> 29) & 3L) != 0L) {
                            spawnDamageFragment(world, pos, brokenState, angle);
                        }
                    }
                }
            }
        }
    }

    /**
     * 1.21.1 does not expose the newer GLASS/GLASS_PANES BlockTags constants.
     * Resolve glass-like blocks by their registry path instead, which also covers
     * stained/tinted glass and glass panes without depending on optional mod tags.
     */
    private static boolean isGlassLike(BlockState state) {
        String path = Registries.BLOCK.getId(state.getBlock()).getPath();
        return path.contains("glass");
    }

    private static void spawnDamageFragment(ServerWorld world, BlockPos source, BlockState state, double radialAngle) {
        if (debris.size() >= 72) {
            Debris oldest = debris.remove(0);
            if (!oldest.entity().isRemoved()) oldest.entity().discard();
        }
        BlockDisplayEntity display = EntityType.BLOCK_DISPLAY.create(world);
        if (display == null) return;
        NbtCompound nbt = new NbtCompound();
        nbt.put("block_state", NbtHelper.fromBlockState(state));
        display.readNbt(nbt);
        display.setNoGravity(true);
        display.setInvulnerable(true);
        display.setSilent(true);
        display.addCommandTag("hyperstorm_debris");
        display.setPosition(source.getX() + 0.5, source.getY() + 0.5, source.getZ() + 0.5);

        double outward = 0.055 + tornadoEf * 0.018;
        double tangent = 0.075 + tornadoEf * 0.022;
        double vx = Math.cos(radialAngle) * outward - tornadoWindZ * tangent;
        double vz = Math.sin(radialAngle) * outward + tornadoWindX * tangent;
        double vy = 0.10 + tornadoEf * 0.055 + ((source.getY() * 31L + ticks) & 7L) * 0.012;
        double spin = (0.12 + tornadoEf * 0.045) * (((source.getX() ^ source.getZ()) & 1) == 0 ? 1 : -1);
        if (world.spawnEntity(display)) debris.add(new Debris(display, vx, vy, vz, spin, 0));
    }

    private static void updateDebris() {
        for (int index = debris.size() - 1; index >= 0; index--) {
            Debris fragment = debris.get(index);
            BlockDisplayEntity entity = fragment.entity();
            if (entity.isRemoved() || fragment.age() >= 100) {
                if (!entity.isRemoved()) entity.discard();
                debris.remove(index);
                continue;
            }
            double windPush = 0.0015 + tornadoEf * 0.00065;
            double vx = fragment.vx() * 0.985 + tornadoWindX * windPush;
            double vz = fragment.vz() * 0.985 + tornadoWindZ * windPush;
            double vy = fragment.vy() - 0.012;
            double x = entity.getX() + vx;
            double y = entity.getY() + vy;
            double z = entity.getZ() + vz;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            if (entity.getWorld().isChunkLoaded(bx >> 4, bz >> 4)) {
                int ground = tornadoWorld.getTopY(Heightmap.Type.MOTION_BLOCKING, bx, bz);
                if (y <= ground + 0.05) {
                    y = ground + 0.05;
                    vy = Math.abs(vy) * 0.22;
                    vx *= 0.72;
                    vz *= 0.72;
                }
            }
            entity.setPosition(x, y, z);
            entity.setYaw(entity.getYaw() + (float) Math.toDegrees(fragment.spin()));
            debris.set(index, new Debris(entity, vx, vy, vz, fragment.spin() * 0.992, fragment.age() + 1));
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
                (float) playerWindX, (float) playerWindZ,
                playerTornado ? EF_WIND_MPH[tornadoEf] : (playerStorm ? 65.0f : 0.0f),
                playerTornado ? EF_PRESSURE_HPA[tornadoEf] : (playerStorm ? 4.0f : 0.0f),
                tornadoEf, ticks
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
        tornadoEf = 2;
        damagedBlocks = 0;
        ticks = 0;
        sync(server);
    }
}
