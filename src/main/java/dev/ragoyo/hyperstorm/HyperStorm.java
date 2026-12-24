package dev.ragoyo.hyperstorm;
import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
public final class HyperStorm implements ModInitializer {
 @Override public void onInitialize() {
  PayloadTypeRegistry.playS2C().register(StormStatePayload.ID, StormStatePayload.CODEC);
  StormController.registerCommands();
  ServerTickEvents.END_SERVER_TICK.register(StormController::tick);
  ServerLifecycleEvents.SERVER_STOPPING.register(StormController::reset);
  System.out.println("[HyperStorm] Storm simulation and debris systems initialised.");
 }
}