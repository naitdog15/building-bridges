package com.temog.notminelegacy.buildingbridges.compat.concord.twilight;

import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
import com.temog.notminelegacy.buildingbridges.config.toggle.ConcordBridgesToggle;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Registers the Twilight Forest goblin classifications when both Concord and Twilight Forest are present. */
@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TwilightConcordSetup {

    private TwilightConcordSetup() {
    }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        ModList mods = ModList.get();
        if (mods.isLoaded("nml_concord") && mods.isLoaded("twilightforest")) {
            // Boot-time registration: the master switch is sampled once here, so a change needs a restart.
            boolean active = ConcordBridgesToggle.on();
            BridgeLatches.record("concord-bridges", active);
            if (!active) {
                return;
            }
            // The bridge is the only class touching Concord, so it is never loaded without it.
            event.enqueueWork(() -> TwilightConcordBridge.register());
        }
    }
}
