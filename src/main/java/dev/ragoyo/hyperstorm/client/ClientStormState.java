package dev.ragoyo.hyperstorm.client;

import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.minecraft.util.math.Vec3d;

public final class ClientStormState {
    private static boolean storm, tornado;
    private static Vec3d stormFrom = Vec3d.ZERO, stormTarget = Vec3d.ZERO;
    private static Vec3d tornadoFrom = Vec3d.ZERO, tornadoTarget = Vec3d.ZERO;
    private static float windX = 1.0f, windZ, windSpeedMph, pressureDropHpa;
    private static int efScale = 2;
    private static float positionBlend = 1.0f;
    private static long ticks;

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
        ticks = payload.worldTicks(); positionBlend = 0.0f;
    }

    public static void tick() { positionBlend = Math.min(1.0f, positionBlend + 0.5f); }
    public static boolean storm() { return storm; }
    public static boolean tornado() { return tornado; }
    public static Vec3d stormPos() { return stormFrom.lerp(stormTarget, positionBlend); }
    public static Vec3d tornadoPos() { return tornadoFrom.lerp(tornadoTarget, positionBlend); }
    public static float windX() { return windX; }
    public static float windZ() { return windZ; }
    public static float windSpeedMph() { return windSpeedMph; }
    public static float pressureDropHpa() { return pressureDropHpa; }
    public static int efScale() { return efScale; }
    public static long ticks() { return ticks; }
}
