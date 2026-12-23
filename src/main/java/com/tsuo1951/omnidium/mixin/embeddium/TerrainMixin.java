package com.tsuo1951.omnidium.mixin.embeddium;

import com.tsuo1951.omnidium.client.render.hiz.HiZ;
import me.jellysquid.mods.sodium.client.gl.device.CommandList;
import me.jellysquid.mods.sodium.client.render.chunk.*;
import me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import me.jellysquid.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import me.jellysquid.mods.sodium.client.render.viewport.CameraTransform;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion;
import me.jellysquid.mods.sodium.client.render.chunk.shader.ChunkShaderInterface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
abstract class TerrainMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private void omnidium$begin(
            ChunkRenderMatrices matrices,
            CommandList commands,
            ChunkRenderListIterable lists,
            TerrainRenderPass pass,
            CameraTransform camera,
            CallbackInfo ci) {
        HiZ.begin(matrices, pass, camera);
    }

    @Inject(method = "setModelMatrixUniforms", at = @At("RETURN"))
    private static void omnidium$region(ChunkShaderInterface shader, RenderRegion region,
                                        CameraTransform camera, CallbackInfo ci) {
        HiZ.region(region, camera);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void omnidium$end(CallbackInfo ci) {
        HiZ.end();
    }

    @Inject(method = "delete", at = @At("HEAD"))
    private void omnidium$delete(CallbackInfo ci) {
        HiZ.close();
    }
}
