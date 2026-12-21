package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.block.entity.QuarkHollowLogStorageBlockEntity;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkHollowLogStorage;
import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkHollowLogStorageToggle;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraftforge.common.extensions.IForgeBlockGetter;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.violetmoon.quark.content.building.block.HollowPillarBlock;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Layers Nekoma's Fixed's storage/display design onto Quark's own hollow logs. Targets {@link
 * HollowPillarBlock}, not {@code HollowLogBlock} -- {@code HollowPillarBlock} is where Quark
 * declares {@code getShape}, and {@code HollowLogBlock} is its only subclass in the jar, so the two
 * targets cover the exact same block set. Quark and Zeta are {@code compileOnly fg.deobf}
 * dependencies of this module, so unlike every Nekoma's Fixed mixin this one keeps the default
 * {@code remap = true} -- vanilla-inherited selectors (this mixin's {@code use}, {@code getShape}
 * inject) get full refmap support and survive {@code reobfJar} unchanged.
 *
 * <p>{@code newBlockEntity}, {@code use} and {@code getLightEmission} are MERGED, not injected --
 * verified with {@code javap} that neither {@code HollowPillarBlock} nor anything it extends
 * ({@code ZetaPillarBlock}, {@code ZetaBlock}, {@code RotatedPillarBlock}) declares any of the
 * three, and {@code EntityBlock} is implemented nowhere in that chain -- so there is no existing
 * right-click behaviour or block-entity factory to compose with or clobber. {@code getShape} is the
 * one exception: {@code HollowPillarBlock} already declares it, so the sealed-bore change has to be
 * an {@code @Inject} instead, or a merged declaration would collide with the existing one after
 * {@code reobfJar}.
 *
 * <p><b>Correction (refmap/SRG fix):</b> the paragraph above about {@code getShape} keeping the
 * default {@code remap = true} was WRONG in practice — {@code remap = true} does not give this
 * inject working refmap coverage for a third-party class (confirmed by this exact inject
 * crashing at runtime even with remap left at its default; see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc for why). {@code HollowPillarBlock}'s
 * compiled {@code getShape} override ships under its real SRG name, {@code m_5940_}, even in the
 * "deobfuscated" dev jar (confirmed via javap against run/mods_raw/Quark-*.jar) — the fix below
 * targets that literal name with {@code remap = false} instead.
 *
 * <p>The private constructor below is never actually applied -- Mixin only weaves annotated members
 * into the target, and a class that {@code extends Block} needs some constructor to compile at all.
 */
@Mixin(HollowPillarBlock.class)
public abstract class QuarkHollowLogStorageMixin extends Block implements EntityBlock {

    /**
     * One-entry memo for the sealed shape, keyed on the identity of the shape Quark returned.
     * Both fields are {@code volatile} and the VALUE is published before the KEY, so a reader that
     * sees a matching key is guaranteed to see the sealed shape that goes with it. Written the
     * other way round -- or without {@code volatile} -- a second thread could observe the key
     * between the two stores, read a still-null value and hand {@code null} back as a
     * {@code VoxelShape}; {@code getShape} runs on the server thread, the chunk-mesh workers and
     * the light workers at once, so that window is genuinely reachable.
     */
    @Unique
    private static volatile VoxelShape buildingbridges$filledShapeCacheKey;
    @Unique
    private static volatile VoxelShape buildingbridges$filledShapeCacheValue;

    private QuarkHollowLogStorageMixin() {
        super(BlockBehaviour.Properties.of());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        if (!QuarkHollowLogStorage.isUpgradeTarget(state.getBlock())) {
            return null;
        }
        return new QuarkHollowLogStorageBlockEntity(pos, state);
    }

