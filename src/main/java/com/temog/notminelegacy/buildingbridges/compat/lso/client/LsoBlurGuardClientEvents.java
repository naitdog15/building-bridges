package com.temog.notminelegacy.buildingbridges.compat.lso.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.lso.LsoBridge;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;
import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Drives {@link LsoShaderPackDetector} once per client tick and bakes the resulting suppression
 * decision into a plain boolean, so {@code LsoRenderBlurOverlayMixin} — which runs inside a render
 * event, i.e. every frame — reads a static field and nothing else.
 *
 * <p>Double-sided init: nothing here does any work unless Legendary Survival Overhaul (the mod that
 * owns the blur) AND a shader mod (the thing it breaks under) are BOTH installed. Registered
 * unconditionally all the same, because it imports no LSO class — annotation-driven subscribers are
 * classloaded on presence of this module alone, so an LSO-typed reference here would be a hard
 * dependency in disguise.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
@OnlyIn(Dist.CLIENT)
public final class LsoBlurGuardClientEvents {

    private static boolean bridgeActive;
    private static boolean bridgeActiveResolved;
    private static boolean blurSuppressed;

    private LsoBlurGuardClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !isBridgeActive()) {
            return;
        }
        LsoShaderPackDetector.updateCache();
        blurSuppressed = LsoShaderPackDetector.isShaderPackActive() && !blurAllowedWithShaders();
    }

    /**
     * Whether LSO's low-hydration blur must not run right now. Read per frame from the render
     * mixin; false whenever the guard is inactive, so LSO's own behaviour is untouched.
     */
    public static boolean isBlurSuppressed() {
        return blurSuppressed;
    }

    private static boolean blurAllowedWithShaders() {
        // A config read before the spec is loaded throws; the spec's own default (suppress) is the
        // right answer in that window anyway.
        // Bridge master off: LSO's own behaviour, so its blur is allowed under shaders.
        if (!LsoBridgeConfig.bridgeEnabledMirrored()) {
            return true;
        }
        return LsoBridgeConfig.SPEC.isLoaded()
            && BridgeFlags.isOnMirrored(LsoBridgeConfig.FILE, LsoBridgeConfig.SPEC,
                    LsoBridgeConfig.CLIENT_LOW_HYDRATION_BLUR_WITH_SHADERS);
    }

    /**
     * Resolved on first tick rather than at class-init: this class is loaded during mod loading by
     * Forge's automatic subscriber injection, and neither {@code ModList} population nor the
     * detector's own reflective setup is guaranteed complete at that point.
     */
    private static boolean isBridgeActive() {
        if (!bridgeActiveResolved) {
            bridgeActiveResolved = true;
            bridgeActive = ModList.get().isLoaded(LsoBridge.LSO_MODID)
                && LsoShaderPackDetector.isShaderModLoaded();
        }
        return bridgeActive;
    }
}
