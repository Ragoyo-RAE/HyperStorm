package dev.ragoyo.hyperstorm.client;

import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

/**
 * Registers HyperStorm's ray-marched volume shader.
 *
 * The shader is the GPU-side density renderer foundation for the next
 * rendering pass. It does not spawn vanilla weather particles.
 */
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
}