    /**
     * Replicates {@code HollowLogBlock.use}'s three branches -- potted-flower conversion, storing a
     * block, shears retrieval -- in that order, reading and writing through {@link
     * QuarkHollowLogStorageBlockEntity} instead of an NF block entity. Unlike NF's version this does
     * NOT return a blanket {@code SUCCESS} on the client for anything that isn't a bucket: the same
     * predicate is evaluated on both sides (the block entity's fields are synced, so the client's
     * copy already reflects what's stored), and only the server side actually writes anything. That
     * keeps a right-click on an already-full log, or a bare-handed click that matches nothing, a
     * genuine {@code PASS} instead of eating the interaction.
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                  InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof QuarkHollowLogStorageBlockEntity storage)) {
            return InteractionResult.PASS;
        }

        ItemStack stack = player.getItemInHand(hand);
        boolean vertical = state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y;
        BlockState storedBefore = storage.getStoredState();

        // Master switch off: nothing can be placed into the log (stock Quark behaviour). Retrieval with
        // shears below is never gated, so already-stored items can never be trapped.
        if (stack.getItem() instanceof BlockItem blockItem && QuarkHollowLogStorageToggle.onShared()) {
            Block plant = blockItem.getBlock();
            BlockState plantState = plant.defaultBlockState();

            // Flower planted into an already-potted stored state.
            if (plantState.is(BlockTags.FLOWERS) && storedBefore.is(BlockTags.FLOWER_POTS)) {
                Supplier<? extends Block> pottedSupplier = QuarkHollowLogStorage.pottedFor(plant);
                if (pottedSupplier != null) {
                    if (!level.isClientSide) {
                        storage.setStored(stack.copyWithCount(1), pottedSupplier.get().defaultBlockState());
                        if (!player.getAbilities().instabuild) {
                            stack.shrink(1);
                        }
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
            }

            // Storing a block -- the only branch the NF-design toggle gates. Retrieval below never
            // checks it, so turning the key off can never trap something already stored.
            if (NekomasQuarkConfig.nfDesignForQuarkHollowLogs()
                    && QuarkHollowLogStorage.canStore(storedBefore, blockItem, vertical)) {
                if (!level.isClientSide) {
                    storage.setStored(stack.copyWithCount(1), plantState);
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    if (!QuarkHollowLogStorage.isGlassLike(stack)) {
                        level.setBlockAndUpdate(pos, state.setValue(HollowPillarBlock.WATERLOGGED, false));
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        } else if (stack.is(Items.SHEARS)) {
            if (!level.isClientSide) {
                if (!storedBefore.isAir()) {
                    stack.hurtAndBreak(1, player, holder -> holder.broadcastBreakEvent(hand));
                }
                if (storedBefore.is(BlockTags.FLOWER_POTS) && storedBefore.getBlock() != Blocks.FLOWER_POT) {
                    Block.popResource(level, pos, new ItemStack(Items.FLOWER_POT));
                }
                Block.popResource(level, pos, storage.getStoredStack());
                storage.setStored(ItemStack.EMPTY, Blocks.AIR.defaultBlockState());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        return InteractionResult.PASS;
    }

    /**
     * Forge's own hook, not a vanilla-obfuscated name -- {@code IForgeBlock} is Forge's addition, so
     * {@code reobfJar} leaves this name alone regardless of {@code remap}. Reads the block entity
     * through {@link IForgeBlockGetter#getExistingBlockEntity(BlockPos)} rather than {@code
     * level.getBlockEntity(pos)} because Forge's own javadoc on this hook requires it -- {@code
     * BlockLightEngine} calls it from worker threads, and {@code getBlockEntity} is not safe there.
     * {@link BlockGetter} itself extends {@code IForgeBlockGetter}, so no cast is needed to reach it.
     * Null-tolerant on every step; falls back to {@code state.getLightEmission()}, the same value
     * the interface's own default would have returned.
     */
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        BlockEntity be = level.getExistingBlockEntity(pos);
        if (be instanceof QuarkHollowLogStorageBlockEntity storage) {
            BlockState stored = storage.getStoredState();
            if (!stored.isAir()) {
                return stored.getLightEmission();
            }
        }
        return state.getLightEmission();
    }

    /**
     * Seals a vertical log's bore exactly the way Nekoma's Fixed's own {@code filled} property does
     * -- only on the {@code Y} axis, only when something is actually stored. The axis check runs
     * before any block-entity lookup, so the common horizontal case (and every call before a block
     * entity even exists) costs one property read and nothing else. The result is memoised on the
     * identity of the {@code VoxelShape} Quark itself returned -- a vanilla object built from static
     * constants, not a cross-mod lookup, so caching it doesn't run against the no-caching rule, and
     * it matters here because {@code getShape} is one of the hottest paths in the game.
     */
    @Inject(method = {"getShape", "m_5940_"}, remap = false, at = @At("RETURN"), cancellable = true)
    private void buildingbridges$sealFilledVerticalBore(BlockState state, BlockGetter level, BlockPos pos,
                                                          CollisionContext context,
                                                          CallbackInfoReturnable<VoxelShape> cir) {
        if (state.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) {
            return;
        }

        BlockEntity be = level.getExistingBlockEntity(pos);
        if (!(be instanceof QuarkHollowLogStorageBlockEntity storage)) {
            return;
        }

        BlockState stored = storage.getStoredState();
        if (stored.isAir()) {
            return;
        }

        VoxelShape original = cir.getReturnValue();
        if (original == buildingbridges$filledShapeCacheKey) {
            VoxelShape memoised = buildingbridges$filledShapeCacheValue;
            if (memoised != null) {
                cir.setReturnValue(memoised);
                return;
            }
        }

        VoxelShape sealed = Shapes.or(original, QuarkHollowLogStorage.CORE);
        buildingbridges$filledShapeCacheValue = sealed;
        buildingbridges$filledShapeCacheKey = original;
        cir.setReturnValue(sealed);
    }
}
