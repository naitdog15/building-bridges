package com.temog.notminelegacy.buildingbridges.compat.concord.twilight;

import com.temog.notminelegacy.concord.ConcordService;
import com.temog.notminelegacy.concord.EntityClassification;
import net.minecraft.resources.ResourceLocation;

/**
 * Classifies the Twilight Forest goblins and redcaps so their data chat profile treats them as one faction.
 * No race or faction definition is registered, so reputation is unaffected.
 */
final class TwilightConcordBridge {

    private static final ResourceLocation GOBLINS = new ResourceLocation("buildingbridges", "twilight_goblins");

    private static final String[] MEMBERS = {
            "redcap",
            "redcap_sapper",
            "kobold",
            "lower_goblin_knight",
            "upper_goblin_knight",
            "blockchain_goblin"
    };

    private static boolean registered;

    private TwilightConcordBridge() {
    }

    static void register() {
        if (registered) {
            return;
        }
        registered = true;
        EntityClassification goblins = new EntityClassification(GOBLINS, GOBLINS);
        for (String member : MEMBERS) {
            ConcordService.registerEntityClassification(new ResourceLocation("twilightforest", member), goblins);
        }
    }
}
