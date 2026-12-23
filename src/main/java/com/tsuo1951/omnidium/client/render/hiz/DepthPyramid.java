package com.tsuo1951.omnidium.client.render.hiz;

import com.mojang.logging.LogUtils;
import com.tsuo1951.omnidium.config.OmnidiumConfig;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.nio.ByteBuffer;

final class DepthPyramid {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int TILE_SIZE = 8;
    private static final float DEPTH_BIAS = 0.000002f;
    private static final float SECTION_PADDING = 2.0f;

    private static final float SECTION_SIZE =
            16.0f + SECTION_PADDING * 2.0f;

    private static final float HALF_SIZE =
            SECTION_SIZE * 0.5f;

    private static final int KEEP = 0;
    private static final int OCCLUDED = 1;
    private static final int OUTSIDE = 2;
    private static final int INCONCLUSIVE = 3;

    private final float[][] levels;
    private final int[] widths;

    private final int width;
    private final int height;

    private final float halfWidth;
    private final float halfHeight;

    private final Vector4f point = new Vector4f();

    private final boolean debug;

    private int tested;
    private int rejected;
    private int earlyVisible;
    private int subdivisions;
    private int extraRejected;
    private int refinements;
    private int nearPlane;

    DepthPyramid(
            int width,
            int height,
            ByteBuffer data) {

        this.width = width;
        this.height = height;

        this.halfWidth = width * 0.5f;
        this.halfHeight = height * 0.5f;

        this.debug = OmnidiumConfig.HIZ_DEBUG.get();

        int w = (width + TILE_SIZE - 1) / TILE_SIZE;
        int h = (height + TILE_SIZE - 1) / TILE_SIZE;

        int count = 33 - Integer.numberOfLeadingZeros(
                Math.max(w, h) - 1
        );

        levels = new float[count][];
        widths = new int[count];

        widths[0] = w;
        levels[0] = new float[w * h];

        float minDepth = 1.0f;
        float maxDepth = 0.0f;

        int zeroSamples = 0;
        int backgroundSamples = 0;

        for (int i = 0; i < w * h; i++) {
            int offset = i << 2;

            if ((data.get(offset + 3) & 255) != 173) {
                throw new IllegalStateException(
                        "Invalid Hi-Z readback marker"
                );
            }

            int value =
                    ((data.get(offset) & 255) << 16)
                    | ((data.get(offset + 1) & 255) << 8)
                    | (data.get(offset + 2) & 255);

            float depth;

            if (value == 0) {
                zeroSamples++;
                depth = 1.0f;
            } else {
                depth = value / 16777215.0f;
            }

            if (value == 16777215) {
                backgroundSamples++;
            }

            levels[0][i] = depth;

            minDepth = Math.min(minDepth, depth);
            maxDepth = Math.max(maxDepth, depth);
        }

        buildPyramid(w, h);

        if (debug) {
            LOGGER.info(
                    "[Omnidium] Hi-Z depth {}x{}, levels={}, min={}, max={}, zero={}, background={}, total={}",
                    w,
                    h,
                    count,
                    minDepth,
                    maxDepth,
                    zeroSamples,
                    backgroundSamples,
                    w * h
            );
        }
    }

    private void buildPyramid(int w, int h) {
        for (int level = 1; level < levels.length; level++) {

            int nextWidth = (w + 1) >> 1;
            int nextHeight = (h + 1) >> 1;

            widths[level] = nextWidth;

            float[] previous = levels[level - 1];

            float[] next =
                    new float[nextWidth * nextHeight];

            levels[level] = next;

            for (int y = 0; y < nextHeight; y++) {
                int sourceY = y << 1;
                int sourceY1 = Math.min(sourceY + 1, h - 1);

                int row0 = sourceY * w;
                int row1 = sourceY1 * w;

                int destination = y * nextWidth;

                for (int x = 0; x < nextWidth; x++) {
                    int sourceX = x << 1;

                    int sourceX1 = Math.min(
                            sourceX + 1,
                            w - 1
                    );

                    float a = previous[row0 + sourceX];
                    float b = previous[row0 + sourceX1];
                    float c = previous[row1 + sourceX];
                    float d = previous[row1 + sourceX1];

                    next[destination + x] = Math.max(
                            Math.max(a, b),
                            Math.max(c, d)
                    );
                }
            }

            w = nextWidth;
            h = nextHeight;
        }
    }

    boolean hidden(
            Matrix4fc matrix,
            float x,
            float y,
            float z) {

        float minX = x - SECTION_PADDING;
        float minY = y - SECTION_PADDING;
        float minZ = z - SECTION_PADDING;

        int result = testBox(
                matrix,
                minX,
                minY,
                minZ,
                SECTION_SIZE
        );

        if (result == OCCLUDED) {
            return record(true);
        }

        if (result != INCONCLUSIVE) {
            return record(false);
        }

        if (debug) {
            subdivisions++;
        }

        boolean hasProjectedVolume = false;

        for (int i = 0; i < 8; i++) {

            float childX = minX
                    + ((i & 1) != 0 ? HALF_SIZE : 0.0f);

            float childY = minY
                    + ((i & 2) != 0 ? HALF_SIZE : 0.0f);

            float childZ = minZ
                    + ((i & 4) != 0 ? HALF_SIZE : 0.0f);

            int childResult = testBox(
                    matrix,
                    childX,
                    childY,
                    childZ,
                    HALF_SIZE
            );

            if (childResult == OUTSIDE) {
                continue;
            }

            if (childResult != OCCLUDED) {
                return record(false);
            }

            hasProjectedVolume = true;
        }

        if (hasProjectedVolume && debug) {
            extraRejected++;
        }

        return record(hasProjectedVolume);
    }

