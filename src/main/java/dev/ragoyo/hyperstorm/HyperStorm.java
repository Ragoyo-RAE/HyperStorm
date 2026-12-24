package dev.ragoyo.hyperstorm;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import net.minecraft.server.world.ServerWorld;

import static net.minecraft.server.command.CommandManager.literal;

public final class HyperStorm implements ModInitializer {
    @Override
    public void onInitialize() {
        StormController.registerCommands();
        ServerTickEvents.END_SERVER_TICK.register(StormController::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> StormController.reset());
        System.out.println("[HyperStorm] Weather simulation systems initialised.");
    }
}
