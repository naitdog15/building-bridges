package com.temog.notminelegacy.buildingbridges.compat.mediumcore;

import java.lang.reflect.Method;
import java.util.UUID;

import com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartConfig;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * What a Baubley Heart Canisters heart gives back of the max health Mediumcore took. Uses only
 * vanilla types and Mediumcore's own modifier id, so it is safe to call on both sides and with
 * either mod absent (it then answers 0).
 *
 * <p>Mediumcore stores what it took as one ADDITION modifier on {@code generic.max_health}
 * (the value is 0 or negative) and mirrors it in {@code PlayerPersisted.MediumcoreHealthModifier}.
 * This class reads and rewrites only that modifier, the same way Mediumcore re-applies it.
 */
public final class MediumcoreHeartRules {

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private MediumcoreHeartRules() {}

    /** Mediumcore's persisted-NBT key (inside {@code PlayerPersisted}). */
    public static final String NBT_KEY = "MediumcoreHealthModifier";
    /** Mediumcore's max-health modifier id: the same seed it uses. */
    public static final UUID MODIFIER_UUID = Mth.createInsecureUUID(RandomSource.create(111222333441249L));
    private static final String MODIFIER_NAME = "MediumcoreHealthMod";
    /** Mediumcore's initial (starting health) modifier id. */
    private static final UUID INITIAL_UUID = Mth.createInsecureUUID(RandomSource.create(2929292911123L));

    /** Configured HP for a heart item id, before capping at what is missing. */
    public static float configuredFor(ResourceLocation itemId) {
        if (itemId == null || !"bhc".equals(itemId.getNamespace())) return 0.0F;
        return switch (itemId.getPath()) {
            case "red_heart" -> (float) (double) MediumcoreHeartConfig.RED_HEART_HP.get();
            case "yellow_heart" -> (float) (double) MediumcoreHeartConfig.YELLOW_HEART_HP.get();
            case "green_heart" -> (float) (double) MediumcoreHeartConfig.GREEN_HEART_HP.get();
            case "blue_heart" -> (float) (double) MediumcoreHeartConfig.BLUE_HEART_HP.get();
            default -> 0.0F;
        };
    }

    /** The modifier value (0 or negative) Mediumcore currently has on this player. */
    public static double modifierValue(Player player) {
        AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return 0.0;
        AttributeModifier m = inst.getModifier(MODIFIER_UUID);
        return m == null ? 0.0 : m.getAmount();
    }

    /** HP of max health Mediumcore has taken from this player (0 = nothing missing). */
    public static float lostMaxHealth(Player player) {
        return MediumcoreHeartMath.lost(modifierValue(player));
    }

    /** What eating a stack would do right now: HP of lost max health restored, and HP of temporary hearts granted. */
    public record Preview(float restoredHp, float tempHp) {
        public static final Preview NONE = new Preview(0.0F, 0.0F);
    }

    /** True when the heart rules apply to this player: master switch on (through the server mirror, so the client HUD follows a remote server) and Mediumcore mode on. */
    public static boolean active(Player player) {
        return player != null && com.temog.notminelegacy.buildingbridges.configui.BridgeFlags.isOnMirrored(
                "buildingbridges/mediumcore-&-baubley-heart-canisters.toml",
                MediumcoreHeartConfig.SPEC, MediumcoreHeartConfig.ENABLED) && mediumcoreModeOn(player);
    }

    /** Baubley Heart Canisters' red heart (tier 1: one heart of max health and one heart healed, no temporary hearts). */
    public static boolean isRedHeart(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && "bhc".equals(id.getNamespace()) && "red_heart".equals(id.getPath());
    }

    /** HP a red heart heals in total (config redHeartHealHp). */
    public static float redHealHp() { return (float) (double) MediumcoreHeartConfig.RED_HEART_HEAL_HP.get(); }

