package dev.ragoyo.hyperstorm.client;

import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.minecraft.util.math.Vec3d;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public final class ClientStormState {
    private static boolean storm, tornado;
    private static Vec3d stormFrom = Vec3d.ZERO, stormTarget = Vec3d.ZERO;
    private static Vec3d tornadoFrom = Vec3d.ZERO, tornadoTarget = Vec3d.ZERO;
    private static float windX = 1.0f, windZ, windSpeedMph, pressureDropHpa;
    private static int efScale = 2;\n        lifecyclePhase = 0; lifecycleProgress = mesocycloneRotation = tornadoPotential = 0.0f;\n    private static int lifecyclePhase;\n    private static float lifecycleProgress, mesocycloneRotation, tornadoPotential;
    private static float positionBlend = 1.0f;
    private static long ticks;
    private static final int WET_CELL_SIZE = 22;
    private static final int MAX_WET_CELLS = 36;
    private static final Map<Long, Float> WET_CELLS = new HashMap<>();
    public record WetPatch(int blockX, int blockZ, float wetness) {}

    private ClientStormState() {}

    public static void apply(StormStatePayload payload) {
        Vec3d nextStorm = new Vec3d(payload.stormX(), payload.stormY(), payload.stormZ());
        Vec3d nextTornado = new Vec3d(payload.tornadoX(), payload.tornadoY(), payload.tornadoZ());
        stormFrom = payload.stormActive() && !storm ? nextStorm : stormPos();
        tornadoFrom = payload.tornadoActive() && !tornado ? nextTornado : tornadoPos();
        stormTarget = nextStorm; tornadoTarget = nextTornado;
        storm = payload.stormActive(); tornado = payload.tornadoActive();
        if (!storm) stormFrom = stormTarget;
        if (!tornado) tornadoFrom = tornadoTarget;
        windX = payload.windX(); windZ = payload.windZ();
        windSpeedMph = payload.windSpeedMph();
        pressureDropHpa = payload.pressureDropHpa();
        efScale = Math.max(0, Math.min(5, payload.efScale()));
        ticks = payload.worldTicks();\n        lifecyclePhase = Math.max(0, Math.min(4, payload.lifecyclePhase()));\n        lifecycleProgress = Math.max(0.0f, Math.min(1.0f, payload.lifecycleProgress()));\n        mesocycloneRotation = Math.max(0.0f, Math.min(1.0f, payload.mesocycloneRotation()));\n        tornadoPotential = Math.max(0.0f, Math.min(1.0f, payload.tornadoPotential()));\n        positionBlend = 0.0f;
    }

    public static void tick() {
        positionBlend = Math.min(1.0f, positionBlend + 0.5f);
        if (storm) {
            Vec3d center = stormPos();
            int cellX = (int)Math.floor(center.x / WET_CELL_SIZE);
            int cellZ = (int)Math.floor(center.z / WET_CELL_SIZE);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long key = cellKey(cellX + dx, cellZ + dz);
                    WET_CELLS.merge(key, 0.0009f, (oldValue, added) -> Math.min(1.0f, oldValue + added));
                }
            }
        }
        Iterator<Map.Entry<Long, Float>> iterator = WET_CELLS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, Float> entry = iterator.next();
            float remaining = entry.getValue() - 0.00008f;
            if (remaining < 0.025f) iterator.remove();
            else entry.setValue(remaining);
        }
        while (WET_CELLS.size() > MAX_WET_CELLS) {
            Long driest = null;
            float lowest = Float.MAX_VALUE;
            for (Map.Entry<Long, Float> entry : WET_CELLS.entrySet()) {
                if (entry.getValue() < lowest) { lowest = entry.getValue(); driest = entry.getKey(); }
            }
            if (driest == null) break;
            WET_CELLS.remove(driest);
        }
    }

    public static void reset() {
        storm = false;
        tornado = false;
        stormFrom = stormTarget = Vec3d.ZERO;
        tornadoFrom = tornadoTarget = Vec3d.ZERO;
        windX = 1.0f;
        windZ = windSpeedMph = pressureDropHpa = 0.0f;
        efScale = 2;
        lifecyclePhase = 0;
        lifecycleProgress = 0.0f;
        mesocycloneRotation = 0.0f;
        tornadoPotential = 0.0f;
        positionBlend = 1.0f;
        ticks = 0L;
        WET_CELLS.clear();
    }

    public static float groundWetness() {
        float maximum = 0.0f;
        for (float value : WET_CELLS.values()) maximum = Math.max(maximum, value);
        return maximum;
    }

    public static float wetnessAt(double x, double z) {
        int cellX = (int)Math.floor(x / WET_CELL_SIZE);
        int cellZ = (int)Math.floor(z / WET_CELL_SIZE);
        return WET_CELLS.getOrDefault(cellKey(cellX, cellZ), 0.0f);
    }

    public static List<WetPatch> wetPatches() {
        List<WetPatch> patches = new ArrayList<>(WET_CELLS.size());
        for (Map.Entry<Long, Float> entry : WET_CELLS.entrySet()) {
            int cellX = (int)(entry.getKey() >> 32);
            int cellZ = (int)(long)entry.getKey();
            patches.add(new WetPatch(cellX * WET_CELL_SIZE + WET_CELL_SIZE / 2,
                cellZ * WET_CELL_SIZE + WET_CELL_SIZE / 2, entry.getValue()));
        }
        return patches;
    }

    private static long cellKey(int x, int z) {
        return ((long)x << 32) | (z & 0xffffffffL);
    }
    public static boolean storm() { return storm; }
    public static boolean tornado() { return tornado; }
    public static Vec3d stormPos() { return stormFrom.lerp(stormTarget, positionBlend); }
    public static Vec3d tornadoPos() { return tornadoFrom.lerp(tornadoTarget, positionBlend); }
    public static float windX() { return windX; }
    public static float windZ() { return windZ; }
    public static float windSpeedMph() { return windSpeedMph; }
    public static float pressureDropHpa() { return pressureDropHpa; }
    public static int efScale() { return efScale; }\n    public static int lifecyclePhase() { return lifecyclePhase; }\n    public static float lifecycleProgress() { return lifecycleProgress; }\n    public static float mesocycloneRotation() { return mesocycloneRotation; }\n    public static float tornadoPotential() { return tornadoPotential; }
    public static long ticks() { return ticks; }
}
