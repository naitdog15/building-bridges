package com.temog.notminelegacy.buildingbridges.compat.nuclear;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Reflective access to Create Nuclear's radiation system. Create Nuclear is not a compile
 * dependency: its contagion and capability classes sit outside its api package and may move
 * between versions, so every handle is resolved once and a failure only switches the bridge off
 * (Enlightend then keeps its own radiation).
 */
public final class CreateNuclearHooks {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Nuclear");
    private static final String PKG = "net.nuclearteam.createnuclear.";
    public static final ResourceLocation RESISTANCE_ID =
            new ResourceLocation("createnuclear", "generic.irradiated_resistance");

    private static MethodHandle applyContagion;
    private static MethodHandle canBeIrradiated;
    private static MethodHandle getContagionDose;
    private static MethodHandle getContagionTicks;
    private static MethodHandle setContagionTicks;
    private static Capability<?> capability;
    private static Attribute resistance;
    private static boolean failureLogged;

    private CreateNuclearHooks() {}

    private static boolean initDone;
    private static boolean initOk;

    /**
     * Resolves every handle. Returns false (and logs why) when Create Nuclear does not match. The merge and the weave
     * both call it; the first call decides and every later call returns the same answer.
     */
    public static synchronized boolean init() {
        if (!initDone) {
            initOk = resolve();
            initDone = true;
        }
        return initOk;
    }

