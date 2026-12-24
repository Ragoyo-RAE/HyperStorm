package dev.ragoyo.hyperstorm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

/** Loads the custom GPU ray-marching shader used by HyperStorm's volume pass. */
public final class VolumetricShader {
    public static final Identifier ID = Identifier.of("hyperstorm", "storm_volume");
    private static ShaderProgram program;

    private VolumetricShader() {}

    public static void register() {
        CoreShaderRegistrationCallback.EVENT.register(context ->
            context.register(ID, VertexFormats.POSITION_TEXTURE_COLOR, loaded -> program = loaded)
        );
    }

    public static ShaderProgram get() {
        return program;
    }

    public static void bind() {
        if (program != null) {
            RenderSystem.setShader(() -> program);
        }
    }
}
