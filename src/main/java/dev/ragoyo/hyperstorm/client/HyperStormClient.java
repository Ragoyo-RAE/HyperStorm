package dev.ragoyo.hyperstorm.client;

import dev.ragoyo.hyperstorm.network.StormStatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class HyperStormClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        VolumetricShader.register();
        ClientPlayNetworking.registerGlobalReceiver(
            StormStatePayload.ID,
            (payload, context) -> ClientStormState.apply(payload)
        );
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientStormState.tick();
            StormAudioController.tick(client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientStormState.reset();
            StormAudioController.reset();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(StormVisualRenderer::render);
    }
}
