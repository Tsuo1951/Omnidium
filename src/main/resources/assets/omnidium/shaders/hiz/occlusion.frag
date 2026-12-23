#version 330 core

uniform sampler2D uHiZ0;
uniform sampler2D uHiZ1;
uniform sampler2D uHiZ2;

uniform sampler2D uSections;

uniform mat4 uViewProjection;

uniform ivec2 uScreenSize;

uniform int uSectionCount;
uniform int uResultWidth;

layout(location = 0) out vec4 fragColor;

const float DEPTH_BIAS = 0.000002;
const float PADDING = 2.0;

float decodeDepth(vec3 packedDepth) {
    vec3 bytes = floor(
        packedDepth * 255.0 + 0.5
    );

    return dot(
        bytes,
        vec3(65536.0, 256.0, 1.0)
    ) / 16777215.0;
}

float readDepth(ivec2 position, int level) {
    vec3 packedDepth;

    if (level == 0) {
        packedDepth = texelFetch(
            uHiZ0,
            position,
            0
        ).rgb;
    } else if (level == 1) {
        packedDepth = texelFetch(
            uHiZ1,
            position,
            0
        ).rgb;
    } else {
        packedDepth = texelFetch(
            uHiZ2,
            position,
            0
        ).rgb;
    }

    return decodeDepth(packedDepth);
}

bool testOcclusion(
    ivec2 minPixel,
    ivec2 maxPixel,
    float nearestDepth,
    int level
) {
    int tileSize = level == 0
        ? 4
        : (level == 1 ? 16 : 64);

    ivec2 start = minPixel / tileSize;
    ivec2 end = maxPixel / tileSize;

    ivec2 extent = end - start + 1;

    if (extent.x > 8 || extent.y > 8) {
        return false;
    }

    for (int y = 0; y < 8; y++) {
        if (y >= extent.y) {
            break;
        }

        for (int x = 0; x < 8; x++) {
            if (x >= extent.x) {
                break;
            }

            ivec2 position = start + ivec2(x, y);

            float depth = readDepth(
                position,
                level
            );

            if (!(depth > 0.0)
                    || !(nearestDepth > depth + DEPTH_BIAS)) {
                return false;
            }
        }
    }

    return true;
}

bool isOccluded(vec3 sectionOrigin) {
    vec3 minimum = sectionOrigin - vec3(PADDING);

    vec3 maximum = sectionOrigin
        + vec3(16.0 + PADDING);

    vec2 screenMin = vec2(1.0);
    vec2 screenMax = vec2(-1.0);

    float nearestDepth = 1.0;

    for (int i = 0; i < 8; i++) {
        vec3 corner = vec3(
            (i & 1) == 0 ? minimum.x : maximum.x,
            (i & 2) == 0 ? minimum.y : maximum.y,
            (i & 4) == 0 ? minimum.z : maximum.z
        );

        vec4 clip = uViewProjection * vec4(
            corner,
            1.0
        );

        if (any(isnan(clip)) || any(isinf(clip))) {
            return false;
        }

        if (clip.w <= 0.0001
                || clip.z <= -clip.w) {
            return false;
        }

        vec3 ndc = clip.xyz / clip.w;

        screenMin = min(screenMin, ndc.xy);
        screenMax = max(screenMax, ndc.xy);

        nearestDepth = min(
            nearestDepth,
            ndc.z * 0.5 + 0.5
        );
    }

    if (screenMax.x < -1.0
            || screenMin.x > 1.0
            || screenMax.y < -1.0
            || screenMin.y > 1.0) {
        return false;
    }

    screenMin = clamp(screenMin, -1.0, 1.0);
    screenMax = clamp(screenMax, -1.0, 1.0);

    vec2 resolution = vec2(uScreenSize);

    ivec2 minPixel = ivec2(
        floor((screenMin * 0.5 + 0.5) * resolution)
    ) - 1;

    ivec2 maxPixel = ivec2(
        ceil((screenMax * 0.5 + 0.5) * resolution)
    ) + 1;

    minPixel = clamp(
        minPixel,
        ivec2(0),
        uScreenSize - 1
    );

    maxPixel = clamp(
        maxPixel,
        ivec2(0),
        uScreenSize - 1
    );

    ivec2 extent = maxPixel - minPixel + 1;

    int largest = max(extent.x, extent.y);

    int level = largest <= 24
        ? 0
        : (largest <= 96 ? 1 : 2);

    if (testOcclusion(
            minPixel,
            maxPixel,
            nearestDepth,
            level)) {
        return true;
    }

    if (level > 0) {
        return testOcclusion(
            minPixel,
            maxPixel,
            nearestDepth,
            level - 1
        );
    }

    return false;
}

void main() {
    ivec2 position = ivec2(gl_FragCoord.xy);

    int index = position.y * uResultWidth
        + position.x;

    if (index >= uSectionCount) {
        fragColor = vec4(0.0);
        return;
    }

    vec3 sectionOrigin = texelFetch(
        uSections,
        position,
        0
    ).xyz;

    bool hidden = isOccluded(sectionOrigin);

    fragColor = vec4(
        hidden ? 1.0 : 0.0,
        0.0,
        0.0,
        1.0
    );
}
