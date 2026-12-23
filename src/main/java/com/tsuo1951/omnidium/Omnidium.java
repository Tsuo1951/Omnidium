package com.tsuo1951.omnidium;

import com.tsuo1951.omnidium.config.OmnidiumConfig;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(Omnidium.MOD_ID)
public final class Omnidium {

    public static final String MOD_ID = "omnidium";

    public Omnidium() {
        ModLoadingContext.get().registerConfig(
                ModConfig.Type.CLIENT,
                OmnidiumConfig.SPEC
        );
    }
}
