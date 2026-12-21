package com.temog.notminelegacy.buildingbridges.configui.catalog;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import java.util.Objects;
public record NewSpec(ModConfig.Type type,ForgeConfigSpec spec,String fileName) {
    public NewSpec {
        Objects.requireNonNull(type);
        Objects.requireNonNull(spec);
        Objects.requireNonNull(fileName);
    }
}
