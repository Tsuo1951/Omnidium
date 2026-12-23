package com.tsuo1951.omnidium.mixin.embeddium;

import com.mojang.logging.LogUtils;
import me.jellysquid.mods.sodium.client.gl.shader.ShaderLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ShaderLoader.class, remap = false)
abstract class ShaderLoaderMixin {
    @Inject(method = "getShaderSource", at = @At("RETURN"), cancellable = true)
    private static void omnidium$patch(ResourceLocation id, CallbackInfoReturnable<String> cir) {
        if (!"sodium:blocks/block_layer_opaque.vsh".equals(id.toString())
                || ModList.get().isLoaded("oculus")) return;
        String src = cir.getReturnValue();
        String entry = "void main()";
        String init = "_vert_init();";
        int main = src.indexOf(entry);
        int start = src.indexOf(init, main);
        if (main < 0 || start < 0 || !src.contains("_draw_id") || src.contains("uOmniRow")) {
            LogUtils.getLogger().warn("[Omnidium] Unrecognized terrain vertex shader, skipping Hi-Z");
            return;
        }
        String code = ShaderLoader.getShaderSource(new ResourceLocation("omnidium", "hiz/terrain.glsl"));
        int after = start + init.length();
        cir.setReturnValue(src.substring(0, main) + code + "\n"
                + src.substring(main, after)
                + "\n    if (omniHidden(_draw_id)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }\n"
                + src.substring(after));
    }
}
