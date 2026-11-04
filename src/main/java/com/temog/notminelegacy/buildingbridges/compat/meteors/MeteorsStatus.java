package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared, thread-safe status holder for the AE2 x Oh My Meteors compat. Plain static fields so the trade
 * filter, the End guard, the startup audit and the status command can all read and write them without
 * knowing about each other. Nothing here touches AE2 or OMM classes.
 *
 * Field names are a contract with the other Meteors classes; do not rename them.
 */
public final class MeteorsStatus {
    /** How many Fluix Researcher listings the trade filter stripped (written by MeteorsTradeFilter). */
    public static volatile int strippedListings;

    /** Listings expected with every strip switch on, AE2 15.4.11: sky stone 1, compass 1, presses 4. The live figure for the current flags is MeteorsTradeFilter.expectedStrippedCount(). */
    public static final int EXPECTED_STRIPPED = 6;

    /** Existing Fluix Researcher villagers whose offers were cleaned. */
    public static final AtomicInteger villagersCleaned = new AtomicInteger();

    /** OMM meteor projectiles cancelled in the End by MeteorsEndGuard. */
    public static final AtomicInteger endMeteorsBlocked = new AtomicInteger();

    /** True once the server data pack was handed to the pack repository ("registered", not "mounted"). */
    public static volatile boolean serverPackRegistered;

    /** True once the client resource pack was handed to the pack repository. */
    public static volatile boolean clientPackRegistered;

    /** Version strings as the loader reports them, or "unknown" before they are read. */
    public static volatile String ae2Version = "unknown";
    public static volatile String ommVersion = "unknown";

    /** Result of the warn-only version pin check. Starts true so nothing is blamed before the check runs. */
    public static volatile boolean versionOk = true;

    private MeteorsStatus() {}
}
