package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * One paid meteor rite that has not been delivered yet. Lives in {@link MeteorRiteDeliveryData} until the meteor
 * landed (or the sky stone site stands), so a server restart does not lose it.
 *
 * <p>States:
 * <ul>
 *   <li>QUEUED: waiting for its due time (telegraph running), or waiting for a ticking, viable column in the ring.</li>
 *   <li>SPAWNED: the meteor entity exists (maybe saved in an unloaded chunk). {@link #entity} is its UUID.</li>
 *   <li>IMPACT: BB's sky stone impact code is handling the landing right now.</li>
 *   <li>SITE: a sky stone meteor landed but its site could not be built yet; retried in the ring.</li>
 *   <li>SETTLING: a sky stone site was built; the entry keeps its site receipt until the world has been saved after
 *       it, so a crash that loses the site's chunk writes is found and repaired at the same site.</li>
 * </ul>
 * All times are overworld game time, which is saved with the world.
 *
 * <p>Site receipt (sky stone only): the exact site a paid meteor's site was committed to (cube centre and the impact
 * point it was planned from). It is written and saved to disk BEFORE any block of that site is written, and it is
 * never dropped while the site is unfinished, so recovery always finishes that one site instead of starting another.
 */
final class MeteorRiteDelivery {
    enum State { QUEUED, SPAWNED, IMPACT, SITE, SETTLING }

    final UUID id;
    ResourceKey<Level> dim;
    /** Current target column (top of the ground); moves when the delivery is diverted. */
    double x, y, z;
    final String variant;
    @Nullable final UUID owner;
    /** The ring the rite asked for, around the Starwell (or around the star when the well is unknown). */
    final int centreX, centreY, centreZ;
    final int ringMin, ringMax;
    State state;
    long dueTime;
    /** When the current state began. */
    long since;
    @Nullable UUID entity;
    /** Respawns after an infrastructure loss, or counted site attempts in SITE. */
    int attempts;
    /** Sky stone only: tuned size and site seed, used by SITE retries. */
    int size;
    long seed;
    /** Sky stone only: a column a failed site was built on, kept out of the next sweep. */
    boolean hasAvoid;
    int avoidX, avoidZ;
    /** Sky stone only: the site receipt (see the class comment). */
    boolean hasSite;
    int siteX, siteY, siteZ;
    int siteImpactX, siteImpactY, siteImpactZ;
    /** Failed attempts to finish the core at the receipt's site; after a few the receipt is given up (no cube there). */
    int siteFailures;

    // Not saved: telegraph warning sound, once-per-delivery log lines and the missing-entity watchdog.
    transient boolean warned;
    transient boolean loggedWait;
    transient long missingTicks;
    /** Loaded from disk (a restart): an impact cannot still be running, and a settling site is checked against its chunk. */
    transient boolean fromDisk;
    /** First tick after a load already handled (due times clamped to the restored game time). */
    transient boolean resumed;
    /** SETTLING: world saves of the site's dimension seen since the site was built. */
    transient int settleSaves;
    /** IMPACT of a plain rite meteor whose HEAD hook ran: the result is confirmed by the RETURN hook of explodeMeteor. */
    transient boolean ackViaReturn;
    /** ONMM variant: its CraterBuiltEvent is expected (ONMM has the signal) before the next tick. */
    transient boolean awaitCrater;

    MeteorRiteDelivery(UUID id, ResourceKey<Level> dim, double x, double y, double z, String variant, @Nullable UUID owner,
                       int centreX, int centreY, int centreZ, int ringMin, int ringMax, State state, long dueTime) {
        this.id = id;
        this.dim = dim;
        this.x = x; this.y = y; this.z = z;
        this.variant = variant;
        this.owner = owner;
        this.centreX = centreX; this.centreY = centreY; this.centreZ = centreZ;
        this.ringMin = ringMin; this.ringMax = ringMax;
        this.state = state;
        this.dueTime = dueTime;
        this.since = dueTime;
    }

    boolean isSkyStone() {
        return MeteorRiteSpawner.SKY_STONE.equals(variant);
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("dim", dim.location().toString());
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        t.putString("variant", variant);
        if (owner != null) t.putUUID("owner", owner);
        t.putIntArray("centre", new int[] {centreX, centreY, centreZ});
        t.putInt("ringMin", ringMin);
        t.putInt("ringMax", ringMax);
        t.putString("state", state.name());
        t.putLong("due", dueTime);
        t.putLong("since", since);
        if (entity != null) t.putUUID("entity", entity);
        t.putInt("attempts", attempts);
        t.putInt("size", size);
        t.putLong("seed", seed);
        if (hasAvoid) t.putIntArray("avoid", new int[] {avoidX, avoidZ});
        if (hasSite) {
            t.putIntArray("site", new int[] {siteX, siteY, siteZ});
            t.putIntArray("siteImpact", new int[] {siteImpactX, siteImpactY, siteImpactZ});
            t.putInt("siteFailures", siteFailures);
        }
        return t;
    }

    void setSite(int x, int y, int z, int impactX, int impactY, int impactZ) {
        hasSite = true;
        siteX = x; siteY = y; siteZ = z;
        siteImpactX = impactX; siteImpactY = impactY; siteImpactZ = impactZ;
        siteFailures = 0;
    }

    void clearSite() {
        hasSite = false;
        siteFailures = 0;
    }

    /** Null when the tag is unreadable (logged by the caller). */
    @Nullable
    static MeteorRiteDelivery load(CompoundTag t) {
        if (!t.hasUUID("id")) return null;
        ResourceLocation dimId = ResourceLocation.tryParse(t.getString("dim"));
        if (dimId == null) return null;
        State state;
        try {
            state = State.valueOf(t.getString("state"));
        } catch (IllegalArgumentException e) {
            state = State.QUEUED;
        }
        int[] c = t.getIntArray("centre");
        int cx = c.length == 3 ? c[0] : (int) Math.floor(t.getDouble("x"));
        int cy = c.length == 3 ? c[1] : (int) Math.floor(t.getDouble("y"));
        int cz = c.length == 3 ? c[2] : (int) Math.floor(t.getDouble("z"));
        MeteorRiteDelivery d = new MeteorRiteDelivery(t.getUUID("id"), ResourceKey.create(Registries.DIMENSION, dimId),
                t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getString("variant"),
                t.hasUUID("owner") ? t.getUUID("owner") : null, cx, cy, cz,
                t.getInt("ringMin"), t.getInt("ringMax"), state, t.getLong("due"));
        d.since = t.getLong("since");
        d.entity = t.hasUUID("entity") ? t.getUUID("entity") : null;
        d.attempts = t.getInt("attempts");
        d.size = t.getInt("size");
        d.seed = t.getLong("seed");
        int[] a = t.getIntArray("avoid");
        if (a.length == 2) {
            d.hasAvoid = true;
            d.avoidX = a[0];
            d.avoidZ = a[1];
        }
        // Absent in files written before the receipt existed: no receipt.
        int[] site = t.getIntArray("site");
        int[] impact = t.getIntArray("siteImpact");
        if (site.length == 3) {
            int[] in = impact.length == 3 ? impact : site;
            d.setSite(site[0], site[1], site[2], in[0], in[1], in[2]);
            d.siteFailures = t.getInt("siteFailures");
        }
        d.fromDisk = true;
        return d;
    }
}
