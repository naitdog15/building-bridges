package com.temog.notminelegacy.buildingbridges.client.sound;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig.DragonflyHumMode;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.UUID;

/**
 * CLIENT-ONLY driver of the Naturalist-sound bridge for Critters and Companions (CAC) snails and
 * dragonflies. Auto-registered on the Forge bus ({@code Dist.CLIENT}), so a dedicated server never
 * loads this class, and it does nothing unless BOTH {@code crittersandcompanions} and
 * {@code naturalist} are loaded. No compile dependency on either mod: every id is resolved through
 * {@link ForgeRegistries} lazily, on first use after registries are frozen; a missing id means that
 * part stays silent.
 *
 * <p>Pieces (verified against naturalist 5.0pre4 and crittersandcompanions 2.7.1 jars):
 * <ul>
 *   <li>{@link SnailCrawlSounds}: {@code naturalist:entity.snail.back}/{@code .forward} one-shots while a CAC snail crawls.</li>
 *   <li>{@link DragonflyLoopManager} + {@link DragonflyLoopSoundInstance}: {@code naturalist:entity.dragonfly.loop}
 *       per {@code dragonflyHumMode}: REPLACE (default; CAC's hum is suppressed by CritterDragonflyHumMixin and this
 *       loop plays at CAC's volume 0.8, pitch 1.0), LAYER (very soft, pitch-matched, under CAC's hum) or OFF.</li>
 * </ul>
 *
 * <p>Findings that shaped the design (the original proposal could not inspect the jars):
 * CAC ALREADY starts a looping {@code SnailWalkSoundInstance} (its own {@code entity.snail.walk}) and a
 * {@code DragonflySoundInstance} (its own {@code entity.dragonfly.ambient}) for every snail/dragonfly via
 * {@code ClientPacketListenerMixin}. The crawl clicks are therefore additive (a different, rhythmic layer) but
 * the Naturalist dragonfly loop either replaces CAC's hum (REPLACE, the default) or is layered very softly
 * ({@code dragonflyLoopVolume}, default 0.15) and pitch-matched to CAC's 2.3322 s loop (LAYER, see
 * {@link DragonflyLoopSoundInstance}). {@code dragonflyHumMode} superseded the old boolean {@code dragonflyLoopLayer}.
 *
 * <p><b>REPLACE consistency:</b> CAC's instance is silenced by {@code CritterDragonflyHumMixin} (its
 * {@code canPlaySound}), which asks {@link #suppressCacDragonfly} / {@link #isCacDragonflySuppressed}. The decision is made
 * ONCE per CAC instance, when the engine first asks to start it, and only if {@link #isReplacementActive()} (mode REPLACE,
 * master on, both mods, Naturalist event and CAC entity type resolved, bridge not disabled after failures, cap > 0)
 * and the {@link DragonflyLoopManager} has room under {@code dragonflyReplaceMaxInstances}; the manager then owns exactly
 * those entities. If the replacement stops being active later (mode changed, bridge disabled) the manager re-queues CAC's own
 * suppressed instances ({@link DragonflyLoopManager#revive}), so dragonflies never stay silent.
 *
 * <p>Caps: snails {@code snailCrawlMaxTracked} (nearest, within 16 blocks, default 8); dragonfly loops
 * {@code dragonflyLoopMaxInstances} (LAYER: nearest, default 3; REPLACE: {@code dragonflyReplaceMaxInstances}, default 8). Config keys live in the {@code [audio]} section of
 * {@link CrittersBridgeConfig}; they are CLIENT preferences, read at runtime on the client only, not synced
 * (intentional: audio is client-local).
 *
 * <p>Failure handling: every callback is wrapped; after {@link #MAX_FAILURES} exceptions the whole bridge disables
 * itself for the rest of the session (re-armed on the next login) and never throws into the tick path.
 *
 * <p>Non-goals: no Gary ambient/hurt/purr changes (CritterSnailGaryMixin precedence is untouched), CAC's
 * bottle sound is not replaced, no bucket sounds here (the bucket bridge already plays
 * {@code naturalist:item.bucket.fill_snail}; Naturalist's own bucket item plays the empty sound), and no
 * collision sound overrides.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class CritterAudioBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    static final int MAX_FAILURES = 5;

    private static final ResourceLocation CAC_SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    private static final ResourceLocation CAC_DRAGONFLY = new ResourceLocation("crittersandcompanions", "dragonfly");
    private static final ResourceLocation SND_FORWARD = new ResourceLocation("naturalist", "entity.snail.forward");
    private static final ResourceLocation SND_BACK = new ResourceLocation("naturalist", "entity.snail.back");
    private static final ResourceLocation SND_DRAGONFLY_LOOP = new ResourceLocation("naturalist", "entity.dragonfly.loop");

    private static Boolean bothLoaded;
    private static boolean resolved;
    private static EntityType<?> snailType;
    private static EntityType<?> dragonflyType;
    private static SoundEvent forward;
    private static SoundEvent back;
    private static SoundEvent dragonflyLoop;
    private static int failures;

    private CritterAudioBridge() {}

    static EntityType<?> snailType() { resolve(); return snailType; }
    static EntityType<?> dragonflyType() { resolve(); return dragonflyType; }
    static SoundEvent forward() { resolve(); return forward; }
    static SoundEvent back() { resolve(); return back; }
    static SoundEvent dragonflyLoop() { resolve(); return dragonflyLoop; }

    /** Resolves every id once (registries are ready by the first client tick); absent ids stay null. */
    private static void resolve() {
        if (resolved) return;
        resolved = true;
        snailType = entityType(CAC_SNAIL);
        dragonflyType = entityType(CAC_DRAGONFLY);
        forward = sound(SND_FORWARD);
        back = sound(SND_BACK);
        dragonflyLoop = sound(SND_DRAGONFLY_LOOP);
    }

    private static EntityType<?> entityType(ResourceLocation id) {
        return ForgeRegistries.ENTITY_TYPES.containsKey(id) ? ForgeRegistries.ENTITY_TYPES.getValue(id) : null;
    }

    private static SoundEvent sound(ResourceLocation id) {
        return ForgeRegistries.SOUND_EVENTS.containsKey(id) ? ForgeRegistries.SOUND_EVENTS.getValue(id) : null;
    }

    private static boolean active() {
        if (bothLoaded == null) {
            bothLoaded = ModList.get().isLoaded("crittersandcompanions") && ModList.get().isLoaded("naturalist");
        }
        return bothLoaded && failures < MAX_FAILURES;
    }

    /** Runtime-safe CLIENT config read; false while the config is not loaded. Also false while the bridge master is off (mirrored from the server). */
    static boolean master() {
        try {
            return CrittersBridgeConfig.bridgeEnabledMirrored() && CrittersBridgeConfig.CRITTER_AUDIO_BRIDGE.get();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean snailEnabled() {
        try {
            return master() && CrittersBridgeConfig.SNAIL_CRAWL_SOUNDS.get();
        } catch (Throwable t) {
            return false;
        }
    }

    static int snailMax() {
        try {
            return CrittersBridgeConfig.SNAIL_CRAWL_MAX_TRACKED.get();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Runtime-safe CLIENT config read; OFF while the config is not loaded (so nothing is replaced). */
    static DragonflyHumMode dragonflyMode() {
        try {
            return CrittersBridgeConfig.DRAGONFLY_HUM_MODE.get();
        } catch (Throwable t) {
            return DragonflyHumMode.OFF;
        }
    }

    static int replaceMax() {
        try {
            return CrittersBridgeConfig.DRAGONFLY_REPLACE_MAX_INSTANCES.get();
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * True only while the Naturalist loop can really run in REPLACE mode. Used by the manager and by
     * {@code CritterDragonflyHumMixin}, so CAC's hum is only suppressed when ours will play. Never throws.
     */
    public static boolean isReplacementActive() {
        try {
            return active() && master() && dragonflyMode() == DragonflyHumMode.REPLACE && replaceMax() > 0
                    && dragonflyType() != null && dragonflyLoop() != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Called by the mixin the first time the engine asks CAC's dragonfly instance whether it can play: true = suppress it
     * (the manager has admitted this entity under the cap and will play the Naturalist loop for it). Never throws.
     */
    public static boolean suppressCacDragonfly(UUID entityId, Object cacInstance) {
        try {
            if (!isReplacementActive()) return false;
            return DragonflyLoopManager.admit(entityId, cacInstance);
        } catch (Throwable t) {
            return false;
        }
    }

    /** True while this entity's CAC hum is suppressed (manager owns it). Never throws. */
    public static boolean isCacDragonflySuppressed(UUID entityId) {
        try {
            return DragonflyLoopManager.isAdmitted(entityId);
        } catch (Throwable t) {
            return false;
        }
    }

    static float dragonflyVolume() {
        try {
            return CrittersBridgeConfig.DRAGONFLY_LOOP_VOLUME.get().floatValue();
        } catch (Throwable t) {
            return 0.15F;
        }
    }

    static int dragonflyMax() {
        try {
            return CrittersBridgeConfig.DRAGONFLY_LOOP_MAX_INSTANCES.get();
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void fail(Throwable t) {
        failures++;
        LOGGER.warn("[BB audio] critter audio bridge error {}/{}{}", failures, MAX_FAILURES,
                failures >= MAX_FAILURES ? " - feature disabled for this session" : "", t);
        if (failures >= MAX_FAILURES) {
            // Disabled for the session: give suppressed dragonflies their own CAC hum back.
            try { DragonflyLoopManager.revive(Minecraft.getInstance()); } catch (Throwable ignored) { }
            releaseAll();
        } else {
            try { SnailCrawlSounds.clear(); } catch (Throwable ignored) { }
            try { DragonflyLoopManager.releaseInstances(); } catch (Throwable ignored) { }
        }
    }

    private static void releaseAll() {
        try { SnailCrawlSounds.clear(); } catch (Throwable ignored) { }
        try { DragonflyLoopManager.releaseAll(); } catch (Throwable ignored) { }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active()) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                releaseAll();
                return;
            }
            if (mc.isPaused()) return;
            if (snailEnabled() && snailMax() > 0) SnailCrawlSounds.tick(mc);
            else SnailCrawlSounds.clear();
            DragonflyHumMode mode = dragonflyMode();
            // Replacement no longer possible/wanted (mode, master, cap): hand CAC's suppressed humming back.
            if (!isReplacementActive()) DragonflyLoopManager.revive(mc);
            boolean layer = master() && mode == DragonflyHumMode.LAYER && dragonflyMax() > 0;
            if (isReplacementActive() || layer) DragonflyLoopManager.tick(mc, mode == DragonflyHumMode.REPLACE);
            else DragonflyLoopManager.releaseInstances();
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** Logout / world change: drop all state and stop every loop; re-arm after a failure shutdown. */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        failures = 0;
        releaseAll();
    }
}
