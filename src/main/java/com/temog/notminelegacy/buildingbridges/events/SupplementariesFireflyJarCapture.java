package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.Optional;

@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SupplementariesFireflyJarCapture {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation NATURALIST_FIREFLY_ID =
            new ResourceLocation("naturalist", "firefly");
    private static final ResourceLocation SUPPLEMENTARIES_JAR_ID =
            new ResourceLocation("supplementaries", "jar");
    private static final ResourceLocation TWILIGHT_FIREFLY_JAR_ID =
            new ResourceLocation("twilightforest", "firefly_jar");
    private static final String JARRING_TAG = BuildingBridges.MODID + ".jarring_firefly";
    private static final String CAPTURED_FIREFLY_TAG = "BuildingBridgesCapturedFirefly";
    private static final String CAPTURED_FIREFLY_UUID_TAG = "BuildingBridgesCapturedFireflyUuid";

    private static EntityType<?> fireflyType;
    private static Item supplementariesJar;
    private static Item twilightFireflyJar;
    private static Block twilightFireflyJarBlock;

    private SupplementariesFireflyJarCapture() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!FireflyBridgeCompat.canUseSupplementariesFireflyJarCapture() || !com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) {
            return;
        }

        Player player = event.getEntity();
        ItemStack held = player.getItemInHand(event.getHand());
        Item emptyJar = resolveSupplementariesJar();
        if (emptyJar == null || !held.is(emptyJar)) {
            return;
        }

        Entity target = event.getTarget();
        if (!isNaturalistFirefly(target)) {
            return;
        }
        if (target.getPersistentData().getBoolean(JARRING_TAG)) {
            event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
            event.setCanceled(true);
            return;
        }

        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);

        Level level = player.level();
        if (level.isClientSide) {
            return;
        }

        Item fireflyJar = resolveTwilightFireflyJar();
        if (fireflyJar == null) {
            return;
        }

        target.getPersistentData().putBoolean(JARRING_TAG, true);
        ItemStack result = new ItemStack(fireflyJar);
        storeCapturedFirefly(result, target);
        if (player.getAbilities().instabuild) {
            if (!player.getInventory().add(result)) {
                player.drop(result, false);
            }
        } else if (held.getCount() == 1) {
            player.setItemInHand(event.getHand(), result);
        } else {
            held.shrink(1);
            if (!player.getInventory().add(result)) {
                player.drop(result, false);
            }
        }

        if (level instanceof ServerLevel serverLevel) {
            sendFireflyJarParticles(serverLevel, target);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.BOTTLE_FILL,
                SoundSource.PLAYERS, 0.8F, 1.2F);
        level.playSound(null, target.blockPosition(), SoundEvents.CHICKEN_EGG,
                SoundSource.PLAYERS, 0.65F, 1.55F);
        target.discard();

        LOGGER.debug("[BuildingBridges] Captured Naturalist firefly into Twilight Forest firefly jar via Supplementaries jar");
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        tryReleaseFireflyJar(event, event.getHitVec());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        HitResult hit = player.pick(5.0D, 0.0F, false);
        if (hit instanceof BlockHitResult blockHit) {
            tryReleaseFireflyJar(event, blockHit);
            return;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        BlockHitResult fallback = BlockHitResult.miss(
                eye.add(look.scale(2.0D)),
                player.getDirection(),
                BlockPos.containing(eye.add(look.scale(2.0D))));
        tryReleaseFireflyJar(event, fallback);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!FireflyBridgeCompat.canUseSupplementariesFireflyJarCapture() || !com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Block jarBlock = resolveTwilightFireflyJarBlock();
        BlockState state = event.getState();
        if (jarBlock == null || !state.is(jarBlock)) {
            return;
        }

        Player player = event.getPlayer();
        BlockPos pos = event.getPos();

        // The Twilight Forest firefly jar is a foreign block, so take over the break to mirror the
        // other jars: Silk Touch keeps the jar item, otherwise the firefly is released.
        event.setCanceled(true);
        level.destroyBlock(pos, false);

        if (player.getAbilities().instabuild) {
            return;
        }

        if (JarSupport.hasSilkTouch(player)) {
            Item jarItem = resolveTwilightFireflyJar();
            EntityType<?> type = resolveFireflyType();
            if (jarItem != null && type != null) {
                Entity firefly = type.create(level);
                ItemStack stack = new ItemStack(jarItem);
                if (firefly != null) {
                    storeCapturedFirefly(stack, firefly);
                }
                Block.popResource(level, pos, stack);
            }
            return;
        }

        EntityType<?> type = resolveFireflyType();
        if (type != null) {
            Entity firefly = type.create(level);
            if (firefly != null) {
                firefly.moveTo(pos.getX() + 0.5D, pos.getY() + 0.15D, pos.getZ() + 0.5D, player.getYRot(), 0.0F);
                firefly.getPersistentData().remove(JARRING_TAG);
                if (level.addFreshEntity(firefly)) {
                    sendFireflyJarParticles(level, firefly);
                    level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 0.75F, 1.3F);
                }
            }
        }
        JarSupport.dropGlassShards(level, pos);
    }

    private static void tryReleaseFireflyJar(PlayerInteractEvent event, BlockHitResult hitResult) {
        if (!FireflyBridgeCompat.canUseSupplementariesFireflyJarCapture() || !com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) {
            return;
        }

        Player player = event.getEntity();
        if (player.isSecondaryUseActive()) {
            // Crouch + interact is reserved for placing the jar block (vanilla BlockItem handles it).
            return;
        }
        ItemStack held = player.getItemInHand(event.getHand());
        Item fireflyJar = resolveTwilightFireflyJar();
        if (fireflyJar == null || !held.is(fireflyJar) || !hasCapturedFirefly(held)) {
            return;
        }

        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);

        Level level = player.level();
        if (level.isClientSide) {
            return;
        }

        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        Optional<Entity> released = releaseCapturedFirefly(serverLevel, held, hitResult, player);
        if (released.isEmpty()) {
            return;
        }

        Item emptyJar = resolveSupplementariesJar();
        if (emptyJar != null && !player.getAbilities().instabuild) {
            ItemStack returnedJar = new ItemStack(emptyJar);
            if (held.getCount() == 1) {
                player.setItemInHand(event.getHand(), returnedJar);
            } else {
                held.shrink(1);
                if (!player.getInventory().add(returnedJar)) {
                    player.drop(returnedJar, false);
                }
            }
        }

        Entity firefly = released.get();
        sendFireflyJarParticles(serverLevel, firefly);
        level.playSound(null, firefly.blockPosition(), SoundEvents.BOTTLE_EMPTY,
                SoundSource.PLAYERS, 0.75F, 1.3F);
        level.playSound(null, firefly.blockPosition(), SoundEvents.CHICKEN_EGG,
                SoundSource.PLAYERS, 0.55F, 1.75F);

        LOGGER.debug("[BuildingBridges] Released Naturalist firefly from Twilight Forest firefly jar");
    }

    private static void storeCapturedFirefly(ItemStack jar, Entity firefly) {
        CompoundTag entityTag = new CompoundTag();
        firefly.saveWithoutId(entityTag);
        entityTag.putString("id", NATURALIST_FIREFLY_ID.toString());
        entityTag.putUUID("UUID", firefly.getUUID());

        CompoundTag jarTag = jar.getOrCreateTag();
        jarTag.put(CAPTURED_FIREFLY_TAG, entityTag);
        jarTag.putUUID(CAPTURED_FIREFLY_UUID_TAG, firefly.getUUID());
    }

    private static boolean hasCapturedFirefly(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(CAPTURED_FIREFLY_TAG, CompoundTag.TAG_COMPOUND);
    }

    private static Optional<Entity> releaseCapturedFirefly(
            ServerLevel level,
            ItemStack jar,
            BlockHitResult hitResult,
            Player player) {
        CompoundTag jarTag = jar.getTag();
        if (jarTag == null || !jarTag.contains(CAPTURED_FIREFLY_TAG, CompoundTag.TAG_COMPOUND)) {
            return Optional.empty();
        }

        EntityType<?> type = resolveFireflyType();
        if (type == null) {
            return Optional.empty();
        }

        Entity firefly = type.create(level);
        if (firefly == null) {
            return Optional.empty();
        }

        CompoundTag entityTag = jarTag.getCompound(CAPTURED_FIREFLY_TAG).copy();
        entityTag.putString("id", NATURALIST_FIREFLY_ID.toString());
        firefly.load(entityTag);

        Vec3 spawnPos = resolveReleasePosition(hitResult, player);
        firefly.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0F);
        firefly.getPersistentData().remove(JARRING_TAG);

        if (!level.addFreshEntity(firefly)) {
            return Optional.empty();
        }

        return Optional.of(firefly);
    }

    private static Vec3 resolveReleasePosition(BlockHitResult hitResult, Player player) {
        if (hitResult.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = hitResult.getBlockPos().relative(hitResult.getDirection());
            return Vec3.atBottomCenterOf(pos).add(0.0D, 0.15D, 0.0D);
        }
        return player.getEyePosition().add(player.getLookAngle().scale(1.5D));
    }

    private static void sendFireflyJarParticles(ServerLevel level, Entity entity) {
        double baseX = entity.getX();
        double baseY = entity.getY() + 0.35D;
        double baseZ = entity.getZ();

        for (int i = 0; i < 12; i++) {
            double angle = (Math.PI * 2.0D * i) / 12.0D;
            double xMotion = Math.cos(angle) * 0.03D;
            double zMotion = Math.sin(angle) * 0.03D;
            level.sendParticles(ParticleTypes.END_ROD,
                    baseX + Math.cos(angle) * 0.22D,
                    baseY + (i % 3) * 0.08D,
                    baseZ + Math.sin(angle) * 0.22D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    baseX, baseY, baseZ,
                    1, xMotion, 0.035D, zMotion, 0.02D);
        }
        level.sendParticles(ParticleTypes.POOF,
                baseX, baseY, baseZ,
                4, 0.08D, 0.08D, 0.08D, 0.01D);
    }

    private static boolean isNaturalistFirefly(Entity entity) {
        EntityType<?> type = resolveFireflyType();
        return type != null && entity.getType() == type;
    }

    private static EntityType<?> resolveFireflyType() {
        if (fireflyType == null) {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            fireflyType = ForgeRegistries.ENTITY_TYPES.containsKey(NATURALIST_FIREFLY_ID)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(NATURALIST_FIREFLY_ID) : null;
        }
        return fireflyType;
    }

    private static Item resolveSupplementariesJar() {
        if (supplementariesJar == null) {
            supplementariesJar = ForgeRegistries.ITEMS.getValue(SUPPLEMENTARIES_JAR_ID);
        }
        return supplementariesJar;
    }

    private static Item resolveTwilightFireflyJar() {
        if (twilightFireflyJar == null) {
            twilightFireflyJar = ForgeRegistries.ITEMS.getValue(TWILIGHT_FIREFLY_JAR_ID);
        }
        return twilightFireflyJar;
    }

    private static Block resolveTwilightFireflyJarBlock() {
        if (twilightFireflyJarBlock == null) {
            twilightFireflyJarBlock = ForgeRegistries.BLOCKS.getValue(TWILIGHT_FIREFLY_JAR_ID);
        }
        return twilightFireflyJarBlock;
    }
}
