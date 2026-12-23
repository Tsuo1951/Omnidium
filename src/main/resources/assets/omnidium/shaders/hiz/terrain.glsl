uniform sampler2D uOmniVisibility;
uniform int uOmniRow;

bool omniHidden(uint drawId) {
    if (uOmniRow <= 0 || drawId >= 256u) return false;
    vec4 mask = texelFetch(uOmniVisibility, ivec2(int(drawId), uOmniRow - 1), 0);
    return mask.a > 0.99 && mask.r > 0.99;
}
