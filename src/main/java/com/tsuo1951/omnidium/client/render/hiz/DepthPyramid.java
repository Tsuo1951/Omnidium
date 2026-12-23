package com.tsuo1951.omnidium.client.render.hiz;

import java.nio.ByteBuffer;

import org.joml.Matrix4fc;
import org.joml.Vector4f;

final class DepthPyramid {

    private final float[][] levels;
    private final int[] widths;

    private final int width;
    private final int height;

    private final Vector4f point = new Vector4f();

    DepthPyramid(
            int width,
            int height,
            ByteBuffer data) {

        this.width = width;
        this.height = height;

        int w = (width + 7) / 8;
        int h = (height + 7) / 8;

        int count = 33 - Integer.numberOfLeadingZeros(
                Math.max(w, h) - 1
        );

        levels = new float[count][];
        widths = new int[count];

        widths[0] = w;
        levels[0] = new float[w * h];

        for (int i = 0; i < w * h; i++) {
            int offset = i * 4;

            if ((data.get(offset + 3) & 255) != 173) {
                throw new IllegalStateException(
                        "Invalid Hi-Z readback marker"
                );
            }

            int value = ((data.get(offset) & 255) << 16)
                    | ((data.get(offset + 1) & 255) << 8)
                    | (data.get(offset + 2) & 255);

            levels[0][i] = value == 0
                    ? 1f
                    : value / 16777215f;
        }

        for (int level = 1; level < count; level++) {
            int stride = (w + 1) / 2;

            widths[level] = stride;

            float[] previous = levels[level - 1];

            float[] next = levels[level] =
                    new float[stride * ((h + 1) / 2)];

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int destination = (y / 2) * stride + x / 2;

                    next[destination] = Math.max(
                            next[destination],
                            previous[y * w + x]
                    );
                }
            }

            w = stride;
            h = (h + 1) / 2;
        }
    }

    boolean hidden(
            Matrix4fc matrix,
            float x,
            float y,
            float z) {

        float left = 1f;
        float bottom = 1f;
        float right = -1f;
        float top = -1f;
        float near = 1f;

        for (int i = 0; i < 8; i++) {
            matrix.transform(point.set(
                    x + ((i & 1) == 0 ? -2 : 18),
                    y + ((i & 2) == 0 ? -2 : 18),
                    z + ((i & 4) == 0 ? -2 : 18),
                    1f
            ));

            if (!(point.w > 0
                    && Math.abs(point.x) < point.w
                    && Math.abs(point.y) < point.w
                    && Math.abs(point.z) < point.w)) {
                return false;
            }

            float u = point.x / point.w;
            float v = point.y / point.w;

            left = Math.min(left, u);
            right = Math.max(right, u);

            bottom = Math.min(bottom, v);
            top = Math.max(top, v);

            near = Math.min(
                    near,
                    (point.z / point.w + 1f) * 0.5f
            );
        }

        int x0 = Math.max(
                0,
                (int) ((left + 1f) * width * 0.5f) - 1
        ) / 8;

        int y0 = Math.max(
                0,
                (int) ((bottom + 1f) * height * 0.5f) - 1
        ) / 8;

        int x1 = Math.min(
                width - 1,
                (int) ((right + 1f) * width * 0.5f) + 1
        ) / 8;

        int y1 = Math.min(
                height - 1,
                (int) ((top + 1f) * height * 0.5f) + 1
        ) / 8;

        int level = 0;

        while (x1 - x0 > 2 || y1 - y0 > 2) {
            x0 >>= 1;
            y0 >>= 1;
            x1 >>= 1;
            y1 >>= 1;

            level++;
        }

        float[] layer = levels[level];
        int stride = widths[level];

        for (int j = y0; j <= y1; j++) {
            for (int i = x0; i <= x1; i++) {
                float depth = layer[j * stride + i];

                if (!(near > depth + 0.000002f)) {
                    return false;
                }
            }
        }

        return true;
    }
}
