package dev.ragoyo.hyperstorm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * Submits proxy geometry for world-oriented volumes. The fragment shader reconstructs
 * each camera ray in world axes before intersecting the storm volume.
 */
public final class StormVisualRenderer {
    private static final int[][] FACES = {
        {4, 5, 6, 7}, {1, 0, 3, 2}, {5, 1, 2, 6},
        {0, 4, 7, 3}, {7, 6, 2, 3}, {0, 1, 5, 4}
    };

    private StormVisualRenderer() {}

    public static void render(WorldRenderContext context) {
        if (context.world() == null || (!ClientStormState.storm() && !ClientStormState.tornado() && ClientStormState.groundWetness() < 0.025f)) {
            return;
        }

        ShaderProgram shader = VolumetricShader.get();
        MatrixStack matrices = context.matrixStack();
        if (shader == null || matrices == null) {
            return;
        }

        Vec3d camera = context.camera().getPos();
        float time = (float) ClientStormState.ticks();
        Framebuffer framebuffer = MinecraftClient.getInstance().getFramebuffer();
        int depthAttachment = framebuffer.getDepthAttachment();
        if (depthAttachment <= 0 || framebuffer.viewportWidth <= 0 || framebuffer.viewportHeight <= 0) return;

        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthAttachment);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        Matrix4f inverseProjection = new Matrix4f(context.projectionMatrix()).invert();
        set(shader, "uDepthTexture", 1);
        set2(shader, "uViewportSize", framebuffer.viewportWidth, framebuffer.viewportHeight);
        setMatrix(shader, "uInverseProjection", inverseProjection);

