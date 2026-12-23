package com.tsuo1951.omnidium.client.render.hiz;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import com.tsuo1951.omnidium.config.OmnidiumConfig;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import me.jellysquid.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import me.jellysquid.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import me.jellysquid.mods.sodium.client.render.viewport.CameraTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.slf4j.Logger;

import static org.lwjgl.opengl.GL33C.*;

public final class HiZ {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Matrix4f VP = new Matrix4f();
    private static final Matrix4f CURRENT = new Matrix4f();

    private static final Long2ByteOpenHashMap CACHE =
            new Long2ByteOpenHashMap();

    private static DepthCapture capture;
    private static DepthPyramid pyramid;

    private static boolean failed;
    private static boolean active;
    private static boolean submit;
    private static boolean valid;

    private static double cx, cy, cz;

    private static int width, height, depth;
    private static int stable, tested, rejected, frames;

    private static Object world;

    private HiZ() {}

    public static void invalidate() {
        valid = false;
        active = false;
        submit = false;
        stable = 0;
        pyramid = null;

        if (!CACHE.isEmpty()) {
            CACHE.clear();
        }
    }

    public static void begin(
            ChunkRenderMatrices matrices,
            TerrainRenderPass pass,
            CameraTransform camera) {

        active = false;
        submit = false;

        if (!OmnidiumConfig.HIZ_CULLING.get()) {
            if (capture != null) {
                close();
            }

            return;
        }

        if (failed || pass != DefaultTerrainRenderPasses.SOLID) {
            return;
        }

        try {
            if (capture == null) {
                if (ModList.get().isLoaded("oculus")
                        || !GL.getCapabilities().OpenGL33) {

                    failed = true;

                    LOGGER.warn(
                            "[Omnidium] Hi-Z requires OpenGL 3.3 and no Oculus"
                    );

                    return;
                }

                capture = new DepthCapture();

                LOGGER.info(
                        "[Omnidium] Hi-Z enabled on {}",
                        glGetString(GL_RENDERER)
                );
            }

            Minecraft minecraft = Minecraft.getInstance();
            RenderTarget target = minecraft.getMainRenderTarget();

            if (minecraft.level == null
                    || target.getDepthTextureId() <= 0
                    || target.width <= 0
                    || target.height <= 0
                    || target.width != target.viewWidth
                    || target.height != target.viewHeight
                    || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)
                    != target.frameBufferId) {

                invalidate();
                return;
            }

            CURRENT.set(matrices.projection())
                    .mul(matrices.modelView());

            if (world != minecraft.level
                    || camera.x != cx
                    || camera.y != cy
                    || camera.z != cz
                    || width != target.width
                    || height != target.height
                    || depth != target.getDepthTextureId()
                    || !VP.equals(CURRENT)
                    || stable >= 120) {

                invalidate();

                world = minecraft.level;

                cx = camera.x;
                cy = camera.y;
                cz = camera.z;

                width = target.width;
                height = target.height;
                depth = target.getDepthTextureId();

                VP.set(CURRENT);
            }

            if (capture.pending()) {
                pyramid = capture.poll(width, height, valid);
            }

            stable++;

            active = pyramid != null;

            submit = !active
                    && !capture.pending()
                    && stable >= 5
                    && stable % 5 == 0;

            tested = 0;
            rejected = 0;

        } catch (RuntimeException exception) {
            disable(exception);
        }
    }

    public static boolean hidden(int x, int y, int z) {
        if (!active || pyramid == null) {
            return false;
        }

        long key = SectionPos.asLong(x, y, z);
        byte result = CACHE.get(key);

        if (result == 0) {
            boolean hidden = pyramid.hidden(
                    VP,
                    (float) (16.0 * x - cx),
                    (float) (16.0 * y - cy),
                    (float) (16.0 * z - cz)
            );

            result = (byte) (hidden ? 2 : 1);

            CACHE.put(key, result);
        }

        tested++;

        if (result == 2) {
            rejected++;
        }

        return result == 2;
    }

    public static void end() {
        if (active
                && OmnidiumConfig.HIZ_DEBUG.get()
                && frames++ % 100 == 0) {

            LOGGER.info(
                    "[Omnidium] Hi-Z rejected {} of {} section tests",
                    rejected,
                    tested
            );
        }

        active = false;

        if (!submit) {
            return;
        }

        submit = false;

        try {
            RenderTarget target =
                    Minecraft.getInstance().getMainRenderTarget();

            int depthFunc = glGetInteger(GL_DEPTH_FUNC);

            if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)
                    != target.frameBufferId
                    || (depthFunc != GL_LEQUAL
                    && depthFunc != GL_LESS)) {
                return;
            }

            capture.submit(target);
            valid = capture.pending();

        } catch (RuntimeException exception) {
            disable(exception);
        }
    }

    private static void disable(RuntimeException exception) {
        failed = true;
        invalidate();

        if (capture != null) {
            capture.release();
            capture = null;
        }

        LOGGER.warn(
                "[Omnidium] Hi-Z disabled for this session",
                exception
        );
    }

    public static void close() {
        invalidate();

        world = null;

        if (capture != null) {
            capture.release();
            capture = null;
        }
    }
}
