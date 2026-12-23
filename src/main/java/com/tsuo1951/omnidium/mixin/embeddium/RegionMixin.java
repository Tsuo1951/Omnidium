package com.tsuo1951.omnidium.mixin.embeddium;

import com.tsuo1951.omnidium.client.render.hiz.HiZ;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderRegion.class, remap = false)
abstract class RegionMixin {

    @Inject(method = "removeSection", at = @At("HEAD"))
    private void omnidium$removed(CallbackInfo ci) {
        HiZ.invalidate();
    }
}
