package com.storageesp;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Draws translucent boxes / outlines / tracer lines through walls using a custom
 * render pipeline with the depth test turned off. Based on Fabric's official
 * "Rendering in the World" example for 1.21.11.
 */
public final class EspRenderer {

    private static final RenderPipeline THROUGH_WALLS = RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("storageesp", "pipeline/through_walls"))
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .build());

    private static final ByteBufferBuilder ALLOCATOR = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    private static MappableRingBuffer vertexBuffer;

    private EspRenderer() {}

    public static void init() {
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(EspRenderer::onRender);
    }

    public static void close() {
        ALLOCATOR.close();
        if (vertexBuffer != null) {
            vertexBuffer.close();
            vertexBuffer = null;
        }
    }

    // ------------------------------------------------------------- extraction

    private static void onRender(WorldRenderContext context) {
        EspConfig cfg = EspConfig.get();
        if (!cfg.enabled || StorageEspMod.TARGETS.isEmpty()) return;
        if (!(cfg.fill || cfg.outline || cfg.tracers)) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        PoseStack matrices = context.matrices();
        Vec3 cam = context.worldState().cameraRenderState.pos;

        matrices.pushPose();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        Matrix4fc m = matrices.last().pose();

        BufferBuilder b = new BufferBuilder(ALLOCATOR, THROUGH_WALLS.getVertexFormatMode(), THROUGH_WALLS.getVertexFormat());

        float fillAlpha = cfg.fillOpacity / 100f;
        Vec3 look = mc.player.getViewVector(1.0f);
        Vec3 start = cam.add(look.scale(0.6));

        for (StorageEspMod.Target t : StorageEspMod.TARGETS) {
            AABB box = t.box();
            float r = ((t.rgb() >> 16) & 0xFF) / 255f;
            float g = ((t.rgb() >> 8) & 0xFF) / 255f;
            float bl = (t.rgb() & 0xFF) / 255f;
            Vec3 center = box.getCenter();
            double dist = center.distanceTo(cam);

            if (cfg.fill) {
                fillBox(m, b, (float) box.minX, (float) box.minY, (float) box.minZ,
                        (float) box.maxX, (float) box.maxY, (float) box.maxZ, r, g, bl, fillAlpha);
            }
            if (cfg.outline) {
                float th = (float) Math.max(0.008, 0.002 * dist); // keeps lines ~2px wide at any distance
                outline(m, b, box, th, r, g, bl, 1f);
            }
            if (cfg.tracers) {
                float w = (float) Math.max(0.004, 0.0012 * dist);
                ribbon(m, b, start.x, start.y, start.z, center.x, center.y, center.z, w, r, g, bl, 0.85f);
            }
        }

        matrices.popPose();

        // ---- drawing phase
        draw(mc, b);
    }

    private static void outline(Matrix4fc m, BufferBuilder b, AABB bx, float t, float r, float g, float bl, float a) {
        float x0 = (float) bx.minX, y0 = (float) bx.minY, z0 = (float) bx.minZ;
        float x1 = (float) bx.maxX, y1 = (float) bx.maxY, z1 = (float) bx.maxZ;
        float[] ys = {y0, y1}, zs = {z0, z1}, xs = {x0, x1};

        for (float y : ys) for (float z : zs) // edges along X
            fillBox(m, b, x0 - t, y - t, z - t, x1 + t, y + t, z + t, r, g, bl, a);
        for (float x : xs) for (float z : zs) // edges along Y
            fillBox(m, b, x - t, y0 - t, z - t, x + t, y1 + t, z + t, r, g, bl, a);
        for (float x : xs) for (float y : ys) // edges along Z
            fillBox(m, b, x - t, y - t, z0 - t, x + t, y + t, z1 + t, r, g, bl, a);
    }

    /** A thin line drawn as two crossed quads (visible from any angle). */
    private static void ribbon(Matrix4fc m, BufferBuilder b, double sx, double sy, double sz,
                               double ex, double ey, double ez, float w,
                               float r, float g, float bl, float a) {
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) return;
        dx /= len; dy /= len; dz /= len;

        double ux = 0, uy = 1, uz = 0;
        if (Math.abs(dy) > 0.99) { ux = 1; uy = 0; }

        double p1x = dy * uz - dz * uy, p1y = dz * ux - dx * uz, p1z = dx * uy - dy * ux;
        double pl = Math.sqrt(p1x * p1x + p1y * p1y + p1z * p1z);
        p1x /= pl; p1y /= pl; p1z /= pl;
        double p2x = dy * p1z - dz * p1y, p2y = dz * p1x - dx * p1z, p2z = dx * p1y - dy * p1x;

        quad2(m, b, sx, sy, sz, ex, ey, ez, p1x * w, p1y * w, p1z * w, r, g, bl, a);
        quad2(m, b, sx, sy, sz, ex, ey, ez, p2x * w, p2y * w, p2z * w, r, g, bl, a);
    }

    /** One quad from start to end, offset +-(ox,oy,oz), emitted with both windings. */
    private static void quad2(Matrix4fc m, BufferBuilder b, double sx, double sy, double sz,
                              double ex, double ey, double ez, double ox, double oy, double oz,
                              float r, float g, float bl, float a) {
        float[][] p = {
                {(float) (sx - ox), (float) (sy - oy), (float) (sz - oz)},
                {(float) (sx + ox), (float) (sy + oy), (float) (sz + oz)},
                {(float) (ex + ox), (float) (ey + oy), (float) (ez + oz)},
                {(float) (ex - ox), (float) (ey - oy), (float) (ez - oz)}};
        for (int i = 0; i < 4; i++) b.addVertex(m, p[i][0], p[i][1], p[i][2]).setColor(r, g, bl, a);
        for (int i = 3; i >= 0; i--) b.addVertex(m, p[i][0], p[i][1], p[i][2]).setColor(r, g, bl, a);
    }

    // Straight from Fabric's docs.
    private static void fillBox(Matrix4fc positionMatrix, BufferBuilder buffer, float minX, float minY, float minZ,
                                float maxX, float maxY, float maxZ, float red, float green, float blue, float alpha) {
        // Front Face
        buffer.addVertex(positionMatrix, minX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, maxY, maxZ).setColor(red, green, blue, alpha);

        // Back face
        buffer.addVertex(positionMatrix, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, minZ).setColor(red, green, blue, alpha);

        // Left face
        buffer.addVertex(positionMatrix, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, maxY, minZ).setColor(red, green, blue, alpha);

        // Right face
        buffer.addVertex(positionMatrix, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, maxZ).setColor(red, green, blue, alpha);

        // Top face
        buffer.addVertex(positionMatrix, minX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, maxY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, maxY, minZ).setColor(red, green, blue, alpha);

        // Bottom face
        buffer.addVertex(positionMatrix, minX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, minY, minZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, maxX, minY, maxZ).setColor(red, green, blue, alpha);
        buffer.addVertex(positionMatrix, minX, minY, maxZ).setColor(red, green, blue, alpha);
    }

    // ---------------------------------------------------------------- drawing

    private static void draw(Minecraft client, BufferBuilder buffer) {
        RenderPipeline pipeline = THROUGH_WALLS;

        MeshData builtBuffer = buffer.buildOrThrow();
        MeshData.DrawState drawParameters = builtBuffer.drawState();
        VertexFormat format = drawParameters.format();

        GpuBuffer vertices = upload(drawParameters, format, builtBuffer);

        GpuBuffer indices;
        VertexFormat.IndexType indexType;

        if (pipeline.getVertexFormatMode() == VertexFormat.Mode.QUADS) {
            // Sort the quads if there is translucency
            builtBuffer.sortQuads(ALLOCATOR, RenderSystem.getProjectionType().vertexSorting());
            indices = pipeline.getVertexFormat().uploadImmediateIndexBuffer(builtBuffer.indexBuffer());
            indexType = builtBuffer.drawState().indexType();
        } else {
            RenderSystem.AutoStorageIndexBuffer shapeIndexBuffer = RenderSystem.getSequentialBuffer(pipeline.getVertexFormatMode());
            indices = shapeIndexBuffer.getBuffer(drawParameters.indexCount());
            indexType = shapeIndexBuffer.type();
        }

        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrix(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);

        try (RenderPass renderPass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(() -> "storageesp render pass",
                        client.getMainRenderTarget().getColorTextureView(), OptionalInt.empty(),
                        client.getMainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
            renderPass.setPipeline(pipeline);

            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", dynamicTransforms);

            renderPass.setVertexBuffer(0, vertices);
            renderPass.setIndexBuffer(indices, indexType);

            renderPass.drawIndexed(0 / format.getVertexSize(), 0, drawParameters.indexCount(), 1);
        }

        builtBuffer.close();

        // Rotate the vertex buffer so we are less likely to use buffers that the GPU is using
        vertexBuffer.rotate();
    }

    private static GpuBuffer upload(MeshData.DrawState drawParameters, VertexFormat format, MeshData builtBuffer) {
        int vertexBufferSize = drawParameters.vertexCount() * format.getVertexSize();

        if (vertexBuffer == null || vertexBuffer.size() < vertexBufferSize) {
            if (vertexBuffer != null) vertexBuffer.close();
            vertexBuffer = new MappableRingBuffer(() -> "storageesp vertex buffer",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, vertexBufferSize);
        }

        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();

        try (GpuBuffer.MappedView mappedView = commandEncoder.mapBuffer(
                vertexBuffer.currentBuffer().slice(0, builtBuffer.vertexBuffer().remaining()), false, true)) {
            MemoryUtil.memCopy(builtBuffer.vertexBuffer(), mappedView.data());
        }

        return vertexBuffer.currentBuffer();
    }
}
