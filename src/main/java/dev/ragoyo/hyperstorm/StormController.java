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

/** Authoritative storm controller plus orbiting, rendered Minecraft block fragments. */
public final class StormController {
 private static boolean stormActive,tornadoActive;
 private static ServerWorld stormWorld,tornadoWorld;
 private static Vec3d stormCenter=Vec3d.ZERO,tornadoCenter=Vec3d.ZERO;
 private static long ticks;
 private static final List<Debris> debris=new ArrayList<>();
 private record Debris(BlockDisplayEntity entity,double radius,double phase,double height,double speed) {}
 private StormController() {}

 public static void registerCommands() {
  CommandRegistrationCallback.EVENT.register((dispatcher,registryAccess,environment)->
   dispatcher.register(net.minecraft.server.command.CommandManager.literal("hyperstorm")
    .then(net.minecraft.server.command.CommandManager.literal("storm")
     .then(net.minecraft.server.command.CommandManager.literal("start").executes(c->startStorm(c.getSource())))
     .then(net.minecraft.server.command.CommandManager.literal("stop").executes(c->stopStorm(c.getSource()))))
    .then(net.minecraft.server.command.CommandManager.literal("tornado")
     .then(net.minecraft.server.command.CommandManager.literal("start").executes(c->startTornado(c.getSource())))
     .then(net.minecraft.server.command.CommandManager.literal("stop").executes(c->stopTornado(c.getSource()))))
    .then(net.minecraft.server.command.CommandManager.literal("status").executes(c->status(c.getSource())))));
 }
 private static int startStorm(ServerCommandSource s) {
  stormWorld=s.getWorld(); stormCenter=s.getPosition(); stormActive=true; sync(s.getServer());
  s.sendFeedback(()->Text.literal("[HyperStorm] Supercell started at your position."),true); return Command.SINGLE_SUCCESS;
 }
 private static int stopStorm(ServerCommandSource s) {
  stormActive=false; stormWorld=null; sync(s.getServer());
  s.sendFeedback(()->Text.literal("[HyperStorm] Storm stopped."),true); return Command.SINGLE_SUCCESS;
 }
 private static int startTornado(ServerCommandSource s) {
  if(tornadoActive) discardDebris();
  tornadoWorld=s.getWorld(); tornadoCenter=s.getPosition(); tornadoActive=true; createDebris(tornadoWorld); sync(s.getServer());
  s.sendFeedback(()->Text.literal("[HyperStorm] Tornado with orbiting tree and block debris started."),true); return Command.SINGLE_SUCCESS;
 }
 private static int stopTornado(ServerCommandSource s) {
  tornadoActive=false; tornadoWorld=null; discardDebris(); sync(s.getServer());
  s.sendFeedback(()->Text.literal("[HyperStorm] Tornado stopped."),true); return Command.SINGLE_SUCCESS;
 }
 private static int status(ServerCommandSource s) {
  s.sendFeedback(()->Text.literal("[HyperStorm] Storm: "+(stormActive?"ON":"OFF")+" | Tornado: "+(tornadoActive?"ON":"OFF")+" | Debris blocks: "+debris.size()),false);
  return Command.SINGLE_SUCCESS;
 }
 public static void tick(MinecraftServer server) {
  ticks++; if(tornadoActive && tornadoWorld!=null && ticks%2==0) updateDebris();
  if(ticks%5==0) sync(server);
 }
 private static void createDebris(ServerWorld world) {
  BlockState[] states={
   Blocks.OAK_LOG.getDefaultState(),Blocks.OAK_LEAVES.getDefaultState(),Blocks.OAK_LEAVES.getDefaultState(),Blocks.OAK_LEAVES.getDefaultState(),
   Blocks.SPRUCE_LOG.getDefaultState(),Blocks.SPRUCE_LEAVES.getDefaultState(),Blocks.SPRUCE_LEAVES.getDefaultState(),Blocks.SPRUCE_LEAVES.getDefaultState(),
   Blocks.BIRCH_LOG.getDefaultState(),Blocks.BIRCH_LEAVES.getDefaultState(),Blocks.BIRCH_LEAVES.getDefaultState(),Blocks.BIRCH_LEAVES.getDefaultState(),
   Blocks.COBBLESTONE.getDefaultState(),Blocks.MOSS_BLOCK.getDefaultState(),Blocks.DIRT.getDefaultState(),Blocks.GRAVEL.getDefaultState(),
   Blocks.OAK_PLANKS.getDefaultState(),Blocks.SPRUCE_PLANKS.getDefaultState(),Blocks.STONE.getDefaultState(),Blocks.COARSE_DIRT.getDefaultState()
  };
  for(int i=0;i<states.length;i++) {
   BlockDisplayEntity display=EntityType.BLOCK_DISPLAY.create(world); if(display==null) continue;
   NbtCompound nbt=new NbtCompound(); nbt.put("block_state",NbtHelper.fromBlockState(states[i])); display.readNbt(nbt);
   display.setNoGravity(true); display.setInvulnerable(true); display.setSilent(true); display.addCommandTag("hyperstorm_debris");
   double phase=Math.PI*2*i/states.length, radius=2.8+(i%5)*1.15, height=0.8+(i%6)*0.7, speed=0.018+(i%4)*0.002;
   display.setPosition(tornadoCenter.x+Math.cos(phase)*radius,tornadoCenter.y+height,tornadoCenter.z+Math.sin(phase)*radius);
   if(world.spawnEntity(display)) debris.add(new Debris(display,radius,phase,height,speed));
  }
 }
 private static void updateDebris() {
  for(Debris d:debris) if(!d.entity().isRemoved()) {
   double a=d.phase()+ticks*d.speed(), r=d.radius()+Math.sin(ticks*0.035+d.phase())*0.65;
   double y=tornadoCenter.y+d.height()+Math.sin(ticks*0.055+d.phase()*2.0)*0.8;
   d.entity().setPosition(tornadoCenter.x+Math.cos(a)*r,y,tornadoCenter.z+Math.sin(a)*r);
   d.entity().setYaw((float)Math.toDegrees(a));
  }
 }
 private static void discardDebris() { for(Debris d:debris) if(!d.entity().isRemoved()) d.entity().discard(); debris.clear(); }
 private static void sync(MinecraftServer server) {
  for(ServerPlayerEntity p:server.getPlayerManager().getPlayerList()) {
   boolean s=stormActive && p.getServerWorld()==stormWorld, t=tornadoActive && p.getServerWorld()==tornadoWorld;
   ServerPlayNetworking.send(p,new StormStatePayload(s,t,stormCenter.x,stormCenter.y,stormCenter.z,tornadoCenter.x,tornadoCenter.y,tornadoCenter.z,ticks));
  }
 }
 public static void reset(MinecraftServer server) {
  discardDebris(); stormActive=false; tornadoActive=false; stormWorld=null; tornadoWorld=null;
  stormCenter=Vec3d.ZERO; tornadoCenter=Vec3d.ZERO; ticks=0; sync(server);
 }
}