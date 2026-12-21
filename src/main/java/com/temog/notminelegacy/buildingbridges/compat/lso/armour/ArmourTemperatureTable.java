package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

/**
 * The lean table of the Armour Temperature bridge: item -> warm/cool, class (themed/metal), switch group and the protection this
 * bridge supplies. Read from the BB jar (data/buildingbridges/armour_temperature/&lt;modid&gt;.json) on BOTH sides at first use, so
 * no sync packet is needed and the client tooltip sees the same table. No LSO or optional-mod imports; ids resolve by registry name.
 * A file is skipped when its mod is not loaded, unknown ids are skipped quietly, a malformed file logs one WARN and is skipped.
 */
public final class ArmourTemperatureTable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIR_MOD = "buildingbridges";

    public enum Lean { WARM, COOL }

    public enum Kind { THEMED, METAL }

    /**
     * @param protection degrees of resistance this piece gets from the bridge (cold resistance for warm, heat resistance for cool); 0 when LSO already covers it
     * @param slot       the armour slot the item occupies
     */
    public record Entry(ResourceLocation id, Lean lean, Kind kind, String mod, String group, EquipmentSlot slot, float protection, boolean replacesLso) {
        /** Entry that adds to LSO's own data (the usual case). */
        public Entry(ResourceLocation id, Lean lean, Kind kind, String mod, String group, EquipmentSlot slot, float protection) {
            this(id, lean, kind, mod, group, slot, protection, false);
        }

        public float slotShare() {
            return switch (slot) {
                case HEAD -> ArmourTemperatureMath.slotShare("head");
                case CHEST -> ArmourTemperatureMath.slotShare("chest");
                case LEGS -> ArmourTemperatureMath.slotShare("legs");
                case FEET -> ArmourTemperatureMath.slotShare("feet");
                default -> 0.0f;
            };
        }
    }

    /** What a tooltip shows for one piece. All zero fields mean "nothing is running for this piece". */
    public record Description(Lean lean, float penaltyDegrees, float speedPercent) {}

    private static volatile Map<Item, Entry> table;

    private ArmourTemperatureTable() {}

    public static Map<Item, Entry> table() {
        Map<Item, Entry> t = table;
        if (t == null) {
            synchronized (ArmourTemperatureTable.class) {
                t = table;
                if (t == null) {
                    t = load();
                    table = t;
                }
            }
        }
        return t;
    }

    /** The table entry of an item, or null (also null for every item when the bridge's table is empty). */
    public static Entry lookup(Item item) {
        return table().get(item);
    }

    /** Master switch, the mod's switch or the group's switch: is this entry's lean in force right now? */
    public static boolean active(Entry e) {
        if (e == null || !LsoArmourTemperatureConfig.on()) {
            return false;
        }
        return e.group() != null ? LsoArmourTemperatureConfig.groupOn(e.group()) : LsoArmourTemperatureConfig.modOn(e.mod());
    }

    public static boolean active(Item item) {
        return active(lookup(item));
    }

    /**
     * Resistance of the lean's kind this piece effectively has, which is what the penalty is a third of: the larger of LSO's own item
     * data and the bridge's protection (scaled by the protection multiplier). A max, not a sum, so the same numbers installed twice (for
     * example the staged datapack next to this bridge) never double, and a protection multiplier of 0 also removes the penalty.
     */
    public static float resistance(Entry e) {
        if (e.replacesLso()) {
            return e.protection() * LsoArmourTemperatureConfig.protectionMultiplier(); // the bridge's numbers REPLACE LSO's for this item
        }
        float[] lso = ArmourTemperatureState.lsoResistance(e.id());
        float own = e.lean() == Lean.WARM ? lso[0] : lso[1];
        return Math.max(own, e.protection() * LsoArmourTemperatureConfig.protectionMultiplier());
    }

    /** The part of the bridge's protection LSO's own data does not already give (what the protection modifier adds). */
    public static float protectionShortfall(Entry e) {
        float[] lso = ArmourTemperatureState.lsoResistance(e.id());
        float own = e.lean() == Lean.WARM ? lso[0] : lso[1];
        return Math.max(0.0f, e.protection() * LsoArmourTemperatureConfig.protectionMultiplier() - own);
    }

    /** Per-piece penalty degrees (before the whole-outfit caps), strength applied. */
    public static float piecePenalty(Entry e) {
        float strength = e.lean() == Lean.WARM ? LsoArmourTemperatureConfig.warmStrength() : LsoArmourTemperatureConfig.coolStrength();
        return resistance(e) / ArmourTemperatureMath.PENALTY_DIVISOR * strength;
    }

    /** Per-piece speed bonus in percent (slot share x class bonus x strength, before the 1.5 cap). */
    public static float pieceSpeedPercent(Entry e) {
        float bonus = e.kind() == Kind.THEMED ? ArmourTemperatureMath.THEMED_SPEED_BONUS : ArmourTemperatureMath.METAL_SPEED_BONUS;
        return e.slotShare() * bonus * LsoArmourTemperatureConfig.speedStrength() * 100.0f;
    }

    /**
     * Tooltip numbers for a stack: null when the item is not in the table, its switch is off, or LSO gives it no resistance of its kind
     * (then no tooltip line). Penalty is 0 while the target shift is off or its mixin did not attach, speed is 0 while the speed lever
     * is off or its mixin did not attach, so a tooltip never promises a trade-off that is not running.
     */
    public static Description describe(ItemStack stack) {
        Entry e = lookup(stack.getItem());
        if (e == null || !active(e) || !ArmourTemperatureState.lsoLoaded() || resistance(e) <= 0.0f) {
            return null;
        }
        float pen = LsoArmourTemperatureConfig.targetShiftOn() && ArmourTemperatureState.shiftHookApplied ? piecePenalty(e) : 0.0f;
        float spd = LsoArmourTemperatureConfig.speedOn() && ArmourTemperatureState.speedHookApplied ? pieceSpeedPercent(e) : 0.0f;
        if (pen <= 0.0f && spd <= 0.0f) {
            return null;
        }
        return new Description(e.lean(), pen, spd);
    }

    private static Map<Item, Entry> load() {
        Map<Item, Entry> out = new HashMap<>();
        try {
            IModFileInfo info = ModList.get().getModFileById(DIR_MOD);
            Path dir = info == null ? null : info.getFile().findResource("data", DIR_MOD, "armour_temperature");
            if (dir == null || !Files.isDirectory(dir)) {
                LOGGER.debug("[BuildingBridges] armour temperature table folder not found, bridge table empty");
                return Collections.unmodifiableMap(out);
            }
            List<Path> files;
            try (var s = Files.list(dir)) {
                files = new ArrayList<>(s.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList());
            }
            for (Path file : files) {
                loadFile(file, out);
            }
        } catch (Exception ex) {
            LOGGER.warn("[BuildingBridges] armour temperature table could not be read: {}", ex.toString());
        }
        return Collections.unmodifiableMap(out);
    }

    private static void loadFile(Path file, Map<Item, Entry> out) {
        String name = file.getFileName().toString();
        try (BufferedReader r = Files.newBufferedReader(file)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            String mod = root.get("mod").getAsString();
            if (!ModList.get().isLoaded(mod)) {
                LOGGER.debug("[BuildingBridges] armour table {} skipped: mod {} not loaded", name, mod);
                return;
            }
            int count = 0;
            for (JsonElement setEl : root.getAsJsonArray("sets")) {
                JsonObject set = setEl.getAsJsonObject();
                Lean lean = "warm".equals(set.get("lean").getAsString()) ? Lean.WARM : Lean.COOL;
                Kind kind = "metal".equals(set.get("class").getAsString()) ? Kind.METAL : Kind.THEMED;
                String group = set.has("group") ? set.get("group").getAsString() : null;
                float fullProtection = set.has("protection") ? set.get("protection").getAsFloat() : 0.0f;
                boolean replaces = set.has("replace") && set.get("replace").getAsBoolean();
                JsonObject pieces = set.has("pieces") ? set.getAsJsonObject("pieces") : null;
                JsonArray items = set.getAsJsonArray("items");
                for (JsonElement itemEl : items) {
                    ResourceLocation id = new ResourceLocation(itemEl.getAsString());
                    if (!ForgeRegistries.ITEMS.containsKey(id)) {
                        continue;
                    }
                    Item item = ForgeRegistries.ITEMS.getValue(id);
                    if (!(item instanceof ArmorItem armor)) {
                        continue;
                    }
                    EquipmentSlot slot = armor.getEquipmentSlot();
                    float share = new Entry(id, lean, kind, mod, group, slot, 0.0f, false).slotShare();
                    float protection = pieces != null && pieces.has(id.toString()) ? pieces.get(id.toString()).getAsFloat() : fullProtection * share;
                    out.put(item, new Entry(id, lean, kind, mod, group, slot, protection, replaces));
                    count++;
                }
            }
            LOGGER.debug("[BuildingBridges] armour table {}: {} items", name, count);
        } catch (Exception ex) {
            LOGGER.warn("[BuildingBridges] armour temperature table {} is malformed and was skipped: {}", name, ex.toString());
        }
    }
}
