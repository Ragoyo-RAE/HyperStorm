package dev.ragoyo.hyperstorm.client;
import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.minecraft.util.math.Vec3d;
public final class ClientStormState {
 private static boolean storm,tornado; private static Vec3d stormPos=Vec3d.ZERO,tornadoPos=Vec3d.ZERO; private static long ticks;
 private ClientStormState() {}
 public static void apply(StormStatePayload p) { storm=p.stormActive(); tornado=p.tornadoActive(); stormPos=new Vec3d(p.stormX(),p.stormY(),p.stormZ()); tornadoPos=new Vec3d(p.tornadoX(),p.tornadoY(),p.tornadoZ()); ticks=p.worldTicks(); }
 public static boolean storm() { return storm; } public static boolean tornado() { return tornado; }
 public static Vec3d stormPos() { return stormPos; } public static Vec3d tornadoPos() { return tornadoPos; } public static long ticks() { return ticks; }
}