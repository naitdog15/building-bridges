package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.remnantstars.core.block.entity.StarwellBlockEntity;
import com.temog.notminelegacy.remnantstars.core.ritual.RitualReward;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Handles the "Override Grizzly Bears with Brown Bears" feature.
 *
 * <p><b>Drops:</b> when {@link BearConfig#ENABLE_OVERRIDDEN_DROPS} is active,
 * Naturalist {@code naturalist:bear} deaths additionally drop Alex's Mobs
 * {@code alexsmobs:bear_dust} (mirroring AM's own loot table). {@code naturalist:fur} is
 * decommissioned: every {@code naturalist:fur} drop, from Bear or Lion alike, is swapped
 * in place for {@code alexsmobs:bear_fur} ("Beast Fur") — the same item shearing a live
 * bear yields (see {@code NaturalistBearTamingMixin#buildingbridges$handleInteract}).
 *
 * <p><b>Bear Dust ritual shortcut:</b> when {@link BearConfig#ENABLE_BEAR_DUST_RITUAL} is
 * active, Q-dropping {@code alexsmobs:bear_dust} within {@value #RITUAL_SEARCH_RADIUS} blocks
 * of an active Remnant Stars Starwell consumes the item and immediately ejects a falling-star
 * reward that spawns a Brown Bear Cub, skipping all normal ritual logistics.
 */
public final class NaturalistBearGrizzlyOverrideHandler {

    private NaturalistBearGrizzlyOverrideHandler() {}

    @SuppressWarnings("removal")
    private static final ResourceLocation NATURALIST_BEAR_RL = new ResourceLocation("naturalist", "bear");
    @SuppressWarnings("removal")
    private static final ResourceLocation BEAR_DUST_RL       = new ResourceLocation("alexsmobs", "bear_dust");
    @SuppressWarnings("removal")
    private static final ResourceLocation NATURALIST_FUR_RL  = new ResourceLocation("naturalist", "fur");
    @SuppressWarnings("removal")
    private static final ResourceLocation BEAR_FUR_RL        = new ResourceLocation("alexsmobs", "bear_fur");

    /** Blocks within which a Q-dropped bear_dust will find and activate an active Starwell. */
    private static final int RITUAL_SEARCH_RADIUS = 20;

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearGrizzlyOverrideHandler.class);
    }

    // ── AM-parity drops ──────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onBearDeath(LivingDropsEvent event) {
        if (event.getEntity() instanceof com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion pb
                && !pb.buildingbridges$participating()) return; // bridge was off when this bear was created
        if (!BearConfig.OVERRIDE_GRIZZLY_WITH_BROWN.get()) return;
        if (!BearConfig.ENABLE_OVERRIDDEN_DROPS.get()) return;
        if (!ModList.get().isLoaded("alexsmobs")) return;
        if (!NATURALIST_BEAR_RL.equals(ForgeRegistries.ENTITY_TYPES.getKey(event.getEntity().getType()))) return;
        if (event.getEntity().level().isClientSide()) return;

        Entity bear = event.getEntity();
        int looting = event.getLootingLevel();
        var rng = bear.level().random;

        // bear_dust — configurable base chance; looting multiplier == base chance (matches AM)
        // AM formula: random_chance_with_looting { chance: X, looting_multiplier: X }
        double dustBase = BearConfig.BEAR_DUST_DROP_CHANCE.get();
        if (dustBase > 0) {
            Item bearDust = ForgeRegistries.ITEMS.getValue(BEAR_DUST_RL);
            if (bearDust != null && bearDust != Items.AIR) {
                double effectiveChance = dustBase + looting * dustBase;
                if (rng.nextDouble() < effectiveChance) {
                    ItemEntity ie = new ItemEntity(bear.level(),
                            bear.getX(), bear.getY(), bear.getZ(),
                            new ItemStack(bearDust, 1));
                    ie.setDefaultPickUpDelay();
                    event.getDrops().add(ie);
                }
            }
        }
    }

    // ── naturalist:fur → alexsmobs:bear_fur replacement ─────────────────────

    /**
     * Replaces {@code naturalist:fur} drops from any Naturalist mob (Bear, Lion, ...) with
     * {@code alexsmobs:bear_fur} ("Beast Fur"), in place, keeping the rolled count. Falls back
     * to leaving native fur untouched if Alex's Mobs isn't loaded — Beast Fur doesn't exist to
     * replace it with in that case.
     */
    @SubscribeEvent
    public static void onFurDrop(LivingDropsEvent event) {
        if (!BearConfig.bridgeEnabled()) return;
        if (!BearConfig.OVERRIDE_GRIZZLY_WITH_BROWN.get()) return;
        if (!BearConfig.ENABLE_OVERRIDDEN_DROPS.get()) return;
        if (!ModList.get().isLoaded("alexsmobs")) return;
        if (event.getEntity().level().isClientSide()) return;

        Item beastFur = ForgeRegistries.ITEMS.getValue(BEAR_FUR_RL);
        if (beastFur == null || beastFur == Items.AIR) return;

        for (ItemEntity ie : event.getDrops()) {
            ItemStack stack = ie.getItem();
            if (NATURALIST_FUR_RL.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                ie.setItem(new ItemStack(beastFur, stack.getCount()));
            }
        }
    }

    // ── Bear Dust → ritual shortcut ──────────────────────────────────────────

    @SubscribeEvent
    public static void onBearDustToss(ItemTossEvent event) {
        if (!BearConfig.bridgeEnabled()) return;
        if (!BearConfig.OVERRIDE_GRIZZLY_WITH_BROWN.get()) return;
        if (!BearConfig.ENABLE_BEAR_DUST_RITUAL.get()) return;
        if (!ModList.get().isLoaded("alexsmobs")) return;

        ItemEntity tossed = event.getEntity();
        if (!BEAR_DUST_RL.equals(ForgeRegistries.ITEMS.getKey(tossed.getItem().getItem()))) return;

        Level level = event.getPlayer().level();
        if (level.isClientSide()) return;
        ServerLevel sLevel = (ServerLevel) level;

        BlockPos playerPos = event.getPlayer().blockPosition();
        StarwellBlockEntity starwell = findActiveStarwell(sLevel, playerPos);
        if (starwell == null) return;

        // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
        // not null, so a null check alone is dead; containsKey gates ids from absent mods.
        EntityType<?> bearType = ForgeRegistries.ENTITY_TYPES.containsKey(NATURALIST_BEAR_RL)
                ? ForgeRegistries.ENTITY_TYPES.getValue(NATURALIST_BEAR_RL) : null;
        if (bearType == null) return;

        // Eject a Brown Bear Cub reward through the stable cross-module API (WP-A2). BuildingBridges
        // never touches the ritual state machine — it only asks whether the well can accept a reward
        // and hands it one. Launch FIRST: if the star could not be created, consume nothing and let
        // the tossed dust fall normally.
        CompoundTag babyTag = new CompoundTag();
        babyTag.putInt("Age", -24000); // vanilla baby = -24000 ticks (20 min growth)
        boolean launched = starwell.launchExternalReward(RitualReward.ofEntity(bearType, babyTag), event.getPlayer().getUUID());
        if (!launched) return;

        // Consume exactly ONE bear dust. When the whole tossed stack is a single dust, cancel the
        // toss (the item is spent); otherwise shrink by one and let the remainder keep flying.
        ItemStack tossedStack = tossed.getItem();
        if (tossedStack.getCount() <= 1) {
            event.setCanceled(true);
        } else {
            tossedStack.shrink(1);
            tossed.setItem(tossedStack);
        }

        // Consumption particle burst at hand height
        Vec3 pp = event.getPlayer().position().add(0, 1, 0);
        sLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pp.x, pp.y, pp.z, 16, 0.3, 0.4, 0.3, 0.05);
        sLevel.sendParticles(ParticleTypes.CRIT, pp.x, pp.y, pp.z, 8, 0.2, 0.3, 0.2, 0.1);
        sLevel.playSound(null, playerPos, SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 1.2F, 0.75F);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static StarwellBlockEntity findActiveStarwell(ServerLevel level, BlockPos origin) {
        int chunkRadius = (RITUAL_SEARCH_RADIUS >> 4) + 1;
        int originCX = origin.getX() >> 4;
        int originCZ = origin.getZ() >> 4;
        double searchSq = (double) RITUAL_SEARCH_RADIUS * RITUAL_SEARCH_RADIUS;

        for (int cx = originCX - chunkRadius; cx <= originCX + chunkRadius; cx++) {
            for (int cz = originCZ - chunkRadius; cz <= originCZ + chunkRadius; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof StarwellBlockEntity sw)) continue;
                    if (origin.distSqr(be.getBlockPos()) > searchSq) continue;
                    if (sw.canAcceptExternalReward()) return sw;
                }
            }
        }
        return null;
    }
}
