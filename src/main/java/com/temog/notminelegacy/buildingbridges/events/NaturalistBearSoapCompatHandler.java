package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * Lets players clean honey/berry residue off Naturalist Bears with a Supplementaries soap.
 *
 * Wild bears: plain right-click with soap washes them.
 * Tamed bears: shift + right-click required (plain RMC = mount — shift disambiguates).
 *
 * One soap consumed per wash. Plays supplementaries:item.soap.wash and spawns suds particles.
 * Both adult snout layers (IS_HONEYED / IS_BERRIED) and the cub honey overlay clear immediately
 * via the synced entity data flags; the cub overlay also has a client-side early-exit guard.
 *
 * <p>Supplementaries' soap item/sound/particle are resolved by registry id only, purely within
 * this class — never by importing OverdueOverhauls' own {@code overdueoverhauls.compat.
 * SupplementariesCompat}. BuildingBridges and OverdueOverhauls must never depend on each other
 * (see {@code CLAUDE.md}'s module ownership rules), so each module mirrors this tiny lookup
 * independently rather than one importing the other's copy — same precedent as
 * {@link com.temog.notminelegacy.buildingbridges.compat.AlexsMobsSupplementariesCompat}, which
 * does the identical soap detection for the Alex's Mobs soap-wash features.
 */
public final class NaturalistBearSoapCompatHandler {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NATURALIST_MODID = "naturalist";
    private static final String SUPPLEMENTARIES_MODID = "supplementaries";

    private static volatile boolean resolved = false;
    private static volatile boolean active   = false;
    private static Class<?> bearClass;

    private static boolean registryResolved;
    private static Item soapItem;
    private static SoundEvent soapWashSound;
    private static ParticleType<?> sudsParticle;

    private NaturalistBearSoapCompatHandler() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearSoapCompatHandler.class);
    }

    private static boolean isActive() {
        if (!resolved) {
            resolved = true;
            boolean natLoaded  = ModList.get().isLoaded(NATURALIST_MODID);
            boolean suppLoaded = ModList.get().isLoaded(SUPPLEMENTARIES_MODID);
            active = natLoaded && suppLoaded;
            if (active) {
                try {
                    bearClass = Class.forName("com.starfish_studios.naturalist.common.entity.Bear");
                    LOGGER.info("[BuildingBridges] Naturalist + Supplementaries detected — bear soap wash enabled");
                } catch (ClassNotFoundException e) {
                    active = false;
                    LOGGER.warn("[BuildingBridges] Naturalist Bear class not found despite mod being loaded", e);
                }
            }
        }
        return active;
    }

    /** Lazily resolves Supplementaries' soap item/sound/particle by registry id (no class import). */
    private static void resolveSupplementariesRegistry() {
        if (registryResolved) return;
        registryResolved = true;

        soapItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(SUPPLEMENTARIES_MODID, "soap"));
        if (soapItem == Items.AIR) soapItem = null;
        if (soapItem == null) {
            LOGGER.warn("[BuildingBridges] Could not find supplementaries:soap item in registry");
        }

        soapWashSound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(SUPPLEMENTARIES_MODID, "item.soap.wash"));
        if (soapWashSound == null) {
            LOGGER.warn("[BuildingBridges] Could not find supplementaries:item.soap.wash sound event");
        }

        sudsParticle = ForgeRegistries.PARTICLE_TYPES.getValue(new ResourceLocation(SUPPLEMENTARIES_MODID, "suds"));
        if (sudsParticle == null) {
            LOGGER.warn("[BuildingBridges] Could not find supplementaries:suds particle type");
        }
    }

    private static boolean isSoap(ItemStack stack) {
        resolveSupplementariesRegistry();
        return soapItem != null && stack.is(soapItem);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.SoapCompatToggle.onShared()) return;
        if (!isActive()) return;
        if (!(event.getTarget() instanceof LivingEntity target) || !bearClass.isInstance(target)) return;
        if (!(target instanceof IBearTameCompanion tame)) return;
        if (!tame.buildingbridges$participating()) return;

        // Only act if the bear actually has something to clean.
        boolean hasHoney   = tame.buildingbridges$isHoneyed();
        boolean hasBerries = tame.buildingbridges$isBerried();
        if (!hasHoney && !hasBerries) return;

        Player    player = event.getEntity();
        ItemStack held   = player.getItemInHand(event.getHand());
        if (!isSoap(held)) return;

        // Tamed bears: shift+RMC required to avoid clashing with the mount interaction.
        if (tame.buildingbridges$isTame() && !player.isSecondaryUseActive()) return;

        Level level = event.getLevel();

        if (!level.isClientSide) {
            tame.buildingbridges$washClean();

            if (!player.getAbilities().instabuild) held.shrink(1);

            SoundEvent washSound = soapWashSound != null ? soapWashSound : SoundEvents.GENERIC_SPLASH;
            level.playSound(null, target.blockPosition(), washSound, SoundSource.PLAYERS, 1.0F, 1.0F);

            if (sudsParticle != null) {
                double w = Math.max(0.35D, target.getBbWidth());
                double h = Math.max(0.35D, target.getBbHeight());
                @SuppressWarnings("unchecked")
                ParticleOptions particle = (ParticleOptions) sudsParticle;
                ((ServerLevel) level).sendParticles(particle,
                        target.getX(), target.getY() + h * 0.55D, target.getZ(),
                        12, w * 0.45D, h * 0.35D, w * 0.45D, 0.02D);
            }
        }

        player.swing(event.getHand());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
