package com.temog.notminelegacy.buildingbridges.compat.nuclear;

import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ActiveRegistries;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.CindriteInstability;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.DrainBudget;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.EmissionContext;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ScanBudget;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveScan;
import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;
import com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Create Nuclear x Enlightend radiation merge. Create Nuclear's radiation is the only system:
 * Enlightend's sources (placed irradium, carried items, Glowgourd, the bomb) feed Create Nuclear's
 * contagion dose and item registry, and Enlightend's own dose meter is switched off by the mixins
 * in {@code mixin.nuclear}. Nothing here runs unless both mods are loaded.
 */
public final class NuclearBridge {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Nuclear");
    public static final String CREATE_NUCLEAR = "createnuclear";
    public static final String ENLIGHTEND = "enlightened_end";

    private static final String EL = ENLIGHTEND;
    static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "immune_to_radiation"));
    private static final TagKey<Block> BLOCK_LOW = blockTag(EL, "low_radioactive");
    private static final TagKey<Block> BLOCK_MEDIUM = blockTag(EL, "medium_radioactive");
    private static final TagKey<Block> BLOCK_HIGH = blockTag(EL, "high_radioactive");
    private static final TagKey<Block> BLOCK_EXTREME = blockTag(EL, "extreme_radioactive");
    private static final TagKey<Block> SHIELD = blockTag("buildingbridges", "radiation_shielding");
    private static final TagKey<Block> SHIELD_WEAK = blockTag("buildingbridges", "radiation_shielding_weak");
    private static final ResourceLocation NUCLEAR_FURNACE = new ResourceLocation(EL, "nuclear_furnace");
    private static final ResourceLocation ADV_FIRST = new ResourceLocation(EL, "radiation_advancement");
    private static final ResourceLocation ADV_LETHAL = new ResourceLocation(EL, "radiation_lethal_advancement");
    private static final ResourceLocation ADV_DEPLETED = new ResourceLocation(EL, "depleted_irradium_advancement");

    private static final UUID AURA_UUID = UUID.fromString("6f0c2b0e-52a7-4d0b-9f43-7a1c5e0b9d11");
    private static final UUID EFFECT_UUID = UUID.fromString("2c9a4f6d-8f1e-4a55-b0c3-3d2e7a9b6c12");
    static final String AURA_KEY = "bb_nuclear_aura_until";
    /** Enlightend's own distance falloff, kept so irradium reaches as far as it did. */
    private static final double FALLOFF = 0.342D;
    private static final double RANGE = 8.0D;
    private static final double BOMB_RANGE = 16.0D;
    /** Create Nuclear's default threshold for Radiation III. */
    private static final double LETHAL_DOSE = 25.0D;

    private static volatile boolean hooksReady;
    private static volatile boolean creativeImmune = true;

    private NuclearBridge() {}

    private static TagKey<Block> blockTag(String ns, String path) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation(ns, path));
    }

    public static boolean modsPresent() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(CREATE_NUCLEAR) && mods.isLoaded(ENLIGHTEND);
    }

    /**
     * True when the merge is live: both mods, Create Nuclear hooks resolved, config switch on at game
     * start. The switch is read once in {@link #setup()}, so a change while the game runs never leaves
     * the bridge half on.
     */
    public static boolean active() {
        return hooksReady;
    }

    /** The merge as this client should treat it: the server's answer once connected, else its own. */
    public static boolean clientActive() {
        return NuclearClientState.follow(active());
    }

    /** True when creative-mode players are immune. Read once in {@link #setup()}, like the main switch. */
    public static boolean creativeImmune() {
        return active() && creativeImmune;
    }

    /** Latch id shared with the config UI catalog: what this launch actually did with the master switch. */
    private static final String LATCH_ID = "create-nuclear-enlightend-radiation";

    /** Common setup, on the main thread. Call only when both mods are loaded. */
    public static void setup() {
        if (!NuclearBridgeConfig.ENABLED.get()) {
            LOGGER.info("Create Nuclear x Enlightend radiation merge is switched off in the config");
            BridgeLatches.record(LATCH_ID, false);
            return;
        }
        if (!CreateNuclearHooks.init()) {
            BridgeLatches.record(LATCH_ID, false);
            return;
        }
        boolean registered = CreateNuclearHooks.registerItemTag(itemTag("low_radioactive"), NuclearBridgeConfig.ITEM_LOW.get());
        registered &= CreateNuclearHooks.registerItemTag(itemTag("medium_radioactive"), NuclearBridgeConfig.ITEM_MEDIUM.get());
        registered &= CreateNuclearHooks.registerItemTag(itemTag("high_radioactive"), NuclearBridgeConfig.ITEM_HIGH.get());
        registered &= CreateNuclearHooks.registerItemTag(itemTag("extreme_radioactive"), NuclearBridgeConfig.ITEM_EXTREME.get());
        if (!registered) {
            LOGGER.warn("Carried irradium could not be registered with Create Nuclear; nuclear bridge off");
            BridgeLatches.record(LATCH_ID, false);
            return;
        }

        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(EL, "radiation_resistance"));
        double perLevel = NuclearBridgeConfig.RESISTANCE_EFFECT.get();
        if (effect != null && perLevel > 0.0D) {
            effect.addAttributeModifier(CreateNuclearHooks.resistanceAttribute(), EFFECT_UUID.toString(),
                    perLevel, AttributeModifier.Operation.ADDITION);
        }
        creativeImmune = NuclearBridgeConfig.CREATIVE_IMMUNE.get();
        hooksReady = true;
        BridgeLatches.record(LATCH_ID, true);
        LOGGER.info("Create Nuclear x Enlightend radiation merge ready");
    }

    private static TagKey<Item> itemTag(String path) {
        return TagKey.create(Registries.ITEM, new ResourceLocation(EL, path));
    }

    // ------------------------------------------------------------------ sources

    /** Replaces Enlightend's block emission: placed irradium and a fuelled Nuclear Furnace. */
    public static void emitFromBlock(LevelAccessor world, double x, double y, double z) {
        if (!(world instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = BlockPos.containing(x, y, z);
        BlockState here = level.getBlockState(pos);
        if (WeaveGate.instability() && isIrradiumBlock(here) && CindriteInstability.check(level, pos, here, false)) {
            return;
        }
        double rads = blockRads(level, pos, here);
        if (rads <= 0.0D) {
            return;
        }
        double base = rads * NuclearBridgeConfig.BLOCK_DOSE_MULTIPLIER.get();
        if (WeaveGate.enlightend()) {
            // The weave's source modifiers, applied once per source before the receiver loop. A scan that has to wait
            // for the tick budget leaves this round out; a dose lasts longer than the gap to the next emission.
            EmissionContext context = EmissionContext.of(level, pos, base);
            if (context == null) {
                return;
            }
            base = context.dose();
        }
        Vec3 centre = Vec3.atCenterOf(pos);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(RANGE))) {
            irradiate(level, centre, pos, target, base, 20, null);
        }
    }

    private static boolean isIrradiumBlock(BlockState state) {
        return state.is(BLOCK_LOW) || state.is(BLOCK_MEDIUM) || state.is(BLOCK_HIGH) || state.is(BLOCK_EXTREME);
    }

    /** The one dose pulse of an irradium block that Cindrite blew up: five times its own emission (at least a low block's). */
    public static void instabilityPulse(ServerLevel level, BlockPos pos, BlockState state) {
        double base = Math.max(3.0D, blockRads(level, pos, state)) * NuclearBridgeConfig.BLOCK_DOSE_MULTIPLIER.get() * 5.0D;
        Vec3 centre = Vec3.atCenterOf(pos);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(RANGE))) {
            irradiate(level, centre, pos, target, base, 100, null);
        }
    }

    private static double blockRads(ServerLevel level, BlockPos pos, BlockState state) {
        if (NUCLEAR_FURNACE.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock()))) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && be.getPersistentData().getDouble("fuelTime") > 0.0D) {
                // The weave and the LSO furnace warmth both read the burning-furnace registry.
                if (WeaveGate.enlightend() || ModList.get().isLoaded("legendarysurvivaloverhaul")) {
                    ActiveRegistries.registerFurnace(level, pos);
                }
                return 15.0D;
            }
            return 0.0D;
        }
        if (state.is(BLOCK_EXTREME)) {
            return 12.0D;
        }
        if (state.is(BLOCK_HIGH)) {
            return 9.0D;
        }
        if (state.is(BLOCK_MEDIUM)) {
            return 6.0D;
        }
        return state.is(BLOCK_LOW) ? 3.0D : 0.0D;
    }

    /**
     * Shield factors measured just before a bomb explodes, by bomb then by mob. The blast removes the very
     * blocks that shield (it is a power-12 explosion), so a measurement after it would always see open air.
     * Server thread only; each bomb's entry is replaced on every snapshot and removed when the bomb leaves.
     */
    private static final Map<UUID, BombSnapshot> BOMB_SHIELD = new HashMap<>();

    /**
     * Everything measured before a bomb's blast: the shield factor of each mob, and the weave's two bomb numbers (the
     * Cindrite burst multiplier and the Meteoric absorption, 1 and 0 when the weave is off).
     */
    record BombSnapshot(Map<UUID, Double> shield, double cindriteMult, double absorb) {}

    /** Records the shield factor of every mob the coming burst can reach. Called in the bomb's last two ticks. */
    static void snapshotBomb(ServerLevel level, Entity bomb) {
        boolean shielding = NuclearBridgeConfig.SHIELDING.get();
        boolean weave = WeaveGate.enlightend();
        if (!shielding && !weave) {
            return;
        }
        Vec3 centre = bomb.position();
        BlockPos pos = BlockPos.containing(centre);
        Map<UUID, Double> factors = new HashMap<>();
        if (shielding) {
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(BOMB_RANGE))) {
                if (canReceive(target)) {
                    factors.put(target.getUUID(), shieldFactor(level, centre, target, pos));
                }
            }
        }
        double cindriteMult = 1.0D;
        double absorb = 0.0D;
        if (weave && (NuclearWeaveConfig.BOMB_CINDRITE.get() || NuclearWeaveConfig.METEORIC_ABSORB.get())) {
            // A fresh scan, not the cache: the bomb is not on a block centre and it measures once, right before the blast.
            long before = rayReads;
            double[] field = WeaveScan.compute(level, pos, centre);
            ScanBudget.note(WeaveScan.COST + (int) (rayReads - before));
            if (NuclearWeaveConfig.BOMB_CINDRITE.get()) {
                cindriteMult = WeaveScan.bombCindrite(field[WeaveScan.W]);
            }
            if (NuclearWeaveConfig.METEORIC_ABSORB.get()) {
                absorb = WeaveScan.meteoricAbsorb(field[WeaveScan.S]);
            }
        }
        BOMB_SHIELD.put(bomb.getUUID(), new BombSnapshot(factors, cindriteMult, absorb));
    }

    static void forgetBomb(UUID bomb) {
        BOMB_SHIELD.remove(bomb);
    }

    static void forgetAllBombs() {
        BOMB_SHIELD.clear();
    }

    /** The Nuclear Bomb's radiation burst, as one long contagion dose. */
    static void bombBurst(ServerLevel level, Vec3 centre, UUID bomb) {
        BlockPos pos = BlockPos.containing(centre);
        BombSnapshot snapshot = BOMB_SHIELD.remove(bomb);
        double dose = snapshot == null ? 60.0D : 60.0D * snapshot.cindriteMult() * (1.0D - snapshot.absorb());
        int ticks = snapshot == null ? 600 : (int) (600.0D * snapshot.cindriteMult());
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(pos).inflate(BOMB_RANGE))) {
            Double factor = snapshot == null ? null : snapshot.shield().get(target.getUUID());
            irradiate(level, centre, pos, target, dose, ticks, factor);
        }
    }

    /** Glowgourd Slice: a short Radiation I. */
    public static void glowgourd(Entity entity) {
        if (entity instanceof LivingEntity living && !living.level().isClientSide && canReceive(living)) {
            CreateNuclearHooks.contagion(living, 5.0D, 600);
            awardForDose(living, 5.0D);
        }
    }

    /** A Radiator's hit carries the dose Create Nuclear uses for spread between mobs. */
    static void radiatorHit(LivingEntity target) {
        if (canReceive(target)) {
            CreateNuclearHooks.contagion(target, 15.0D, 300);
            awardForDose(target, 15.0D);
        }
    }

    private static boolean canReceive(LivingEntity target) {
        if (!target.isAlive() || target.getType().is(IMMUNE) || !CreateNuclearHooks.canBeIrradiated(target)) {
            return false;
        }
        return !(target instanceof Player player) || !(player.isSpectator() || (player.isCreative() && creativeImmune));
    }

    /** {@code measured} is a shield factor taken earlier (the bomb's snapshot); null measures the ray now. */
    private static void irradiate(ServerLevel level, Vec3 centre, BlockPos source, LivingEntity target,
            double base, int ticks, Double measured) {
        if (!canReceive(target)) {
            return;
        }
        Vec3 body = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
        double distance = Math.max(1.0D, body.distanceTo(centre) * FALLOFF);
        double dose = base / distance;
        if (dose >= 1.0D && NuclearBridgeConfig.SHIELDING.get()) {
            dose *= measured != null ? measured : shieldFactor(level, centre, target, source);
        }
        if (dose < 1.0D) {
            return;
        }
        CreateNuclearHooks.contagion(target, dose, ticks);
        awardForDose(target, dose);
    }

    /** Radiation advancements count the dose that gets past the target's Radiation Resistance. */
    private static void awardForDose(LivingEntity target, double dose) {
        if (!(target instanceof ServerPlayer)) {
            return;
        }
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        AttributeInstance instance = attribute == null ? null : target.getAttribute(attribute);
        double resistance = instance == null ? 0.0D : Math.max(0.0D, Math.min(1.0D, instance.getValue()));
        double felt = dose * (1.0D - resistance);
        if (felt <= 0.0D) {
            return;
        }
        award(target, ADV_FIRST);
        if (felt >= LETHAL_DOSE) {
            award(target, ADV_LETHAL);
        }
    }

    // ------------------------------------------------------------------ shielding

    /**
     * Dose multiplier from the blocks between a source and a mob. Two rays, to 15% and 85% of the mob's
     * height: a mob is only as sheltered as its weaker ray, so a wall that covers half of a tall mob does not
     * protect it. A short mob (the rays under 0.3 blocks apart) gets the one ray.
     */
    public static double shieldFactor(ServerLevel level, Vec3 from, LivingEntity target, BlockPos source) {
        Vec3 base = target.position();
        double height = target.getBbHeight();
        double first = rayFactor(level, from, base.add(0.0D, height * 0.15D, 0.0D), source);
        if (first >= 1.0D || height * 0.7D < 0.3D) {
            return first;
        }
        return Math.max(first, rayFactor(level, from, base.add(0.0D, height * 0.85D, 0.0D), source));
    }

    /** The dose multiplier of the shielding blocks on the line between two points (the weave scales Cindrite by it). */
    public static double shieldBetween(ServerLevel level, Vec3 from, Vec3 to, BlockPos source) {
        return rayFactor(level, from, to, source);
    }

    /** Block reads every shield ray has made since the server started; the weave charges its scans the real count. */
    private static long rayReads;

    public static long rayReads() {
        return rayReads;
    }

    private static double rayFactor(ServerLevel level, Vec3 from, Vec3 to, BlockPos source) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1.0D) {
            return 1.0D;
        }
        Vec3 step = delta.scale(0.5D / length);
        double weight = 0.0D;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        long last = source.asLong();
        Vec3 point = from;
        for (double travelled = 0.5D; travelled < length; travelled += 0.5D) {
            point = point.add(step);
            cursor.set(point.x, point.y, point.z);
            long key = cursor.asLong();
            if (key == last || cursor.equals(source) || !level.isLoaded(cursor)) {
                continue;
            }
            last = key;
            rayReads++;
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) {
                continue;
            }
            if (state.is(SHIELD)) {
                weight += 1.0D;
            } else if (state.is(SHIELD_WEAK)) {
                weight += 0.5D;
            }
        }
        return weight == 0.0D ? 1.0D : Math.pow(0.25D, weight);
    }

    // ------------------------------------------------------------------ depleted irradium

    /** Replaces Enlightend's dose drain: depleted irradium shelters nearby mobs. */
    public static void absorb(LevelAccessor world, double x, double y, double z) {
        if (!(world instanceof ServerLevel level)) {
            return;
        }
        double amount = NuclearBridgeConfig.DEPLETED_IRRADIUM_RESISTANCE.get();
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        BlockPos pos = BlockPos.containing(x, y, z);
        if (WeaveGate.instability() && CindriteInstability.check(level, pos, level.getBlockState(pos), true)) {
            return;
        }
        long until = level.getGameTime() + 60L;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(RANGE))) {
            if (CreateNuclearHooks.contagionTicks(target) > 0) {
                // With the weave on, depleted irradium and the Meteoric shelter share one per-mob drain budget.
                if (WeaveGate.drainBudget()) {
                    DrainBudget.request(target, 4);
                } else {
                    CreateNuclearHooks.drainContagion(target, 4);
                }
                award(target, ADV_DEPLETED);
            }
            AttributeInstance instance = amount > 0.0D ? target.getAttribute(attribute) : null;
            if (instance == null) {
                continue;
            }
            if (instance.getModifier(AURA_UUID) == null) {
                instance.addTransientModifier(new AttributeModifier(AURA_UUID, "Depleted irradium shelter",
                        amount, AttributeModifier.Operation.ADDITION));
            }
            target.getPersistentData().putLong(AURA_KEY, until);
        }
    }

    /** Ends the depleted irradium shelter once the mob has left its range. */
    static void expireAura(LivingEntity entity) {
        if (entity.level().getGameTime() <= entity.getPersistentData().getLong(AURA_KEY)) {
            return;
        }
        entity.getPersistentData().remove(AURA_KEY);
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        AttributeInstance instance = attribute == null ? null : entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(AURA_UUID);
        }
    }

    // ------------------------------------------------------------------ advancements

    private static void award(LivingEntity entity, ResourceLocation id) {
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        Advancement advancement = player.server.getAdvancements().getAdvancement(id);
        if (advancement == null) {
            return;
        }
        AdvancementProgress progress = player.getAdvancements().getOrStartProgress(advancement);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(advancement, criterion);
            }
        }
    }
}
