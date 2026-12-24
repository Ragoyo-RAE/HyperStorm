package dev.ragoyo.hyperstorm.client;

import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.minecraft.util.math.Vec3d;

/** Client-side view of the latest authoritative server storm snapshot. */
public final class ClientStormState {
    private static boolean storm;
    private static boolean tornado;
    private static Vec3d stormPos = Vec3d.ZERO;
    private static Vec3d tornadoPos = Vec3d.ZERO;
    private static float windX = 1.0f;
    private static float windZ = 0.0f;
    private static long ticks;

    private ClientStormState() {}

    public static void apply(StormStatePayload payload) {
        storm = payload.stormActive();
        tornado = payload.tornadoActive();
        stormPos = new Vec3d(payload.stormX(), payload.stormY(), payload.stormZ());
        tornadoPos = new Vec3d(payload.tornadoX(), payload.tornadoY(), payload.tornadoZ());
        windX = payload.windX();
        windZ = payload.windZ();
        ticks = payload.worldTicks();
    }

    public static boolean storm() { return storm; }
    public static boolean tornado() { return tornado; }
    public static Vec3d stormPos() { return stormPos; }
    public static Vec3d tornadoPos() { return tornadoPos; }
    public static float windX() { return windX; }
    public static float windZ() { return windZ; }
    public static long ticks() { return ticks; }
}
