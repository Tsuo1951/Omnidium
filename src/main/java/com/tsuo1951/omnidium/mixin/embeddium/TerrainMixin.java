package com.tsuo1951.omnidium.mixin.embeddium;

import com.tsuo1951.omnidium.client.render.hiz.HiZ;
import me.jellysquid.mods.sodium.client.gl.device.CommandList;
import me.jellysquid.mods.sodium.client.render.chunk.*;
import me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import me.jellysquid.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import me.jellysquid.mods.sodium.client.render.viewport.CameraTransform;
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

    @Inject(method = "getVisibleFaces", at = @At("HEAD"), cancellable = true)
    private static void omnidium$cull(
            int ox, int oy, int oz,
            int x, int y, int z,
            CallbackInfoReturnable<Integer> cir) {
        if (HiZ.hidden(x, y, z)) {
            cir.setReturnValue(0);
        }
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
