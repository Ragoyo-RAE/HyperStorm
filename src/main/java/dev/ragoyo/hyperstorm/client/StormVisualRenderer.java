package dev.ragoyo.hyperstorm.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * First custom-geometry renderer. It builds the storm volume from mesh triangles;
 * it does not spawn or use vanilla weather particles.
 *
 * Activation currently follows the world's rain state as a temporary visual
 * test hook. Networked HyperStorm storm-state replication will replace this.
 */
public final class StormVisualRenderer {
    private static final int SLICES = 48;
    private static final int CLOUD_RINGS = 3;
    private static final Identifier CLOUD_TEXTURE = Identifier.of("hyperstorm", "textures/environment/supercell_cloud.png");

    private StormVisualRenderer() {}

    public static void render(WorldRenderContext context) {
        if (context.world() == null || !context.world().isRaining()) return;
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null) return;

        Vec3d camera = context.camera().getPos();
        // A large rotating supercell volume is staged above and ahead of the viewer.
        org.joml.Vector3f forward = context.camera().getRotation()
            .transform(new org.joml.Vector3f(0.0f, 0.0f, -1.0f));
        double cx = camera.x + forward.x * 42.0;
        double cz = camera.z + forward.z * 42.0;
        double groundY = context.camera().getPos().y - 8.0;

