package com.tsuo1951.omnidium.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class OmnidiumConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue HIZ_CULLING;
    public static final ForgeConfigSpec.BooleanValue HIZ_DEBUG;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("hiz");

        HIZ_CULLING = builder
                .comment("Enables hierarchical Z-buffer occlusion culling")
                .define("enabled", false);

        HIZ_DEBUG = builder
                .comment("Enables Hi-Z culling statistics")
                .define("debug", false);

        builder.pop();

        SPEC = builder.build();
    }

    private OmnidiumConfig() {}
}
