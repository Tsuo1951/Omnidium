package com.tsuo1951.omnidium.client.render.hiz;

import com.mojang.blaze3d.pipeline.RenderTarget;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

final class DepthCapture {

    private int program;
    private int vao;
    private int fbo;
    private int texture;
    private int pbo;

    private int width;
    private int height;

    private long fence;

    private static final int[] FLAGS = {
            GL_BLEND,
            GL_DEPTH_TEST,
            GL_CULL_FACE,
            GL_SCISSOR_TEST,
            GL_STENCIL_TEST,
            GL_DITHER,
            GL_RASTERIZER_DISCARD
    };

    private static int compileShader(int type, String source) {
        int shader = glCreateShader(type);

        glShaderSource(shader, source);
        glCompileShader(shader);

        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
            String log = glGetShaderInfoLog(shader);

            glDeleteShader(shader);

            throw new IllegalStateException(log);
        }

        return shader;
    }

    private void init() {
        program = glCreateProgram();

        int vertexShader = compileShader(GL_VERTEX_SHADER, """
                #version 150

                void main() {
                    vec2 p = vec2(
                        (gl_VertexID << 1) & 2,
                        gl_VertexID & 2
                    );

                    gl_Position = vec4(
                        p * 2.0 - 1.0,
                        0.0,
                        1.0
                    );
                }
                """);

        glAttachShader(program, vertexShader);
        glDeleteShader(vertexShader);

        int fragmentShader = compileShader(GL_FRAGMENT_SHADER, """
                #version 150

                uniform sampler2D sourceDepth;

                out vec4 result;

                void main() {
                    ivec2 base = ivec2(gl_FragCoord.xy) * 8;
                    ivec2 last = textureSize(sourceDepth, 0) - 1;

                    float depth = 0.0;

                    for (int y = 0; y < 8; y++) {
                        for (int x = 0; x < 8; x++) {
                            depth = max(
                                depth,
                                texelFetch(
                                    sourceDepth,
                                    min(base + ivec2(x, y), last),
                                    0
                                ).r
                            );
                        }
                    }

                    int q = int(
                        ceil(clamp(depth, 0.0, 1.0) * 16777215.0)
                    );

                    result = vec4(
                        q >> 16,
                        (q >> 8) & 255,
                        q & 255,
                        173
                    ) / 255.0;
                }
                """);

        glAttachShader(program, fragmentShader);
        glDeleteShader(fragmentShader);

        glLinkProgram(program);

        if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
            throw new IllegalStateException(
                    glGetProgramInfoLog(program)
            );
        }

        vao = glGenVertexArrays();
        fbo = glGenFramebuffers();
        texture = glGenTextures();
        pbo = glGenBuffers();
    }

    boolean pending() {
        return fence != 0;
    }

    void submit(RenderTarget target) {
        if (program == 0) {
            init();
        }

        int[] mask = new int[4];
        glGetIntegerv(GL_COLOR_WRITEMASK, mask);

        for (int channel : mask) {
            if (channel == 0) {
                return;
            }
        }

        float[] range = new float[2];
        glGetFloatv(GL_DEPTH_RANGE, range);

        if (range[0] != 0f || range[1] != 1f) {
            return;
        }

        int previousProgram =
                glGetInteger(GL_CURRENT_PROGRAM);

        int previousVAO =
                glGetInteger(GL_VERTEX_ARRAY_BINDING);

        int previousDraw =
                glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);

        int previousRead =
                glGetInteger(GL_READ_FRAMEBUFFER_BINDING);

        int previousPack =
                glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);

        int previousUnit =
                glGetInteger(GL_ACTIVE_TEXTURE);

        int[] viewport = new int[4];

        glGetIntegerv(GL_VIEWPORT, viewport);

        if (viewport[0] != 0
                || viewport[1] != 0
                || viewport[2] != target.width
                || viewport[3] != target.height
                || glGetInteger(GL_PACK_ROW_LENGTH) != 0
                || glGetInteger(GL_PACK_SKIP_PIXELS) != 0
                || glGetInteger(GL_PACK_SKIP_ROWS) != 0
                || glGetInteger(GL_PACK_ALIGNMENT) > 4
                || glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING) != 0) {
            return;
        }

        boolean[] enabled = new boolean[FLAGS.length];

        for (int i = 0; i < FLAGS.length; i++) {
            enabled[i] = glIsEnabled(FLAGS[i]);
        }

        glActiveTexture(GL_TEXTURE0);

        int previousTexture =
                glGetInteger(GL_TEXTURE_BINDING_2D);

        try {
            if (glGetInteger(GL_SAMPLER_BINDING) != 0) {
                return;
            }

            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo);

            int newWidth = (target.width + 7) / 8;
            int newHeight = (target.height + 7) / 8;

            if (width != newWidth || height != newHeight) {
                width = newWidth;
                height = newHeight;

                glBindTexture(GL_TEXTURE_2D, texture);

                glTexParameteri(
                        GL_TEXTURE_2D,
                        GL_TEXTURE_MIN_FILTER,
                        GL_NEAREST
                );

                glTexParameteri(
                        GL_TEXTURE_2D,
                        GL_TEXTURE_MAG_FILTER,
                        GL_NEAREST
                );

                glTexImage2D(
                        GL_TEXTURE_2D,
                        0,
                        GL_RGBA8,
                        width,
                        height,
                        0,
                        GL_RGBA,
                        GL_UNSIGNED_BYTE,
                        0L
                );

                glFramebufferTexture2D(
                        GL_FRAMEBUFFER,
                        GL_COLOR_ATTACHMENT0,
                        GL_TEXTURE_2D,
                        texture,
                        0
                );

                if (glCheckFramebufferStatus(GL_FRAMEBUFFER)
                        != GL_FRAMEBUFFER_COMPLETE) {

                    throw new IllegalStateException(
                            "Incomplete Hi-Z framebuffer"
                    );
                }
            }

            glBufferData(
                    GL_PIXEL_PACK_BUFFER,
                    4L * width * height,
                    GL_STREAM_READ
            );

            for (int flag : FLAGS) {
                glDisable(flag);
            }

            glViewport(0, 0, width, height);

            glUseProgram(program);

            glUniform1i(
                    glGetUniformLocation(program, "sourceDepth"),
                    0
            );

            glBindVertexArray(vao);

            glBindTexture(
                    GL_TEXTURE_2D,
                    target.getDepthTextureId()
            );

            glDrawArrays(GL_TRIANGLES, 0, 3);

            glReadPixels(
                    0,
                    0,
                    width,
                    height,
                    GL_RGBA,
                    GL_UNSIGNED_BYTE,
                    0L
            );

            fence = glFenceSync(
                    GL_SYNC_GPU_COMMANDS_COMPLETE,
                    0
            );

            if (fence == 0) {
                throw new IllegalStateException(
                        "Failed to create Hi-Z synchronization fence"
                );
            }

        } finally {
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            glActiveTexture(previousUnit);

            glBindBuffer(
                    GL_PIXEL_PACK_BUFFER,
                    previousPack
            );

            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    previousDraw
            );

            glBindFramebuffer(
                    GL_READ_FRAMEBUFFER,
                    previousRead
            );

            glViewport(
                    viewport[0],
                    viewport[1],
                    viewport[2],
                    viewport[3]
            );

            glBindVertexArray(previousVAO);
            glUseProgram(previousProgram);

            for (int i = 0; i < FLAGS.length; i++) {
                if (enabled[i]) {
                    glEnable(FLAGS[i]);
                } else {
                    glDisable(FLAGS[i]);
                }
            }
        }
    }

    DepthPyramid poll(
            int sourceWidth,
            int sourceHeight,
            boolean valid) {

        int status = glClientWaitSync(fence, 0, 0L);

        if (status == GL_TIMEOUT_EXPIRED) {
            return null;
        }

        glDeleteSync(fence);
        fence = 0;

        if (status == GL_WAIT_FAILED) {
            throw new IllegalStateException(
                    "Hi-Z synchronization failed"
            );
        }

        if (!valid) {
            return null;
        }

        int previousPack =
                glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);

        try {
            glBindBuffer(GL_PIXEL_PACK_BUFFER, pbo);

            ByteBuffer data = glMapBufferRange(
                    GL_PIXEL_PACK_BUFFER,
                    0,
                    4L * width * height,
                    GL_MAP_READ_BIT
            );

            if (data == null) {
                throw new IllegalStateException(
                        "Failed to map Hi-Z buffer"
                );
            }

            try {
                return new DepthPyramid(
                        sourceWidth,
                        sourceHeight,
                        data
                );

            } finally {
                if (!glUnmapBuffer(GL_PIXEL_PACK_BUFFER)) {
                    throw new IllegalStateException(
                            "Invalid Hi-Z buffer"
                    );
                }
            }

        } finally {
            glBindBuffer(
                    GL_PIXEL_PACK_BUFFER,
                    previousPack
            );
        }
    }

    void release() {
        if (fence != 0) glDeleteSync(fence);
        if (program != 0) glDeleteProgram(program);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (fbo != 0) glDeleteFramebuffers(fbo);
        if (texture != 0) glDeleteTextures(texture);
        if (pbo != 0) glDeleteBuffers(pbo);

        fence = 0;
        program = 0;
        vao = 0;
        fbo = 0;
        texture = 0;
        pbo = 0;
        width = 0;
        height = 0;
    }
}