    private static boolean resolve() {
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> cap = Class.forName(PKG + "content.radiation.capability.RadiationCapability");
            Class<?> icap = Class.forName(PKG + "content.radiation.capability.IRadiationCapability");
            Class<?> provider = Class.forName(PKG + "content.radiation.capability.RadiationProvider");
            applyContagion = lookup.findStatic(cap, "applyContagion",
                    MethodType.methodType(void.class, LivingEntity.class, double.class, int.class));
            canBeIrradiated = lookup.findStatic(cap, "canBeIrradiated",
                    MethodType.methodType(boolean.class, LivingEntity.class));
            getContagionDose = lookup.findVirtual(icap, "getContagionDose", MethodType.methodType(double.class));
            getContagionTicks = lookup.findVirtual(icap, "getContagionTicks", MethodType.methodType(int.class));
            setContagionTicks = lookup.findVirtual(icap, "setContagionTicks",
                    MethodType.methodType(void.class, int.class));
            capability = (Capability<?>) provider.getField("CAP").get(null);
            resistance = ForgeRegistries.ATTRIBUTES.getValue(RESISTANCE_ID);
            if (capability == null || resistance == null) {
                LOGGER.warn("Create Nuclear radiation capability or resistance attribute missing; nuclear bridge off");
                return false;
            }
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Create Nuclear radiation hooks not found; nuclear bridge off: {}", t.toString());
            return false;
        }
    }

    public static Attribute resistanceAttribute() {
        return resistance;
    }

    /** Registers a per-item radiation value for every item in the tag. Returns false (and logs why) on failure. */
    public static boolean registerItemTag(TagKey<Item> tag, double value) {
        try {
            Class<?> registry = Class.forName(PKG + "api.radiation.RadiationRegistry");
            Object builder = registry.getMethod("register").invoke(null);
            Class<?> b = builder.getClass();
            Method tagMethod = b.getMethod("tag", TagKey.class);
            tagMethod.invoke(builder, tag);
            b.getMethod("value", double.class).invoke(builder, value);
            b.getMethod("build").invoke(builder);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Could not register radiation value for {}: {}", tag.location(), t.toString());
            return false;
        }
    }

    /**
     * Create Nuclear's own gate: false for spectators, its immune tag and blacklist, full Radiation
     * Resistance, or with its item radiation switched off. A dose given to such a mob would only be
     * stored and land later, so the bridge gives none.
     */
    public static boolean canBeIrradiated(LivingEntity entity) {
        try {
            return (boolean) canBeIrradiated.invoke(entity);
        } catch (Throwable t) {
            logFailure(t);
            return false;
        }
    }

    private static Object cap(LivingEntity entity) {
        return entity.getCapability(capability).resolve().orElse(null);
    }

    /** Remaining contagion ticks on the entity, 0 when none. */
    public static int contagionTicks(LivingEntity entity) {
        try {
            Object c = cap(entity);
            return c == null ? 0 : (int) getContagionTicks.invoke(c);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Persistent-data keys of a weaker, longer dose held back while a stronger one runs. */
    public static final String HELD_DOSE = "bb_nuclear_held_dose";
    public static final String HELD_UNTIL = "bb_nuclear_held_until";

    /**
     * Applies a contagion dose. Create Nuclear's own call overwrites dose and duration, and one
     * source's dose is never paired with another source's duration. The stronger dose runs; when the
     * weaker one would outlast it, the weaker one is held back and resumes for its remaining time
     * once the stronger one ends ({@link #resumeHeld}). An equal dose keeps the longer time.
     */
    public static void contagion(LivingEntity entity, double dose, int ticks) {
        try {
            Object c = cap(entity);
            if (c == null) {
                return;
            }
            int currentTicks = (int) getContagionTicks.invoke(c);
            if (currentTicks > 0) {
                double currentDose = (double) getContagionDose.invoke(c);
                if (currentDose > dose) {
                    if (ticks > currentTicks) {
                        hold(entity, dose, ticks);
                    }
                    return;
                }
                if (currentDose == dose) {
                    ticks = Math.max(ticks, currentTicks);
                } else if (currentTicks > ticks) {
                    hold(entity, currentDose, currentTicks);
                }
            }
            applyContagion.invoke(entity, dose, ticks);
            writeLedger(entity, dose, ticks);
        } catch (Throwable t) {
            // One entity failing must never break the block or entity tick that called this.
            logFailure(t);
        }
    }

    /** Keeps the strongest dose that outlasts the running one; a weaker or already expired hold is replaced. */
    private static void hold(LivingEntity entity, double dose, int ticks) {
        CompoundTag data = entity.getPersistentData();
        long now = entity.level().getGameTime();
        if (data.contains(HELD_DOSE) && data.getLong(HELD_UNTIL) > now && data.getDouble(HELD_DOSE) >= dose) {
            return;
        }
        data.putDouble(HELD_DOSE, dose);
        data.putLong(HELD_UNTIL, now + ticks);
    }

    /** Re-applies a held dose for its remaining time once the dose that displaced it has ended. */
    public static void resumeHeld(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        long left = data.getLong(HELD_UNTIL) - entity.level().getGameTime();
        if (left <= 0) {
            data.remove(HELD_DOSE);
            data.remove(HELD_UNTIL);
            return;
        }
        if (contagionTicks(entity) > 0) {
            return;
        }
        double dose = data.getDouble(HELD_DOSE);
        data.remove(HELD_DOSE);
        data.remove(HELD_UNTIL);
        contagion(entity, dose, (int) Math.min(Integer.MAX_VALUE, left));
    }

    /**
     * The bridge's own record of the dose it last applied: dose and the game time it runs out. Create Nuclear
     * keeps one contagion per mob and does not save it, so a native dose (15 for 300 from another irradiated
     * mob) can overwrite a longer bridge dose, and a reload loses it. {@link #reconcile} restores it. Stored in
     * the mob's persistent data, which is saved with it.
     */
    public static final String LEDGER_DOSE = "bb_nuclear_dose";
    public static final String LEDGER_UNTIL = "bb_nuclear_until";

    private static void writeLedger(LivingEntity entity, double dose, int ticks) {
        CompoundTag data = entity.getPersistentData();
        data.putDouble(LEDGER_DOSE, dose);
        data.putLong(LEDGER_UNTIL, entity.level().getGameTime() + ticks);
    }

    public static void clearLedger(LivingEntity entity) {
        entity.getPersistentData().remove(LEDGER_DOSE);
        entity.getPersistentData().remove(LEDGER_UNTIL);
    }

    /**
     * Keeps the ledger true to what the mob carries. Called each tick for a mob that has one, before Create
     * Nuclear counts the tick. Returns true when it applied a dose.
     * <ul>
     * <li>Nothing running (reload, chunk unload): the ledger dose is applied for its remaining time.</li>
     * <li>A weaker dose running (a native overwrite): the ledger dose is applied again; {@link #contagion} parks
     * the displaced native dose as a hold, which resumes afterwards like any other held dose.</li>
     * <li>A stronger dose running: the ledger moves to the hold if it would outlast it, then ends.</li>
     * </ul>
     */
    public static boolean reconcile(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        long left = data.getLong(LEDGER_UNTIL) - entity.level().getGameTime();
        // Two ticks of slack: the ledger and Create Nuclear's countdown start in different parts of a tick.
        if (left <= 2 || !entity.isAlive() || !canBeIrradiated(entity)) {
            clearLedger(entity);
            return false;
        }
        double dose = data.getDouble(LEDGER_DOSE);
        try {
            Object c = cap(entity);
            if (c == null) {
                return false;
            }
            int capTicks = (int) getContagionTicks.invoke(c);
            double capDose = capTicks > 0 ? (double) getContagionDose.invoke(c) : 0.0D;
            if (capTicks <= 0 || capDose < dose - 1.0E-6D) {
                contagion(entity, dose, (int) Math.min(Integer.MAX_VALUE, left));
                return true;
            }
            if (capDose > dose + 1.0E-6D) {
                clearLedger(entity);
                if (left > capTicks) {
                    hold(entity, dose, (int) Math.min(Integer.MAX_VALUE, left));
                }
            }
        } catch (Throwable t) {
            logFailure(t);
        }
        return false;
    }

    /** Shortens a running contagion by the given number of ticks. Returns the number of ticks actually removed. */
    public static int drainContagion(LivingEntity entity, int ticks) {
        try {
            Object c = cap(entity);
            if (c == null) {
                return 0;
            }
            int current = (int) getContagionTicks.invoke(c);
            if (current > 0) {
                int removed = Math.max(0, Math.min(current, ticks));
                setContagionTicks.invoke(c, Math.max(0, current - ticks));
                CompoundTag data = entity.getPersistentData();
                // Only the dose the ledger describes is shortened; a native dose running over a parked bridge dose
                // leaves the bridge dose's clock alone.
                if (data.contains(LEDGER_UNTIL)
                        && Math.abs((double) getContagionDose.invoke(c) - data.getDouble(LEDGER_DOSE)) < 1.0E-6D) {
                    data.putLong(LEDGER_UNTIL, data.getLong(LEDGER_UNTIL) - ticks);
                }
                return removed;
            }
        } catch (Throwable t) {
            logFailure(t);
        }
        return 0;
    }

    /** Logs the first runtime failure only, so a broken hook is visible without flooding the log. */
    private static void logFailure(Throwable t) {
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("Create Nuclear radiation call failed; irradium doses may be missing: {}", t.toString());
        }
    }
}
