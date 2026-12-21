package com.temog.notminelegacy.buildingbridges.client.configui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;

/**
 * Key mappings for the config UI. Client-only: this class is first touched from the client-only
 * {@code RegisterKeyMappingsEvent} handler in {@link ConfigUiClientSetup}.
 */
public final class ConfigUiKeys {
    public static final String CATEGORY = "key.categories.buildingbridges";

    /** Opens the bridge list from in game. Unbound by default. */
    public static final KeyMapping OPEN = new KeyMapping(
            "key.buildingbridges.open_config",
            KeyConflictContext.IN_GAME,
            InputConstants.UNKNOWN,
            CATEGORY);

    private ConfigUiKeys() {}
}
