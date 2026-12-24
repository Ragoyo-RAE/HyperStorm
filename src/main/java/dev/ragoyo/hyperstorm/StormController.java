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
import java.util.Random;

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
    private static final StormLifecycle lifecycle = new StormLifecycle();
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

    // Server-only random-walk navigation. Heading targets change at irregular
    // intervals, while bounded turning keeps the track continuous rather than
    // teleporting or making sharp, frame-to-frame direction changes.
    private static final Random motionRandom = new Random();
    private static double stormHeading;
    private static double stormTargetHeading;
    private static double stormSpeed = 1.0;
    private static long stormNextTurn;
    private static double tornadoHeading;
    private static double tornadoTargetHeading;
    private static double tornadoSpeed = 1.0;
    private static long tornadoNextTurn;

    private static final List<Debris> debris = new ArrayList<>();

    // Fragments are spawned from the exact block state removed by the damage pass.
    private record Debris(
        BlockDisplayEntity entity, double vx, double vy, double vz,
        double yawSpin, double pitchSpin, int age, int bounces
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
        stormHeading = Math.atan2(windZ, windX);
        stormTargetHeading = stormHeading + randomBetween(-Math.PI, Math.PI);
        stormSpeed = 0.82 + motionRandom.nextDouble() * 0.36;
        stormNextTurn = ticks + 60 + motionRandom.nextInt(100);
        windX = Math.cos(stormHeading);
        windZ = Math.sin(stormHeading);
        stormActive = true;
        lifecycle.start(ticks);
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
        tornadoHeading = Math.atan2(tornadoWindZ, tornadoWindX);
        tornadoTargetHeading = stormActive && stormWorld == tornadoWorld
            ? tornadoHeading + randomBetween(-0.75, 0.75)
            : tornadoHeading + randomBetween(-Math.PI, Math.PI);
        tornadoSpeed = 0.78 + motionRandom.nextDouble() * 0.48;
        tornadoNextTurn = ticks + 70 + motionRandom.nextInt(110);
        tornadoWindX = Math.cos(tornadoHeading);
        tornadoWindZ = Math.sin(tornadoHeading);
        tornadoActive = true;
        damagedBlocks = 0;
        StructuralDamageSimulator.clear();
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
        StructuralDamageSimulator.clear();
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
            if (lifecycle.tick(ticks, tornadoActive)) {
                stormActive = false;
                stormWorld = null;
                if (tornadoActive) {
                    tornadoActive = false;
                    tornadoWorld = null;
                    discardDebris();
                    StructuralDamageSimulator.clear();
                }
            }
        }
        if (tornadoActive && tornadoWorld != null) {
            advanceTornado();
            updateDebris();
            if (ticks % 10 == 0) {
                applyTornadoDamage();
                StructuralDamageSimulator.apply(tornadoWorld, tornadoCenter, tornadoEf, ticks);
            }
        }

        // Ten updates per second keeps moving volumes and their debris visually smooth
        // without sending a packet every simulation tick.
        if (ticks % 2 == 0) sync(server);
    }

    private static void advanceStorm() {
        // Pick a new destination heading and pace at irregular intervals. The
        // storm wanders over time, with smooth steering and modest speed variation.
        if (ticks >= stormNextTurn) {
            stormTargetHeading = stormHeading + randomBetween(-1.05, 1.05);
            stormSpeed = 0.72 + motionRandom.nextDouble() * 0.56;
            stormNextTurn = ticks + 90 + motionRandom.nextInt(190);
        }
        stormHeading = approachAngle(stormHeading, stormTargetHeading, 0.0038);
        windX = Math.cos(stormHeading);
        windZ = Math.sin(stormHeading);
        double gentleMeander = Math.sin(ticks * 0.0031) * 0.0018;
        stormCenter = stormCenter.add(
            windX * STORM_DRIFT * stormSpeed - windZ * gentleMeander,
            0.0,
            windZ * STORM_DRIFT * stormSpeed + windX * gentleMeander
        );
    }

    private static void advanceTornado() {
        boolean followsSupercell = stormActive && stormWorld == tornadoWorld;
        if (ticks >= tornadoNextTurn) {
            // When a supercell exists, the tornado generally travels with it but
            // can deviate and recurve. Without one, it follows its own random track.
            double baseHeading = followsSupercell ? Math.atan2(windZ, windX) : tornadoHeading;
            double spread = followsSupercell ? 1.05 : 1.45;
            tornadoTargetHeading = baseHeading + randomBetween(-spread, spread);
            tornadoSpeed = 0.68 + motionRandom.nextDouble() * 0.68;
            tornadoNextTurn = ticks + 65 + motionRandom.nextInt(145);
        }
        double maxTurn = 0.010 + tornadoEf * 0.0012;
        tornadoHeading = approachAngle(tornadoHeading, tornadoTargetHeading, maxTurn);
        double directionX = Math.cos(tornadoHeading);
        double directionZ = Math.sin(tornadoHeading);
        double crossX = -directionZ;
        double crossZ = directionX;
        double lateralSway = Math.sin(ticks * 0.009 + tornadoHeading * 2.0)
            * (0.002 + tornadoEf * 0.0010);
        double intensityDrift = TORNADO_DRIFT * (0.78 + tornadoEf * 0.12) * tornadoSpeed;
        tornadoCenter = tornadoCenter.add(
            directionX * intensityDrift + crossX * lateralSway,
            0.0,
            directionZ * intensityDrift + crossZ * lateralSway
        );
        tornadoWindX = directionX;
        tornadoWindZ = directionZ;
    }

    private static double randomBetween(double minimum, double maximum) {
        return minimum + motionRandom.nextDouble() * (maximum - minimum);
    }

    private static double approachAngle(double current, double target, double maxStep) {
        double difference = Math.atan2(Math.sin(target - current), Math.cos(target - current));
        return current + Math.max(-maxStep, Math.min(maxStep, difference));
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
            // Include the structure below its roofline as well as exposed roof pieces.
            // The heightmap often returns the roof itself, not the terrain beneath it.
            for (int dy = 0; dy < 27; dy++) {
                int y = surfaceY - 23 + dy;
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
                double heightFactor = dy >= 20 ? 1.0 : Math.max(0.30, 0.42 + dy * 0.029);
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

    static void spawnDamageFragment(ServerWorld world, BlockPos source, BlockState state, double radialAngle) {
        // Bound entity count; discard the oldest visual fragment before adding another.
        if (debris.size() >= 96) {
            Debris oldest = debris.remove(0);
            if (!oldest.entity().isRemoved()) oldest.entity().discard();
        }
        BlockDisplayEntity display = EntityType.BLOCK_DISPLAY.create(world);
        if (display == null) return;
        NbtCompound nbt = new NbtCompound();
        nbt.put("block_state", NbtHelper.fromBlockState(state));
        display.readNbt(nbt);
        display.setNoGravity(true); // Motion is integrated explicitly below.
        display.setInvulnerable(true);
        display.setSilent(true);
        display.addCommandTag("hyperstorm_debris");
        display.setPosition(source.getX() + 0.5, source.getY() + 0.5, source.getZ() + 0.5);

        double outward = 0.045 + tornadoEf * 0.014;
        double tangent = 0.060 + tornadoEf * 0.020;
        double vx = Math.cos(radialAngle) * outward - tornadoWindZ * tangent;
        double vz = Math.sin(radialAngle) * outward + tornadoWindX * tangent;
        double vy = 0.11 + tornadoEf * 0.052 + ((source.getY() * 31L + ticks) & 7L) * 0.010;
        double spinSign = (((source.getX() ^ source.getZ()) & 1) == 0) ? 1.0 : -1.0;
        double yawSpin = spinSign * (7.0 + tornadoEf * 2.2);
        double pitchSpin = -spinSign * (4.0 + tornadoEf * 1.4);
        if (world.spawnEntity(display)) {
            debris.add(new Debris(display, vx, vy, vz, yawSpin, pitchSpin, 0, 0));
        }
    }

    private static void updateDebris() {
        for (int index = debris.size() - 1; index >= 0; index--) {
            Debris fragment = debris.get(index);
            BlockDisplayEntity entity = fragment.entity();
            ServerWorld world = tornadoWorld;
            if (entity.isRemoved() || world == null || fragment.age() >= 160) {
                if (!entity.isRemoved()) entity.discard();
                debris.remove(index);
                continue;
            }

            double px = entity.getX() - tornadoCenter.x;
            double pz = entity.getZ() - tornadoCenter.z;
            double radialDistance = Math.sqrt(px * px + pz * pz);
            double invRadius = radialDistance < 0.001 ? 0.0 : 1.0 / radialDistance;
            double radialX = px * invRadius;
            double radialZ = pz * invRadius;
            double tangentialX = -radialZ;
            double tangentialZ = radialX;

            // A vortex has inward pull and tangential circulation; the background
            // storm wind advects fragments down-track. Updraft weakens away from core.
            double coreFalloff = Math.max(0.0, 1.0 - radialDistance / (12.0 + tornadoEf * 2.5));
            double swirl = (0.0018 + tornadoEf * 0.00065) * coreFalloff;
            double inflow = (0.0008 + tornadoEf * 0.00035) * coreFalloff;
            double windPush = 0.0007 + tornadoEf * 0.00032;
            double vx = fragment.vx() * 0.992 + tornadoWindX * windPush
                + tangentialX * swirl - radialX * inflow;
            double vz = fragment.vz() * 0.992 + tornadoWindZ * windPush
                + tangentialZ * swirl - radialZ * inflow;
            double vy = fragment.vy() - 0.0095 + coreFalloff * (0.0018 + tornadoEf * 0.0007);

            // Prevent numerical runaway while allowing EF5 fragments to travel farther.
            double horizontalSpeed = Math.sqrt(vx * vx + vz * vz);
            double maxSpeed = 0.24 + tornadoEf * 0.055;
            if (horizontalSpeed > maxSpeed) {
                double scale = maxSpeed / horizontalSpeed;
                vx *= scale;
                vz *= scale;
            }
            vy = Math.max(-0.28, Math.min(0.34 + tornadoEf * 0.025, vy));

            double x = entity.getX() + vx;
            double y = entity.getY() + vy;
            double z = entity.getZ() + vz;
            int bx = (int) Math.floor(x);
            int by = (int) Math.floor(y);
            int bz = (int) Math.floor(z);
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)
                || by < world.getBottomY() || by >= world.getTopY()) {
                entity.discard();
                debris.remove(index);
                continue;
            }

            int bounces = fragment.bounces();
            BlockPos collisionPos = new BlockPos(bx, by, bz);
            BlockState obstacle = world.getBlockState(collisionPos);
            if (!obstacle.getCollisionShape(world, collisionPos).isEmpty()) {
                // Approximate fragment-vs-voxel collision: reflect horizontal travel
                // and damp it rather than letting a display pass through solid walls.
                vx = -vx * 0.38;
                vz = -vz * 0.38;
                vy = Math.max(0.035, Math.abs(vy) * 0.28);
                x = entity.getX() + vx;
                y = entity.getY() + vy;
                z = entity.getZ() + vz;
                bounces++;
            }

            int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING, bx, bz);
            if (y <= ground + 0.08) {
                y = ground + 0.08;
                vy = Math.abs(vy) * 0.24;
                vx *= 0.68;
                vz *= 0.68;
                bounces++;
            }

            entity.setPosition(x, y, z);
            entity.setYaw(entity.getYaw() + (float) fragment.yawSpin());
            entity.setPitch(entity.getPitch() + (float) fragment.pitchSpin());
            double spinDamping = bounces > fragment.bounces() ? 0.84 : 0.996;
            debris.set(index, new Debris(entity, vx, vy, vz,
                fragment.yawSpin() * spinDamping,
                fragment.pitchSpin() * spinDamping,
                fragment.age() + 1, bounces));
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
                tornadoEf, ticks, lifecycle.phase().ordinal(), lifecycle.progress(),
                lifecycle.mesocycloneRotation(), lifecycle.tornadoPotential()
            ));
        }
    }


    /**
     * Returns a warning signal for a siren at this position. A live tornado
     * triggers within 160 blocks; a strongly organised, tornado-capable
     * supercell triggers within 180 blocks before tornadogenesis.
     */
    public static float warningSignal(ServerWorld world, BlockPos pos) {
        double px = pos.getX() + 0.5;
        double pz = pos.getZ() + 0.5;
        if (tornadoActive && tornadoWorld == world) {
            double dx = tornadoCenter.x - px;
            double dz = tornadoCenter.z - pz;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance <= 160.0) return (float)Math.max(0.05, 1.0 - distance / 180.0);
        }
        if (stormActive && stormWorld == world) {
            float potential = lifecycle.tornadoPotential();
            if (potential >= 0.22f) {
                double dx = stormCenter.x - px;
                double dz = stormCenter.z - pz;
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance <= 180.0) return potential * (float)(1.0 - distance / 200.0);
            }
        }
        return 0.0f;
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
        stormHeading = 0.0;
        stormTargetHeading = 0.0;
        stormSpeed = 1.0;
        stormNextTurn = 0;
        tornadoHeading = 0.0;
        tornadoTargetHeading = 0.0;
        tornadoSpeed = 1.0;
        tornadoNextTurn = 0;
        tornadoEf = 2;
        damagedBlocks = 0;
        ticks = 0;
        lifecycle.start(0L);
        sync(server);
    }
}