        matrices.push();
        matrices.translate(-camera.x, -camera.y, -camera.z);
        long time = context.world().getTime();
        VertexConsumer cloudBuffer = consumers.getBuffer(RenderLayer.getEntityTranslucent(CLOUD_TEXTURE));
        drawSupercell(cloudBuffer, matrices, cx, groundY + 58.0, cz, time);
        VertexConsumer funnelBuffer = consumers.getBuffer(RenderLayer.getDebugQuads());
        drawFunnel(funnelBuffer, matrices, cx, groundY, cz, time);
        matrices.pop();
    }

    private static void drawSupercell(VertexConsumer out, MatrixStack matrices,
                                      double x, double y, double z, long time) {
        // Broad, layered anvil/shelf-cloud body built from overlapping ellipsoids.
        for (int ring = 0; ring < CLOUD_RINGS; ring++) {
            double radius = 23.0 - ring * 4.4;
            double height = 5.5 + ring * 1.1;
            double phase = time * (0.0025 + ring * 0.0004);
            for (int i = 0; i < SLICES; i++) {
                double a0 = (Math.PI * 2.0 * i / SLICES) + phase;
                double a1 = (Math.PI * 2.0 * (i + 1) / SLICES) + phase;
                double wobble0 = 1.0 + 0.075 * Math.sin(i * 2.7 + ring);
                double wobble1 = 1.0 + 0.075 * Math.sin((i + 1) * 2.7 + ring);
                double x0 = x + Math.cos(a0) * radius * wobble0;
                double z0 = z + Math.sin(a0) * radius * 0.72 * wobble0;
                double x1 = x + Math.cos(a1) * radius * wobble1;
                double z1 = z + Math.sin(a1) * radius * 0.72 * wobble1;
                int shade = 104 + ring * 9 + (int)(10 * Math.sin(i * 0.8));
                int alpha = 218;
                texturedQuad(out, matrices, x0, y - height, z0, x1, y - height, z1,
                    x1, y + height, z1, x0, y + height, z0,
                    shade, shade + 3, shade + 8, alpha);
            }
        }
        // Rounded turbulent cloud towers give the storm a real 3D silhouette
        // instead of a single flat cylindrical shell.
        drawCloudLobe(out, matrices, x - 9.0, y + 1.5, z - 2.0, 13.0, 8.0, 10.0, time, 0);
        drawCloudLobe(out, matrices, x + 7.0, y + 3.0, z + 4.0, 11.0, 7.0, 9.0, time, 1);
        drawCloudLobe(out, matrices, x + 1.0, y + 6.0, z - 8.0, 10.0, 6.0, 8.0, time, 2);
        drawCloudLobe(out, matrices, x - 3.0, y - 1.0, z + 8.0, 9.0, 6.5, 8.0, time, 3);
        // Lower dark rotating wall-cloud skirt.
        for (int i = 0; i < SLICES; i++) {
            double a0 = Math.PI * 2.0 * i / SLICES + time * 0.006;
            double a1 = Math.PI * 2.0 * (i + 1) / SLICES + time * 0.006;
            double r0 = 12.0 + 2.2 * Math.sin(i * 1.7);
            double r1 = 12.0 + 2.2 * Math.sin((i + 1) * 1.7);
            texturedQuad(out, matrices,
                x + Math.cos(a0) * r0, y - 5.0, z + Math.sin(a0) * r0 * 0.72,
                x + Math.cos(a1) * r1, y - 5.0, z + Math.sin(a1) * r1 * 0.72,
                x + Math.cos(a1) * r1 * 0.82, y + 2.0, z + Math.sin(a1) * r1 * 0.59,
                x + Math.cos(a0) * r0 * 0.82, y + 2.0, z + Math.sin(a0) * r0 * 0.59,
                69, 74, 83, 230);
        }
    }

    private static void drawCloudLobe(VertexConsumer out, MatrixStack matrices,
                                       double x, double y, double z,
                                       double rx, double ry, double rz,
                                       long time, int seed) {
        final int latitudeBands = 10;
        final int longitudeSlices = 32;
        double drift = time * (0.0008 + seed * 0.00013);
        for (int lat = 0; lat < latitudeBands; lat++) {
            double p0 = -Math.PI / 2.0 + Math.PI * lat / latitudeBands;
            double p1 = -Math.PI / 2.0 + Math.PI * (lat + 1) / latitudeBands;
            for (int lon = 0; lon < longitudeSlices; lon++) {
                double a0 = Math.PI * 2.0 * lon / longitudeSlices + drift;
                double a1 = Math.PI * 2.0 * (lon + 1) / longitudeSlices + drift;
                double n00 = cloudNoise(lat, lon, seed, time);
                double n01 = cloudNoise(lat, lon + 1, seed, time);
                double n10 = cloudNoise(lat + 1, lon, seed, time);
                double n11 = cloudNoise(lat + 1, lon + 1, seed, time);
                double[] v00 = cloudPoint(x, y, z, rx, ry, rz, p0, a0, n00);
                double[] v01 = cloudPoint(x, y, z, rx, ry, rz, p0, a1, n01);
                double[] v11 = cloudPoint(x, y, z, rx, ry, rz, p1, a1, n11);
                double[] v10 = cloudPoint(x, y, z, rx, ry, rz, p1, a0, n10);
                // Approximate directional sunlight across the cloud surface.
                double sunAngle = time * 0.00018;
                double nx = Math.cos(a0) * Math.cos(p1);
                double ny = Math.sin(p1);
                double nz = Math.sin(a0) * Math.cos(p1);
                double diffuse = Math.max(0.0,
                    nx * Math.cos(sunAngle) * 0.55 + ny * 0.62
                    + nz * Math.sin(sunAngle) * 0.55);
                double light = 0.52 + diffuse * 0.48;
                int shade = clampColor((int)(82 + 58 * light + 17 * n11));
                int alpha = 218;
                texturedQuad(out, matrices,
                    v00[0], v00[1], v00[2], v01[0], v01[1], v01[2],
                    v11[0], v11[1], v11[2], v10[0], v10[1], v10[2],
                    shade, shade + 3, shade + 8, alpha);
            }
        }
    }

    private static double[] cloudPoint(double x, double y, double z,
                                       double rx, double ry, double rz,
                                       double latitude, double longitude, double noise) {
        double bulge = 1.0 + noise * 0.13;
        double horizontal = Math.cos(latitude) * bulge;
        return new double[] {
            x + Math.cos(longitude) * rx * horizontal,
            y + Math.sin(latitude) * ry * (1.0 + noise * 0.07),
            z + Math.sin(longitude) * rz * horizontal
        };
    }

    // Three overlapping procedural noise scales add billowing cloud detail.
    private static double cloudNoise(int latitude, int longitude, int seed, long time) {
        double drift = time * 0.003;
        double broad = Math.sin(latitude * 1.31 + seed * 2.1 + drift * 0.35)
            * Math.cos(longitude * 0.39 + seed * 1.3 + drift);
        double medium = Math.sin(latitude * 3.7 + longitude * 1.27 + seed * 3.7 - drift * 1.4);
        double fine = Math.sin(latitude * 8.3 - longitude * 4.9 + seed * 5.1 + drift * 2.2)
            * Math.cos(latitude * 5.2 + longitude * 6.1 - drift);
        return broad * 0.48 + medium * 0.34 + fine * 0.18;
    }

    private static int clampColor(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void drawFunnel(VertexConsumer out, MatrixStack matrices,
                                   double x, double baseY, double z, long time) {
        final int levels = 36;
        for (int level = 0; level < levels; level++) {
            double t0 = level / (double) levels;
            double t1 = (level + 1) / (double) levels;
            double y0 = baseY + t0 * 49.0;
            double y1 = baseY + t1 * 49.0;
            double r0 = 1.25 + t0 * 8.6 + 0.35 * Math.sin(level * 0.55);
            double r1 = 1.25 + t1 * 8.6 + 0.35 * Math.sin((level + 1) * 0.55);
            double drift0 = Math.sin(t0 * 4.2 + time * 0.008) * (1.0 + t0 * 2.0);
            double drift1 = Math.sin(t1 * 4.2 + time * 0.008) * (1.0 + t1 * 2.0);
            for (int side = 0; side < SLICES; side++) {
                double a0 = side * Math.PI * 2.0 / SLICES + time * 0.035 + t0 * 2.0;
                double a1 = (side + 1) * Math.PI * 2.0 / SLICES + time * 0.035 + t1 * 2.0;
                double x00 = x + drift0 + Math.cos(a0) * r0;
                double z00 = z + Math.sin(a0) * r0;
                double x01 = x + drift1 + Math.cos(a1) * r1;
                double z01 = z + Math.sin(a1) * r1;
                double x11 = x + drift1 + Math.cos(a1) * r1 * 0.94;
                double z11 = z + Math.sin(a1) * r1 * 0.94;
                double x10 = x + drift0 + Math.cos(a0) * r0 * 0.94;
                double z10 = z + Math.sin(a0) * r0 * 0.94;
                int band = (side * 13 + level * 7) % 31;
                int grey = 104 + band;
                int alpha = 112 + (int)(45 * (1.0 - t0));
                quad(out, matrices,
                    x00, y0, z00, x01, y1, z01, x11, y1, z11, x10, y0, z10,
                    grey, grey + 4, grey + 9, alpha);
            }
        }
        // A few independent, narrow subvortex columns around the main condensation funnel.
        for (int v = 0; v < 4; v++) {
            double phase = time * 0.027 + v * Math.PI / 2.0;
            double orbit = 5.2 + 1.1 * Math.sin(time * 0.012 + v);
            double vx = x + Math.cos(phase) * orbit;
            double vz = z + Math.sin(phase) * orbit;
            for (int h = 0; h < 16; h++) {
                double t = h / 16.0;
                double yy = baseY + t * 17.0;
                double a = time * 0.06 + h * 0.42 + v;
                double r = 0.28 + t * 0.42;
                double px = vx + Math.cos(a) * r;
                double pz = vz + Math.sin(a) * r;
                double qx = vx + Math.cos(a + 0.38) * r;
                double qz = vz + Math.sin(a + 0.38) * r;
                quad(out, matrices, px, yy, pz, qx, yy + 1.15, qz,
                    qx + 0.12, yy + 1.15, qz + 0.12, px + 0.12, yy, pz + 0.12,
                    142, 145, 151, 175);
            }
        }
    }

    private static void quad(VertexConsumer out, MatrixStack matrices,
                             double ax, double ay, double az, double bx, double by, double bz,
                             double cx, double cy, double cz, double dx, double dy, double dz,
                             int red, int green, int blue, int alpha) {
        MatrixStack.Entry entry = matrices.peek();
        vertex(out, entry, ax, ay, az, red, green, blue, alpha);
        vertex(out, entry, bx, by, bz, red, green, blue, alpha);
        vertex(out, entry, cx, cy, cz, red, green, blue, alpha);
        vertex(out, entry, dx, dy, dz, red, green, blue, alpha);
    }


    private static void texturedQuad(VertexConsumer out, MatrixStack matrices,
                                      double ax, double ay, double az, double bx, double by, double bz,
                                      double cx, double cy, double cz, double dx, double dy, double dz,
                                      int red, int green, int blue, int alpha) {
        MatrixStack.Entry entry = matrices.peek();
        texturedVertex(out, entry, ax, ay, az, 0.0f, 1.0f, red, green, blue, alpha);
        texturedVertex(out, entry, bx, by, bz, 1.0f, 1.0f, red, green, blue, alpha);
        texturedVertex(out, entry, cx, cy, cz, 1.0f, 0.0f, red, green, blue, alpha);
        texturedVertex(out, entry, dx, dy, dz, 0.0f, 0.0f, red, green, blue, alpha);
    }

    private static void texturedVertex(VertexConsumer out, MatrixStack.Entry entry,
                                       double x, double y, double z, float u, float v,
                                       int red, int green, int blue, int alpha) {
        out.vertex(entry, (float)x, (float)y, (float)z)
            .color(red, green, blue, alpha)
            .texture(u, v)
            .overlay(OverlayTexture.DEFAULT_UV)
            .light(0x00F000F0)
            .normal(entry, 0.0f, 1.0f, 0.0f);
    }

    private static void vertex(VertexConsumer out, MatrixStack.Entry entry,
                               double x, double y, double z,
                               int red, int green, int blue, int alpha) {
        out.vertex(entry, (float)x, (float)y, (float)z)
            .color(red, green, blue, alpha);
    }
}
