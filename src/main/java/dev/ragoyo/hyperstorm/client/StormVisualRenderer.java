package dev.ragoyo.hyperstorm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Submits bounded volume rays to HyperStorm's fragment shader.
 * The fragment shader reconstructs a local 3D sample volume per pixel.
 */
public final class StormVisualRenderer {
    private StormVisualRenderer() {}

    public static void render(WorldRenderContext context) {
        if (context.world() == null || !context.world().isRaining()) return;
        ShaderProgram shader = VolumetricShader.get();
        MatrixStack matrices = context.matrixStack();
        if (shader == null || matrices == null) return;

        Vec3d camera = context.camera().getPos();
        Vector3f forward = context.camera().getRotation()
            .transform(new Vector3f(0.0f, 0.0f, -1.0f));
        Vector3f right = context.camera().getRotation()
            .transform(new Vector3f(1.0f, 0.0f, 0.0f));
        Vector3f up = context.camera().getRotation()
            .transform(new Vector3f(0.0f, 1.0f, 0.0f));

        Vec3d stormCenter = camera.add(forward.x * 52.0, forward.y * 52.0 + 27.0,
            forward.z * 52.0);
        Vec3d tornadoCenter = camera.add(forward.x * 48.0, -3.0,
            forward.z * 48.0);

        matrices.push();
        matrices.translate(-camera.x, -camera.y, -camera.z);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);

        float time = (float) context.world().getTime();
        // Main supercell: the visible cloud body is ray-marched from a continuous
        // 3D density field in the fragment shader, not assembled from cloud meshes.
        drawVolume(shader, matrices, stormCenter, right, up, 96.0f, 54.0f,
            time, 0, 1.02f, 1.0f, 0.43f, 0.47f, 0.54f, 0.98f);

        // Two broad precipitation curtains hang from the storm base.
        Vec3d rainLeft = stormCenter.add(-34.0, -29.0, 3.0);
        Vec3d rainRight = stormCenter.add(35.0, -29.0, -5.0);
        drawVolume(shader, matrices, rainLeft, right, up, 37.0f, 52.0f,
            time, 2, 1.12f, 1.0f, 0.39f, 0.43f, 0.49f, 0.70f);
        drawVolume(shader, matrices, rainRight, right, up, 42.0f, 56.0f,
            time, 2, 1.18f, 1.0f, 0.37f, 0.41f, 0.48f, 0.74f);

        // Funnel rotation is deliberately slow; a separate ground-level volume
        // supplies the rotating debris cloud and fragments around its base.
        drawVolume(shader, matrices, tornadoCenter, right, up, 22.0f, 61.0f,
            time, 1, 1.20f, 1.35f, 0.55f, 0.57f, 0.61f, 0.97f);
        Vec3d debrisCenter = tornadoCenter.add(0.0, -24.0, 0.0);
        drawVolume(shader, matrices, debrisCenter, right, up, 35.0f, 24.0f,
            time, 3, 1.28f, 1.2f, 0.37f, 0.35f, 0.32f, 0.90f);

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    private static void drawVolume(ShaderProgram shader, MatrixStack matrices,
                                   Vec3d center, Vector3f right, Vector3f up,
                                   float width, float height, float time, int shape,
                                   float density, float detail, float red, float green,
                                   float blue, float alpha) {
        setFloat(shader, "uTime", time);
        setInt(shader, "uShape", shape);
        setFloat(shader, "uDensity", density);
        setFloat(shader, "uDetail", detail);
        setFloat(shader, "uWind", shape == 1 ? 1.0f : 0.62f);
        setVec4(shader, "uColor", red, green, blue, alpha);

        float halfWidth = width * 0.5f;
        float halfHeight = height * 0.5f;
        Vec3d horizontal = new Vec3d(right.x * halfWidth, right.y * halfWidth, right.z * halfWidth);
        Vec3d vertical = new Vec3d(up.x * halfHeight, up.y * halfHeight, up.z * halfHeight);
        Vec3d bottomLeft = center.subtract(horizontal).subtract(vertical);
        Vec3d bottomRight = center.add(horizontal).subtract(vertical);
        Vec3d topRight = center.add(horizontal).add(vertical);
        Vec3d topLeft = center.subtract(horizontal).add(vertical);

        Matrix4f positionMatrix = matrices.peek().getPositionMatrix();
        BufferBuilder buffer = Tessellator.getInstance().begin(
            VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        vertex(buffer, positionMatrix, bottomLeft, 0.0f, 1.0f);
        vertex(buffer, positionMatrix, bottomRight, 1.0f, 1.0f);
        vertex(buffer, positionMatrix, topRight, 1.0f, 0.0f);
        vertex(buffer, positionMatrix, topLeft, 0.0f, 0.0f);
        RenderSystem.setShader(() -> shader);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }

    private static void vertex(BufferBuilder buffer, Matrix4f matrix, Vec3d pos,
                               float u, float v) {
        buffer.vertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z)
            .texture(u, v).color(255, 255, 255, 255);
    }

    private static void setFloat(ShaderProgram shader, String name, float value) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(value);
    }

    private static void setInt(ShaderProgram shader, String name, int value) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(value);
    }

    private static void setVec4(ShaderProgram shader, String name,
                                float x, float y, float z, float w) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(x, y, z, w);
    }
}