    /** Pure query, no side effects. Red hearts restore lost max health only (never temporary hearts); golden apples and any other item give 0. */
    public static Preview previewFor(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) return Preview.NONE;
        if (!active(player)) return Preview.NONE;
        float tier = configuredFor(ForgeRegistries.ITEMS.getKey(stack.getItem()));
        if (!(tier > 0.0F)) return Preview.NONE;
        double m = modifierValue(player);
        float restored = MediumcoreHeartMath.restore(tier, m);
        if (isRedHeart(stack)) return new Preview(restored, 0.0F);
        float temp = MediumcoreHeartMath.tempGranted(tempPoolHp(player), MediumcoreHeartMath.overflow(tier, m), capHp());
        return new Preview(restored, temp);
    }

    /** HP of Mediumcore-lost max health eating this stack would restore (0 if none). */
    public static float restoreFor(Player player, ItemStack stack) { return previewFor(player, stack).restoredHp(); }

    /** HP of temporary hearts eating this stack would grant (0 if none). */
    public static float tempFor(Player player, ItemStack stack) { return previewFor(player, stack).tempHp(); }

    /** Server side: restores {@code hp} of Mediumcore-lost max health (moves its modifier toward 0) and clamps health. */
    public static void applyRestore(Player player, float hp) {
        if (hp <= 0.0F) return;
        double next = MediumcoreHeartMath.after(modifierValue(player), hp);
        var persisted = player.getPersistentData().getCompound("PlayerPersisted");
        persisted.putDouble(NBT_KEY, next);
        player.getPersistentData().put("PlayerPersisted", persisted);
        setModifier(player, MODIFIER_UUID, MODIFIER_NAME, next);
        LOGGER.info("Mediumcore heart restore: +{} HP, modifier now {} (persisted read-back {})", hp, next,
                player.getPersistentData().getCompound("PlayerPersisted").getDouble(NBT_KEY));
        player.setHealth(Mth.clamp(player.getHealth(), 0.0F, player.getMaxHealth()));
    }

    // --- Temporary hearts: a pool of extra max health, granted full, spent first by damage, never refilled ---

    private static final UUID TEMP_UUID = Mth.createInsecureUUID(RandomSource.create(5150411977431L));
    private static final String TEMP_NAME = "BuildingBridgesTempHearts";
    /** Key inside {@code PlayerPersisted}: pool HP, kept across death-free relogs, cleared on death. */
    public static final String TEMP_NBT_KEY = "BuildingBridgesTempHeartsHp";

    private static float capHp() { return MediumcoreHeartConfig.TEMP_HEARTS_CAP.get() * 2.0F; }

    /** The player's temporary pool in HP (= the amount of its max-health modifier; readable on the client). */
    public static float tempPoolHp(Player player) {
        AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
        AttributeModifier m = inst == null ? null : inst.getModifier(TEMP_UUID);
        return m == null ? 0.0F : (float) Math.max(0.0, m.getAmount());
    }

    /** Containers (hearts) the pool shows; a half-spent heart still counts. */
    public static int tempHearts(Player player) { return MediumcoreHeartMath.containers(tempPoolHp(player)); }

    /** Max health without the temporary pool: everything else (20 + Mediumcore + canisters + life shards + LSO ...). */
    public static float normalMaxHealth(Player player) { return player.getMaxHealth() - tempPoolHp(player); }

    /** Server side: adds {@code hp} to the pool (capped), as extra max health. Health itself is not raised. */
    public static void grantTemp(Player player, float hp) {
        if (hp <= 0.0F) return;
        setPool(player, MediumcoreHeartMath.poolAfterGrant(tempPoolHp(player), hp, capHp()));
    }

    /** Server side: lets the pool take a hit first; returns the damage left over for normal health. */
    public static float absorbDamage(Player player, float damage) {
        float pool = tempPoolHp(player);
        float taken = MediumcoreHeartMath.absorbed(pool, damage);
        if (taken > 0.0F) setPool(player, pool - taken);
        return damage - taken;
    }

    /** Server side: empties the pool (death). */
    public static void clearTemp(Player player) { setPool(player, 0.0F); }

    /** Server side: puts the saved pool back on the attribute (login, respawn, dimension change). */
    public static void reapplyTemp(Player player) {
        float saved = player.getPersistentData().getCompound("PlayerPersisted").getFloat(TEMP_NBT_KEY);
        if (saved > 0.0F || tempPoolHp(player) > 0.0F) setPool(player, saved);
    }

    /** Server side: health may never sit above the normal max while a pool exists (it is not refillable). */
    public static void enforceNormalMax(Player player) {
        if (tempPoolHp(player) <= 0.0F) return;
        float limit = normalMaxHealth(player);
        if (player.getHealth() > limit) player.setHealth(limit);
    }

    private static void setPool(Player player, float pool) {
        pool = Math.max(0.0F, pool);
        var persisted = player.getPersistentData().getCompound("PlayerPersisted");
        if (pool > 0.0F) persisted.putFloat(TEMP_NBT_KEY, pool); else persisted.remove(TEMP_NBT_KEY);
        player.getPersistentData().put("PlayerPersisted", persisted);
        setModifier(player, TEMP_UUID, TEMP_NAME, pool);
        LOGGER.info("Temporary hearts pool now {} HP (persisted read-back {})", pool,
                player.getPersistentData().getCompound("PlayerPersisted").getFloat(TEMP_NBT_KEY));
        if (pool <= 0.0F) {
            AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
            if (inst != null) inst.removeModifier(TEMP_UUID);
        }
    }

    private static void setModifier(Player player, UUID id, String name, double amount) {
        AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return;
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
    }

    // --- Death: keep other mods' max health out of what Mediumcore takes ---

    /** Mediumcore's persisted modifier value read before its death handler runs. */
    public static double persistedModifier(Player player) {
        return player.getPersistentData().getCompound("PlayerPersisted").getDouble(NBT_KEY);
    }

    /** Base 20 plus Mediumcore's initial modifier: the only part of max health Mediumcore may measure. */
    public static double ownBase(Player player) {
        AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return 20.0;
        AttributeModifier init = inst.getModifier(INITIAL_UUID);
        return inst.getBaseValue() + (init == null ? 0.0 : init.getAmount());
    }

    /** Rewrites Mediumcore's death result so it is based on its own modifiers only (server, after Mediumcore's handler). */
    public static void fixDeath(Player player, double mBefore, double ownBase) {
        double dec = mediumcoreConfig("healthDecreasePerDeath", 2.0);
        double min = mediumcoreConfig("minimumPlayerHealth", 6.0);
        double max = mediumcoreConfig("maxPlayerHealth", 20.0);
        double fixed = MediumcoreHeartMath.afterDeath(mBefore, ownBase, dec, min, max);
        var persisted = player.getPersistentData().getCompound("PlayerPersisted");
        double theirs = persisted.getDouble(NBT_KEY);
        persisted.putDouble(NBT_KEY, fixed);
        player.getPersistentData().put("PlayerPersisted", persisted);
        LOGGER.info("Mediumcore death: modifier {} -> {} (Mediumcore wrote {}; base+own {})", mBefore, fixed, theirs, ownBase);
    }

    private static double mediumcoreConfig(String field, double fallback) {
        try {
            Object cfg = Class.forName("com.github.alexmodguy.mediumcore.Mediumcore").getField("CONFIG").get(null);
            Object v = cfg.getClass().getField(field).get(cfg);
            return (Double) ((net.minecraftforge.common.ForgeConfigSpec.ConfigValue<?>) v).get();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return fallback;
        }
    }

    /** The temporary pool as saved in the player's persisted data (what a relog restores). */
    public static float persistedPoolHp(Player player) {
        return player.getPersistentData().getCompound("PlayerPersisted").getFloat(TEMP_NBT_KEY);
    }

    /** The temporary pool's modifier id (so a test can drop it to simulate a relog). */
    public static UUID tempModifierId() { return TEMP_UUID; }

    // --- Mediumcore's game rule, looked up reflectively so there is no compile dependency ---

    private static Method isMode;
    private static boolean modeLookedUp;

    /**
     * True when Mediumcore is loaded and its game rule is on. On the client the rule is Mediumcore's own
     * synced value; if that reads off or cannot be read, a Mediumcore modifier or a temporary pool on the
     * player still proves the mode is on.
     */
    public static boolean mediumcoreModeOn(Player player) {
        boolean rule = readRule(player);
        if (rule || !player.level().isClientSide) return rule;
        return modifierValue(player) < 0.0 || tempPoolHp(player) > 0.0F;
    }

    private static boolean readRule(Player player) {
        try {
            if (!modeLookedUp) {
                modeLookedUp = true;
                isMode = Class.forName("com.github.alexmodguy.mediumcore.GameRuleRegistry")
                        .getMethod("isMediumCoreMode", GameRules.class);
            }
            if (isMode == null) return false;
            return (Boolean) isMode.invoke(null, player.level().getGameRules());
        } catch (ReflectiveOperationException | LinkageError e) {
            isMode = null;
            return false;
        }
    }
}
