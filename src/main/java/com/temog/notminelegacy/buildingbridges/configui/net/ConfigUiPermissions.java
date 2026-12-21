package com.temog.notminelegacy.buildingbridges.configui.net;
import net.minecraft.server.level.ServerPlayer;
public final class ConfigUiPermissions {
    private ConfigUiPermissions() {}
    public static boolean canEdit(ServerPlayer player) {
        if (player == null || player.getServer() == null) return false;
        return player.hasPermissions(2) || (player.getServer().isSingleplayer()
                && player.getServer().isSingleplayerOwner(player.getGameProfile()));
    }
}