        matrices.push();
        matrices.translate(-camera.x, -camera.y, -camera.z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(false);

        if (ClientStormState.storm()) {
            Vec3d center = ClientStormState.stormPos();
            draw(shader, matrices, camera, center.add(0, 57, 0),
                96, 46, 76, time, 0, 1.0f, 1.0f, .48f, .52f, .59f, .98f);
            // A broad, low mesocyclone circulation layer makes the organised
            // storm's rotating wall cloud and curved inflow bands visible.
            draw(shader, matrices, camera, center.add(0, 35, 0),
                82, 21, 68, time, 7,
                .78f + ClientStormState.mesocycloneRotation() * .48f,
                .85f + ClientStormState.mesocycloneRotation() * .35f,
                .39f, .43f, .49f,
                .28f + ClientStormState.mesocycloneRotation() * .38f);
            draw(shader, matrices, camera, center.add(-42, 12, 4),
                7, 38, 43, time, 2, 1.15f, 1.0f, .38f, .43f, .50f, .76f);
            draw(shader, matrices, camera, center.add(39, 10, -8),
                7, 36, 39, time, 2, 1.18f, 1.0f, .37f, .42f, .49f, .76f);
            draw(shader, matrices, camera, center.add(0, 57, 0),
                24, 58, 24, time, 4, 1.0f, 1.0f, .66f, .79f, 1.0f, .98f);

            // Four lightweight impact rings follow sampled terrain height. Only loaded
            // chunks are queried; no chunk generation or block edits are triggered.
            int impactIndex = 0;
            for (int offsetX : new int[] {-18, 18}) {
                for (int offsetZ : new int[] {-18, 18}) {
                    int blockX = (int) Math.floor(center.x) + offsetX;
                    int blockZ = (int) Math.floor(center.z) + offsetZ;
                    if (!context.world().isChunkLoaded(blockX >> 4, blockZ >> 4)) continue;
                    int surfaceY = context.world().getTopY(
                        Heightmap.Type.MOTION_BLOCKING, blockX, blockZ
                    );
                    draw(shader, matrices, camera,
                        new Vec3d(blockX + .5, surfaceY + .025, blockZ + .5),
                        3.4f, .22f, 3.4f, time + impactIndex * 23.0f,
                        5, .92f, 1.0f, .38f, .52f, .60f, .58f);
                    impactIndex++;
                }
            }
        }

        if (ClientStormState.groundWetness() >= 0.025f) {
            for (ClientStormState.WetPatch patch : ClientStormState.wetPatches()) {
                int blockX = patch.blockX();
                int blockZ = patch.blockZ();
                if (!context.world().isChunkLoaded(blockX >> 4, blockZ >> 4)) continue;
                int surfaceY = context.world().getTopY(Heightmap.Type.MOTION_BLOCKING, blockX, blockZ);
                draw(shader, matrices, camera, new Vec3d(blockX + .5, surfaceY + .035, blockZ + .5),
                    11.0f, .16f, 11.0f, time, 6,
                    .75f + patch.wetness() * .65f, 1.0f,
                    .13f, .19f, .23f, .20f + patch.wetness() * .52f);
            }
        }

        if (ClientStormState.tornado()) {
            Vec3d center = ClientStormState.tornadoPos();
            draw(shader, matrices, camera, center.add(0, 36, 0),
                13, 37, 13, time, 1, 1.22f, 1.25f, .57f, .59f, .63f, .97f);
            draw(shader, matrices, camera, center.add(0, 5.5, 0),
                19, 8, 19, time, 3, 1.20f, 1.15f, .38f, .36f, .33f, .88f);
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        GL13.glActiveTexture(previousActiveTexture);
    }

    private static void draw(
        ShaderProgram shader, MatrixStack matrices, Vec3d camera, Vec3d center,
        float halfX, float halfY, float halfZ, float time, int shape,
        float density, float detail, float red, float green, float blue, float alpha
    ) {
        Matrix4f positionMatrix = matrices.peek().getPositionMatrix();
        Vector3f axisX = positionMatrix.transformDirection(new Vector3f(1, 0, 0)).normalize();
        Vector3f axisY = positionMatrix.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f axisZ = positionMatrix.transformDirection(new Vector3f(0, 0, 1)).normalize();
        boolean cameraInside = Math.abs(camera.x - center.x) < halfX
            && Math.abs(camera.y - center.y) < halfY
            && Math.abs(camera.z - center.z) < halfZ;

        set(shader, "uTime", time);
        set(shader, "uShape", shape);
        set(shader, "uStepCount", switch (shape) {
            case 0 -> 88;
            case 1 -> 80;
            case 2 -> 64;
            case 4 -> 72;
            case 5 -> 24;
            case 7 -> 76;
            default -> 56;
        });
        set(shader, "uDensity", density);
        set(shader, "uDetail", detail);
        set(shader, "uWind", shape == 1
            ? .55f + ClientStormState.efScale() * .13f
            : .35f + Math.min(1.0f, ClientStormState.windSpeedMph() / 220.0f) * .18f);
        set(shader, "uPressureDrop", ClientStormState.pressureDropHpa());
        set(shader, "uMesoRotation", ClientStormState.mesocycloneRotation());
        set(shader, "uWetness", shape == 6 ? ClientStormState.wetnessAt(center.x, center.z) : 0.0f);
        set2(shader, "uWindDirection", ClientStormState.windX(), ClientStormState.windZ());
        set3(shader, "uCamera", (float) camera.x, (float) camera.y, (float) camera.z);
        set3(shader, "uCenter", (float) center.x, (float) center.y, (float) center.z);
        set3(shader, "uHalfSize", halfX, halfY, halfZ);
        set3(shader, "uViewAxisX", axisX.x, axisX.y, axisX.z);
        set3(shader, "uViewAxisY", axisY.x, axisY.y, axisY.z);
        set3(shader, "uViewAxisZ", axisZ.x, axisZ.y, axisZ.z);
        set4(shader, "uColor", red, green, blue, alpha);

        double[][] corners = {
            {-halfX, -halfY, -halfZ}, {halfX, -halfY, -halfZ},
            {halfX, halfY, -halfZ}, {-halfX, halfY, -halfZ},
            {-halfX, -halfY, halfZ}, {halfX, -halfY, halfZ},
            {halfX, halfY, halfZ}, {-halfX, halfY, halfZ}
        };

        BufferBuilder buffer = Tessellator.getInstance().begin(
            VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR
        );
        for (int[] face : FACES) {
            if (cameraInside) {
                // From inside the volume, expose the exit faces instead of culled back faces.
                vertex(buffer, positionMatrix, center, corners[face[3]], 0, 1);
                vertex(buffer, positionMatrix, center, corners[face[2]], 1, 1);
                vertex(buffer, positionMatrix, center, corners[face[1]], 1, 0);
                vertex(buffer, positionMatrix, center, corners[face[0]], 0, 0);
            } else {
                vertex(buffer, positionMatrix, center, corners[face[0]], 0, 1);
                vertex(buffer, positionMatrix, center, corners[face[1]], 1, 1);
                vertex(buffer, positionMatrix, center, corners[face[2]], 1, 0);
                vertex(buffer, positionMatrix, center, corners[face[3]], 0, 0);
            }
        }

        RenderSystem.setShader(() -> shader);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }

    private static void vertex(
        BufferBuilder buffer, Matrix4f matrix, Vec3d center,
        double[] offset, float u, float v
    ) {
        buffer.vertex(matrix, (float) (center.x + offset[0]),
                (float) (center.y + offset[1]), (float) (center.z + offset[2]))
            .texture(u, v)
            .color(255, 255, 255, 255);
    }

    private static void set(ShaderProgram shader, String name, float value) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(value);
    }

    private static void set(ShaderProgram shader, String name, int value) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(value);
    }

    private static void setMatrix(ShaderProgram shader, String name, Matrix4f value) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(value);
    }

    private static void set2(ShaderProgram shader, String name, float x, float y) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(x, y);
    }

    private static void set3(ShaderProgram shader, String name, float x, float y, float z) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(x, y, z);
    }

    private static void set4(
        ShaderProgram shader, String name, float x, float y, float z, float w
    ) {
        GlUniform uniform = shader.getUniform(name);
        if (uniform != null) uniform.set(x, y, z, w);
    }
}
