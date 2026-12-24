package dev.ragoyo.hyperstorm.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class HyperStormClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        VolumetricShader.register();
        WorldRenderEvents.AFTER_ENTITIES.register(StormVisualRenderer::render);
    }
}
