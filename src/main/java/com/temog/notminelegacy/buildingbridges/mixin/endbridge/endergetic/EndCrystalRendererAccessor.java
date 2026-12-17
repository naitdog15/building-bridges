package com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Write access to the end crystal's render type, which Endergetic replaces during client setup. */
@Mixin(EndCrystalRenderer.class)
public interface EndCrystalRendererAccessor {
    @Mutable
    @Accessor("RENDER_TYPE")
    static void buildingbridges$setRenderType(RenderType type) {
        throw new AssertionError();
    }
}