    private int testBox(
            Matrix4fc matrix,
            float x,
            float y,
            float z,
            float size) {

        float left = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;

        float bottom = Float.POSITIVE_INFINITY;
        float top = Float.NEGATIVE_INFINITY;

        float nearestDepth = 1.0f;

        float maxX = x + size;
        float maxY = y + size;
        float maxZ = z + size;

        float[] baseLevel = levels[0];
        int baseWidth = widths[0];

        for (int i = 0; i < 8; i++) {

            point.set(
                    (i & 1) == 0 ? x : maxX,
                    (i & 2) == 0 ? y : maxY,
                    (i & 4) == 0 ? z : maxZ,
                    1.0f
            );

            matrix.transform(point);

            if (!Float.isFinite(point.w)
                    || !Float.isFinite(point.x)
                    || !Float.isFinite(point.y)
                    || !Float.isFinite(point.z)
                    || point.w <= 0.0001f
                    || point.z <= -point.w) {

                if (debug) {
                    nearPlane++;
                }

                return KEEP;
            }

            float inverseW = 1.0f / point.w;

            float screenX =
                    (point.x * inverseW + 1.0f) * halfWidth;

            float screenY =
                    (point.y * inverseW + 1.0f) * halfHeight;

            float depth =
                    point.z * inverseW * 0.5f + 0.5f;

            if (!Float.isFinite(screenX)
                    || !Float.isFinite(screenY)
                    || !Float.isFinite(depth)) {
                return KEEP;
            }

            if (screenX >= 0.0f
                    && screenX < width
                    && screenY >= 0.0f
                    && screenY < height) {

                int sampleX = (int) screenX / TILE_SIZE;
                int sampleY = (int) screenY / TILE_SIZE;

                float sampledDepth = baseLevel[
                        sampleY * baseWidth + sampleX
                ];

                if (depth <= sampledDepth + DEPTH_BIAS) {

                    if (debug) {
                        earlyVisible++;
                    }

                    return KEEP;
                }
            }

            left = Math.min(left, screenX);
            right = Math.max(right, screenX);

            bottom = Math.min(bottom, screenY);
            top = Math.max(top, screenY);

            nearestDepth = Math.min(nearestDepth, depth);
        }

        if (right < 0.0f
                || left > width
                || top < 0.0f
                || bottom > height) {
            return OUTSIDE;
        }

        left = Math.max(0.0f, left);
        right = Math.min(width, right);

        bottom = Math.max(0.0f, bottom);
        top = Math.min(height, top);

        int x0 = Math.max(
                0,
                (int) left - 1
        ) / TILE_SIZE;

        int y0 = Math.max(
                0,
                (int) bottom - 1
        ) / TILE_SIZE;

        int x1 = Math.min(
                width - 1,
                (int) right + 1
        ) / TILE_SIZE;

        int y1 = Math.min(
                height - 1,
                (int) top + 1
        ) / TILE_SIZE;

        if (x0 > x1 || y0 > y1) {
            return KEEP;
        }

        int level = 0;

        while (level + 1 < levels.length
                && ((x1 >> level) - (x0 >> level) > 2
                || (y1 >> level) - (y0 >> level) > 2)) {
            level++;
        }

        int startX = x0 >> level;
        int startY = y0 >> level;

        int endX = x1 >> level;
        int endY = y1 >> level;

        for (int cellY = startY; cellY <= endY; cellY++) {
            for (int cellX = startX; cellX <= endX; cellX++) {

                if (!testCell(
                        level,
                        cellX,
                        cellY,
                        x0,
                        y0,
                        x1,
                        y1,
                        nearestDepth)) {

                    return INCONCLUSIVE;
                }
            }
        }

        return OCCLUDED;
    }

    private boolean testCell(
            int level,
            int cellX,
            int cellY,
            int x0,
            int y0,
            int x1,
            int y1,
            float nearestDepth) {

        int size = 1 << level;

        int cellMinX = cellX * size;
        int cellMinY = cellY * size;

        int cellMaxX = cellMinX + size - 1;
        int cellMaxY = cellMinY + size - 1;

        if (cellMinX > x1
                || cellMinY > y1
                || cellMaxX < x0
                || cellMaxY < y0) {
            return true;
        }

        float depth = levels[level][
                cellY * widths[level] + cellX
        ];

        if (nearestDepth > depth + DEPTH_BIAS) {
            return true;
        }

        if (level == 0) {
            return false;
        }

        if (cellMinX >= x0
                && cellMinY >= y0
                && cellMaxX <= x1
                && cellMaxY <= y1) {
            return false;
        }

        if (debug) {
            refinements++;
        }

        int childLevel = level - 1;

        int childX = cellX << 1;
        int childY = cellY << 1;

        return testCell(
                childLevel,
                childX,
                childY,
                x0, y0, x1, y1,
                nearestDepth
        ) && testCell(
                childLevel,
                childX + 1,
                childY,
                x0, y0, x1, y1,
                nearestDepth
        ) && testCell(
                childLevel,
                childX,
                childY + 1,
                x0, y0, x1, y1,
                nearestDepth
        ) && testCell(
                childLevel,
                childX + 1,
                childY + 1,
                x0, y0, x1, y1,
                nearestDepth
        );
    }

    private boolean record(boolean hidden) {
        if (!debug) {
            return hidden;
        }

        tested++;

        if (hidden) {
            rejected++;
        }

        if ((tested & 127) == 0) {
            LOGGER.info(
                    "[Omnidium] Hi-Z tested={}, rejected={}, earlyVisible={}, subdivisions={}, extraRejected={}, refinements={}, nearPlane={}",
                    tested,
                    rejected,
                    earlyVisible,
                    subdivisions,
                    extraRejected,
                    refinements,
                    nearPlane
            );
        }

        return hidden;
    }
}
