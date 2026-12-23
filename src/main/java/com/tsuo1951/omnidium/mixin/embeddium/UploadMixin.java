package com.tsuo1951.omnidium.mixin.embeddium;

import com.tsuo1951.omnidium.client.render.hiz.HiZ;
import java.util.Collection;
import me.jellysquid.mods.sodium.client.gl.device.CommandList;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderRegionManager.class, remap = false)
abstract class UploadMixin {

    @Inject(
        method = "uploadMeshes(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;Ljava/util/Collection;)V",
        at = @At("HEAD")
    )
    private void omnidium$invalidate(
            CommandList commands,
            Collection<?> results,
            CallbackInfo ci) {
        if (!results.isEmpty()) {
            HiZ.invalidate();
        }
    }
}
