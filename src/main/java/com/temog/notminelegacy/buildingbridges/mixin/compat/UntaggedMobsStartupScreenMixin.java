package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.QuietStartConfig;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Untagged Mobs opens two menus from login handlers: the startup warning (every login while its world variable
 * {@code guicloseforever} is still 0, which only turns 1 when its "close forever" button is pressed) and the
 * "Untagged Mobs Modifiers" menu (gore, bleeding). This skips both login handlers when {@code suppressStartupScreen}
 * is on, so neither menu opens and the rest of the mod is untouched.
 *
 * <p>{@code remap = false}: the target is a third-party class with no obfuscation mapping. {@code require = 0} so a
 * different Untagged Mobs build without this handler only logs a miss instead of stopping the game. Applied only when
 * {@code untagged_mobs} is loaded (see BuildingBridgesMixinPlugin). {@code @Pseudo} because the mod is not on the
 * compile classpath, so the annotation processor cannot resolve the target.
 */
@Pseudo
@Mixin(targets = {
        "untagged_mobs.procedures.OpenStartupWarningGuiProcedure",
        "untagged_mobs.procedures.OpenModifierMenuProcedure"
})
public abstract class UntaggedMobsStartupScreenMixin {
    @Inject(method = "onPlayerLoggedIn", remap = false, at = @At("HEAD"), cancellable = true, require = 0)
    private static void buildingbridges$skipStartupScreen(PlayerEvent.PlayerLoggedInEvent event, CallbackInfo ci) {
        boolean suppress;
        try {
            suppress = QuietStartConfig.SUPPRESS_UNTAGGED_MOBS_SCREEN.get();
        } catch (IllegalStateException configNotLoaded) {
            suppress = true;
        }
        if (suppress) {
            ci.cancel();
        }
    }
}
