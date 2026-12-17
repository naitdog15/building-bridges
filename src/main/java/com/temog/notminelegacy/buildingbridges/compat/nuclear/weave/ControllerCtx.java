package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The weave's state of one reactor controller: Veyrite age and surge, advanced once per controller server tick and
 * saved with the controller (key {@code bb_weave}). While the controller ticks, the instance is bound to the server
 * thread ({@link #current()}) so the heat calculation and the leak read the state of the controller they belong to;
 * outside a controller tick nothing is bound and every reader passes through. Create Nuclear's own heat state is not
 * saved by Create Nuclear, but this age is.
 */
public final class ControllerCtx {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");
    public static final String NBT_KEY = "bb_weave";
    private static final ThreadLocal<ControllerCtx> CURRENT = new ThreadLocal<>();

    private static final ResourceLocation VEYRITE_INGOT = new ResourceLocation(WeaveGate.ONMM, "veyrite_ingot");
    private static final ResourceLocation RAW_VEYRITE = new ResourceLocation(WeaveGate.ONMM, "raw_veyrite");
    private static final int PATTERN_SLOTS = 57;

    /** Ticks of Veyrite loaded in the layout; falls by half a tick per tick while none is. Saved. */
    public float veyriteAge;
    /** The controller's aggregate surge and the ticks until it is rolled again. Saved; rolled by the heat package. */
    public float surgeValue;
    public int surgeTicksLeft;

    private long lastAdvanceTick = Long.MIN_VALUE;
    private long layoutTick = Long.MIN_VALUE;
    private int veyriteRods;
    private int availableRods;

    /** The controller whose tick is running on this thread, or null outside a controller tick. */
    public static ControllerCtx current() {
        return CURRENT.get();
    }

    public static void bind(ControllerCtx ctx) {
        if (ctx == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(ctx);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("age", veyriteAge);
        tag.putFloat("surge", surgeValue);
        tag.putInt("surgeLeft", surgeTicksLeft);
        // Read-only information for tests and tooltips: the Veyrite rods and all rods found in the layout at the last advance.
        tag.putInt("rods", veyriteRods);
        tag.putInt("available", availableRods);
        return tag;
    }

    public void load(CompoundTag tag) {
        veyriteAge = Math.max(0.0F, tag.getFloat("age"));
        surgeValue = tag.getFloat("surge");
        surgeTicksLeft = Math.max(0, tag.getInt("surgeLeft"));
    }

    /** Number of Veyrite rods in the available layout, as of the last {@link #advance}. */
    public int veyriteRods() {
        return veyriteRods;
    }

    /**
     * Advances the state by one controller tick. A second call in the same game tick (another mod or a second
     * calculation of the same tick) does nothing, so the age never moves twice per tick.
     */
    public void advance(BlockEntity controller, Level level) {
        long now = level.getGameTime();
        if (lastAdvanceTick == now) {
            return;
        }
        lastAdvanceTick = now;
        layout(controller, now);
        if (veyriteRods > 0) {
            veyriteAge += 1.0F;
            if (WeaveGate.surge()) {
                if (surgeTicksLeft <= 0) {
                    rollSurge(level.getRandom());
                } else {
                    surgeTicksLeft--;
                }
            } else {
                surgeValue = 0.0F;
            }
        } else {
            if (veyriteAge > 0.0F) {
                veyriteAge = Math.max(0.0F, veyriteAge - 0.5F);
            }
            surgeValue = 0.0F;
            surgeTicksLeft = 0;
        }
    }

    /** Ticks between two surge rolls. */
    public static final int SURGE_PERIOD = 400;

    /** Veyrite's fade: 1 when new, falling to a floor of 0.40 at age 7200. 1 when fade is switched off. */
    public float fade() {
        return WeaveGate.veyriteFade() ? Math.max(0.40F, 1.0F - veyriteAge / 12000.0F) : 1.0F;
    }

    /** The most the aggregate surge can reach: 12 per rod rising to 32 as the rod fades, summed over the rods, capped at 40. */
    public float surgeMax() {
        float f = fade();
        return Math.min(40.0F, veyriteRods * (12.0F + 20.0F * (1.0F - f) / 0.6F));
    }

    /** One aggregate surge for the controller, uniform in [-A/4, A], held for {@link #SURGE_PERIOD} ticks. */
    private void rollSurge(net.minecraft.util.RandomSource random) {
        float a = surgeMax();
        surgeValue = -0.25F * a + random.nextFloat() * 1.25F * a;
        surgeTicksLeft = SURGE_PERIOD;
    }

    /** Heat the calculation adds on top of Create Nuclear's own sum: the surge, while Veyrite is loaded. */
    public float surgeNow() {
        return veyriteRods > 0 && WeaveGate.surge() ? surgeValue : 0.0F;
    }

    /**
     * Rounding left over by the heat mixin: Create Nuclear's base heat is an integer, so a faded or boosted base is
     * rounded there and the fraction is carried here and added back when the calculation returns. Both fields belong
     * to one calculation, which starts by clearing them.
     */
    public double heatRemainder;
    public double pendingBaseFraction;

    /** The layout read, memoised for one game tick. */
    private void layout(BlockEntity controller, long now) {
        if (layoutTick == now) {
            return;
        }
        layoutTick = now;
        int[] counts = Layout.count(controller);
        veyriteRods = counts[0];
        availableRods = counts[1];
    }

    public int availableRods() {
        return availableRods;
    }

    /**
     * Reads the controller's rods the way Create Nuclear's heat calculator does: the blueprint in the controller's
     * slot 0 lists the rods by slot, and a rod counts only while the input blocks hold an item for it (each held item
     * serves one slot, lowest slot first). Reflection on two public controller methods and NBT only, so nothing here
     * needs Create Nuclear at compile time.
     */
    static final class Layout {
        private static boolean resolved;
        private static boolean broken;
        private static Method getInventoryObject;
        private static Method getDisplayState;
        private static Method displayItems;

        private Layout() {}

        static int[] count(BlockEntity controller) {
            int[] none = {0, 0};
            if (broken) {
                return none;
            }
            try {
                if (!resolved) {
                    getInventoryObject = controller.getClass().getMethod("getInventoryObject");
                    getDisplayState = controller.getClass().getMethod("getDisplayState");
                    resolved = true;
                }
                Object inventory = getInventoryObject.invoke(controller);
                if (!(inventory instanceof IItemHandler handler)) {
                    return none;
                }
                ItemStack blueprint = handler.getStackInSlot(0);
                CompoundTag tag = blueprint.isEmpty() ? null : blueprint.getTag();
                if (tag == null || !tag.contains("pattern", Tag.TAG_COMPOUND)) {
                    return none;
                }
                ListTag list = tag.getCompound("pattern").getList("Items", Tag.TAG_COMPOUND);
                if (list.isEmpty()) {
                    return none;
                }
                Object display = getDisplayState.invoke(controller);
                Map<Item, Integer> available = new HashMap<>();
                if (display != null) {
                    if (displayItems == null) {
                        displayItems = display.getClass().getMethod("items");
                    }
                    Object items = displayItems.invoke(display);
                    if (items instanceof Map<?, ?> map) {
                        for (Map.Entry<?, ?> e : map.entrySet()) {
                            if (e.getKey() instanceof Item item && e.getValue() instanceof Integer n) {
                                available.put(item, n);
                            }
                        }
                    }
                }
                ItemStack[] bySlot = new ItemStack[PATTERN_SLOTS];
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    int slot = entry.getInt("Slot");
                    if (slot >= 0 && slot < PATTERN_SLOTS) {
                        bySlot[slot] = ItemStack.of(entry);
                    }
                }
                int veyrite = 0;
                int total = 0;
                for (ItemStack stack : bySlot) {
                    if (stack == null || stack.isEmpty()) {
                        continue;
                    }
                    Item item = stack.getItem();
                    if (available.getOrDefault(item, 0) > 0) {
                        available.merge(item, -1, Integer::sum);
                        total++;
                        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                        if (VEYRITE_INGOT.equals(id) || RAW_VEYRITE.equals(id)) {
                            veyrite++;
                        }
                    }
                }
                return new int[] {veyrite, total};
            } catch (Throwable t) {
                broken = true;
                LOGGER.warn("Could not read a reactor controller's rods; Veyrite age stays at 0: {}", t.toString());
                return none;
            }
        }
    }
}
