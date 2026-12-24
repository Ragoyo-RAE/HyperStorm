package dev.ragoyo.hyperstorm;

import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Stateful progressive structural damage with local support-load transfer. */
final class StructuralDamageSimulator {
    private static final Map<BlockPos, Float> INTEGRITY = new HashMap<>();
    private static final Map<BlockPos, BlockState> ORIGINAL = new HashMap<>();
    private static final int MAX_TRACKED = 4096;
    private StructuralDamageSimulator() {}
    static void clear() { INTEGRITY.clear(); ORIGINAL.clear(); }

    static void apply(ServerWorld world, Vec3d center, int ef, long tick) {
        if (world == null) return;
        int samples = 22 + ef * 7;
        double radiusMax = 5.5 + ef * 2.2;
        Set<BlockPos> candidates = new HashSet<>();
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        for (int i = 0; i < samples; i++) {
            double angle = Math.PI * 2.0 * i / samples + tick * .009;
            double radius = radiusMax * (.42 + .58 * ((i * 17 % 23) / 22.0));
            int x = (int)Math.floor(center.x + Math.cos(angle) * radius);
            int z = (int)Math.floor(center.z + Math.sin(angle) * radius);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
            for (int dy = -17; dy <= 2; dy++) {
                int y = top + dy;
                if (y <= world.getBottomY() || y >= world.getTopY()) continue;
                cursor.set(x, y, z);
                if (isStructural(world.getBlockState(cursor))) candidates.add(cursor.toImmutable());
            }
        }

        Map<BlockPos, Float> stress = new HashMap<>();
        for (BlockPos pos : candidates) {
            BlockState state = world.getBlockState(pos);
            int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING, pos.getX(), pos.getZ());
            double exposure = Math.max(.35, Math.min(1.55, .55 + (pos.getY() - (surface - 17)) * .045));
            int supports = supportCount(world, pos);
            double supportFactor = supports <= 1 ? 1.65 : supports == 2 ? 1.25 : 1.0;
            double gust = .72 + .28 * Math.sin((tick + pos.asLong() % 97) * .071);
            float damage = (float)((.012 + ef * .0105) * exposure * supportFactor * gust
                / resistance(state, world, pos));
            stress.put(pos, damage);
            ORIGINAL.putIfAbsent(pos, state);
        }

        Set<BlockPos> failed = new HashSet<>();
        for (Map.Entry<BlockPos, Float> entry : stress.entrySet()) {
            float integrity = INTEGRITY.getOrDefault(entry.getKey(), 1.0f) - entry.getValue();
            INTEGRITY.put(entry.getKey(), integrity);
            if (integrity <= 0) failed.add(entry.getKey());
        }
        for (BlockPos broken : failed) {
            for (BlockPos neighbour : neighbours(broken)) {
                if (INTEGRITY.containsKey(neighbour) && !failed.contains(neighbour)) {
                    INTEGRITY.computeIfPresent(neighbour, (p, value) -> value - (.10f + ef * .025f));
                }
            }
        }
        for (BlockPos pos : failed) {
            if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
            BlockState current = world.getBlockState(pos);
            if (current.isAir() || !isStructural(current)) continue;
            double angle = Math.atan2(pos.getZ() - center.z, pos.getX() - center.x);
            if (world.breakBlock(pos, true)) {
                StormController.spawnDamageFragment(world, pos, current, angle);
                INTEGRITY.remove(pos);
                ORIGINAL.remove(pos);
            }
        }

        Iterator<BlockPos> iterator = INTEGRITY.keySet().iterator();
        while (iterator.hasNext()) {
            BlockPos pos = iterator.next();
            if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)
                || !world.getBlockState(pos).equals(ORIGINAL.get(pos))) {
                ORIGINAL.remove(pos);
                iterator.remove();
            }
        }
        if (INTEGRITY.size() > MAX_TRACKED) clear();
    }

    private static boolean isStructural(BlockState state) {
        if (state.isAir()) return false;
        String path = Registries.BLOCK.getId(state.getBlock()).getPath();
        return state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.PLANKS)
            || state.isIn(BlockTags.WOOL) || path.contains("glass")
            || path.contains("fence") || path.contains("wall") || path.contains("stairs")
            || path.contains("slab") || path.contains("door") || path.contains("trapdoor")
            || path.contains("roof") || path.contains("scaffolding") || path.contains("chain")
            || path.contains("iron_bars") || path.contains("leaves") || path.contains("wood");
    }

    private static float resistance(BlockState state, ServerWorld world, BlockPos pos) {
        String path = Registries.BLOCK.getId(state.getBlock()).getPath();
        float hardness = Math.max(.15f, state.getHardness(world, pos));
        float material = path.contains("glass") ? .48f
            : path.contains("wool") || path.contains("carpet") ? .58f
            : path.contains("leaves") ? .35f
            : path.contains("planks") || path.contains("wood") || path.contains("log") ? .82f
            : path.contains("stone") || path.contains("brick") ? 1.75f : 1.0f;
        return Math.max(.3f, hardness * .30f + material);
    }

    private static int supportCount(ServerWorld world, BlockPos pos) {
        int count = 0;
        for (BlockPos neighbour : neighbours(pos)) if (isStructural(world.getBlockState(neighbour))) count++;
        if (!world.getBlockState(pos.down()).isAir()) count++;
        return count;
    }

    private static BlockPos[] neighbours(BlockPos pos) {
        return new BlockPos[] {pos.north(), pos.south(), pos.east(), pos.west(), pos.up(), pos.down()};
    }
}