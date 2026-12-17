package com.temog.notminelegacy.buildingbridges.compat.nuclear;

/**
 * What the connected server said about the radiation merge, or null when no server has said (single player
 * before login, a server without the bridge). No client classes here: the packet handler and the overlay mixin
 * both reach it, and the logout reset lives in {@code client.nuclear.NuclearClientEvents}.
 */
public final class NuclearClientState {
    private static volatile Boolean serverActive;

    private NuclearClientState() {}

    public static void set(boolean active) {
        serverActive = active;
    }

    public static void clear() {
        serverActive = null;
    }

    /** The server's answer when there is one, else the client's own. */
    public static boolean follow(boolean own) {
        Boolean server = serverActive;
        return server != null ? server : own;
    }
}
