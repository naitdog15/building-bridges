package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.starfish_studios.naturalist.core.registry.NaturalistRegistry;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Alligator's imprint-taming trigger — modeled directly on AM's own {@code
 * BlockReptileEgg.randomTick} mechanism (nearest player within 20 blocks at the moment an egg
 * finishes hatching is unconditionally tamed, no RNG roll) for behavioural parity, since
 * Alligator has zero native tame/owner infrastructure of its own (see
 * {@link INaturalistAlligatorBridge}).
 *
 * <p>Also drops {@code alexsmobs:crocodile_scute} (1 per hatched egg) here — the one species
 * that gets a new hatch-time scute source, since Alligator has no other scute source at all
 * (unlike Crocodile, which already has two native ones, and Caiman, deliberately left alone to
 * avoid touching AM's shared {@code BlockReptileEgg} class — see {@code caiman.json}'s doc).
 * Pure registry-lookup, silently skipped if {@code alexsmobs} is absent.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.block.AlligatorEggBlock")
public abstract class NaturalistAlligatorEggImprintMixin {

    private static final ResourceLocation CROCODILE_SCUTE_ID = new ResourceLocation("alexsmobs", "crocodile_scute");

    // method = "m_213898_" (randomTick's real SRG name) — AlligatorEggBlock's compiled
    // randomTick() override (inherited from vanilla TurtleEggBlock) ships under this SRG name
    // even in the "deobfuscated" dev jar (confirmed via javap against
    // run/mods_raw/naturalist-*.jar), so the literal readable name "randomTick" does not exist
    // in the compiled class and fails to bind at runtime with remap=false. See
    // NaturalistAlligatorNestTargetVetoMixin's javadoc for the general background on this bug
    // class — it is not Naturalist-entity-specific or Mob-specific, it applies equally here to
    // a Block subclass reached through a third-party mod's class.
    @Inject(method = {"randomTick", "m_213898_"}, remap = false, at = @At("TAIL"))
    private void bb$imprintOnHatch(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        // Only the final crack (HATCH==2) can have hatched this call — anything below never
        // reaches removeBlock() in the vanilla-inherited randomTick body.
        if (!NaturalistAlligatorToggle.on()) return;
        if (state.getValue(TurtleEggBlock.HATCH) != 2) return;
        // The 1-in-500 random gate can still fail even at HATCH==2 (a no-op crack-progression
        // call) — confirm the block is genuinely gone before treating this as a real hatch.
        if (level.getBlockState(pos).is(NaturalistRegistry.ALLIGATOR_EGG.get())) return;

        int eggCount = state.getValue(TurtleEggBlock.EGGS);

        List<Alligator> hatchlings = level.getEntitiesOfClass(Alligator.class, new AABB(pos).inflate(2.0),
                a -> a.isBaby() && a.tickCount <= 1);
        if (hatchlings.isEmpty()) return;

        Player imprinter = level.getNearestPlayer(
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                INaturalistAlligatorBridge.IMPRINT_SEARCH_RADIUS, EntitySelector.NO_SPECTATORS);
        if (imprinter != null) {
            for (Alligator hatchling : hatchlings) {
                ((INaturalistAlligatorBridge) hatchling).buildingbridges$imprintTame(imprinter);
            }
        }

        if (ForgeRegistries.ITEMS.containsKey(CROCODILE_SCUTE_ID)) {
            Item scute = ForgeRegistries.ITEMS.getValue(CROCODILE_SCUTE_ID);
            Block.popResource(level, pos, new ItemStack(scute, eggCount));
        }
    }
}
