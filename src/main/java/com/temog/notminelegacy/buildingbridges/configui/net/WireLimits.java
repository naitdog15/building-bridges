package com.temog.notminelegacy.buildingbridges.configui.net;

import java.io.IOException;

/** Allocation limits shared by the pure codec and packet adapters. */
public final class WireLimits {
    public static final int MAX_EDITS = 256, MAX_STORES = 128, MAX_PATH = 8;
    public static final int STORE_CHARS = 128, SEGMENT_CHARS = 64;
    /** Shared with the model so a value that validates can always be encoded. */
    public static final int VALUE_CHARS = com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues.MAX_ENCODED_CHARS;
    public static final int MAX_LIST = 512, C2S_BYTES = 32_000, CLIENT_BYTES = 30_000;
    // Kept under vanilla's 1 MiB clientbound payload cap with room for the channel wrapper and discriminator.
    public static final int SNAPSHOT_BYTES = 1_000_000, S2C_BYTES = 8_388_608;
    public static final int MAX_VALUES = 65_536, MAX_MODS = 4096;
    private int remaining;

    public WireLimits() { this(S2C_BYTES); }
    public WireLimits(int budget) { if (budget < 0) throw new IllegalArgumentException(); remaining = budget; }
    public void claim(int bytes) throws IOException {
        if (bytes < 0 || bytes > remaining) throw new IOException("Packet allocation budget exceeded");
        remaining -= bytes;
    }
    public static int count(int count, int max) throws IOException {
        if (count < 0 || count > max) throw new IOException("Count outside limit");
        return count;
    }
    public static void key(String store, java.util.List<String> path) throws IOException {
        if (store == null || store.isEmpty() || store.length() > STORE_CHARS || store.indexOf('\0') >= 0)
            throw new IOException("Invalid store id");
        if (path == null) throw new IOException("Missing path");
        count(path.size(), MAX_PATH);
        for (String segment : path) if (segment == null || segment.isEmpty()
                || segment.length() > SEGMENT_CHARS || segment.indexOf('\0') >= 0)
            throw new IOException("Invalid path segment");
    }
}
