package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.blackgear.platform.core.util.config.ConfigBuilder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesVbGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * User ruling: with Vanilla Backport + Building Bridges + The Dunes (Dunes "vb" module enabled),
 * VB's Sulfur Caves must not generate in the OVERWORLD; VB sulfur lives only in the Dunes Sulfur
 * Wastes. Wraps the {@code ConfigBuilder.ConfigValue.get()} call inside {@code addBiomes} and returns
 * false for {@code VanillaBackport.COMMON_CONFIG.hasSulfurCaves} only (identity check), leaving
 * hasPaleGarden / hasDappledForest untouched. VB's own config file is NOT modified.
 *
 * <p>FRAGILE on VB updates: depends on {@code com.blackgear.vanillabackport.common.integrations.compat.terrablender.OverworldRegion#addBiomes}, the Platform
 * {@code ConfigBuilder$ConfigValue.get()} call and the {@code hasSulfurCaves} field. Sibling
 * mixin covers the other VB read site. Gated in BuildingBridgesMixinPlugin.
 */
@Pseudo
@Mixin(targets = "com.blackgear.vanillabackport.common.integrations.compat.terrablender.OverworldRegion", remap = false)
public abstract class VBSulfurCavesTerraBlenderMixin {
    @WrapOperation(
            require = 0,
        method = "addBiomes",
        at = @At(
            value = "INVOKE",
            target = "Lcom/blackgear/platform/core/util/config/ConfigBuilder$ConfigValue;get()Ljava/lang/Object;"
        ),
        remap = false
    )
    private Object buildingBridges$gateSulfur(ConfigBuilder.ConfigValue<?> value, Operation<Object> original) {
        return DunesVbGate.filter(value, v -> original.call(v));
    }
}
