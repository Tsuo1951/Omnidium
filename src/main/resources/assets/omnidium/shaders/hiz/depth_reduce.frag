#version 330 core

uniform sampler2D uDepth;
uniform bool uFirstPass;

layout(location = 0) out vec4 fragColor;

float decodeDepth(vec3 packedDepth) {
    vec3 bytes = floor(packedDepth * 255.0 + 0.5);

    return dot(
        bytes,
        vec3(65536.0, 256.0, 1.0)
    ) / 16777215.0;
}

vec3 encodeDepth(float depth) {
    uint value = uint(
        ceil(clamp(depth, 0.0, 1.0) * 16777215.0)
    );

    return vec3(
        float((value >> 16u) & 255u),
        float((value >> 8u) & 255u),
        float(value & 255u)
    ) / 255.0;
}

void main() {
    ivec2 origin = ivec2(gl_FragCoord.xy) * 4;
    ivec2 limit = textureSize(uDepth, 0) - 1;

    float maximumDepth = 0.0;

    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            ivec2 position = min(
                origin + ivec2(x, y),
                limit
            );

            vec4 sampleData = texelFetch(
                uDepth,
                position,
                0
            );

            float depth = uFirstPass
                ? sampleData.r
                : decodeDepth(sampleData.rgb);

            if (!(depth > 0.0 && depth <= 1.0)) {
                depth = 1.0;
            }

            maximumDepth = max(
                maximumDepth,
                depth
            );
        }
    }

    fragColor = vec4(
        encodeDepth(maximumDepth),
        1.0
    );
}
