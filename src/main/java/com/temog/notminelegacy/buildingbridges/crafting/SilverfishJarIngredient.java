package com.temog.notminelegacy.buildingbridges.crafting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.AbstractIngredient;
import net.minecraftforge.common.crafting.IIngredientSerializer;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.stream.Stream;

/**
 * Recipe ingredient that matches a Supplementaries jar containing a captured silverfish,
 * regardless of per-capture data (Scale, UUID, health, etc.).
 *
 * Loose match on {@code BlockEntityTag.MobHolder.EntityData.id == "minecraft:silverfish"};
 * complete renderable example stack for JEI display.
 *
 * Registered under {@code buildingbridges:silverfish_jar} via
 * {@code CraftingHelper.register(...)} in the mod's common setup.
 */
public final class SilverfishJarIngredient extends AbstractIngredient {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceLocation ID = new ResourceLocation("buildingbridges", "silverfish_jar");

    private static final ResourceLocation SUPP_JAR_ID = new ResourceLocation("supplementaries", "jar");
    private static final String MOB_ID = "minecraft:silverfish";
    private static final String BLOCK_ENTITY_TAG = "BlockEntityTag";
    private static final String MOB_HOLDER = "MobHolder";
    private static final String ENTITY_DATA = "EntityData";

    private static int testLogBudget = 12;

    private SilverfishJarIngredient() {
        super(Stream.of(new Ingredient.ItemValue(makeExampleStack())));
    }

    public static SilverfishJarIngredient create() {
        return new SilverfishJarIngredient();
    }

    /** A fully-formed silverfish-in-a-jar used only for display (JEI / recipe book). */
    private static ItemStack makeExampleStack() {
        Item jar = ForgeRegistries.ITEMS.getValue(SUPP_JAR_ID);
        if (jar == null) {
            LOGGER.warn("[BuildingBridges] SilverfishJarIngredient: supplementaries:jar not found while building example stack");
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(jar);

        CompoundTag entityData = new CompoundTag();
        entityData.putString("id", MOB_ID);

        CompoundTag mobHolder = new CompoundTag();
        mobHolder.putString("Name", "Silverfish");
        mobHolder.put(ENTITY_DATA, entityData);
        mobHolder.putFloat("Scale", 0.4F); // display size only; not used for matching

        CompoundTag blockEntityTag = new CompoundTag();
        blockEntityTag.put(MOB_HOLDER, mobHolder);

        stack.getOrCreateTag().put(BLOCK_ENTITY_TAG, blockEntityTag);
        return stack;
    }

    @Override
    public boolean test(@Nullable ItemStack input) {
        if (input == null) {
            return false;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(input.getItem());
        boolean match;
        if (itemId == null) {
            match = false;
        } else if ("supplementaries".equals(itemId.getNamespace())) {
            // Any Supplementaries jar variant containing a captured silverfish. Scan the whole
            // NBT tree for a string tag "id" == "minecraft:silverfish" so we don't depend on the
            // exact key nesting — robust across Supplementaries versions / capture variants.
            CompoundTag tag = input.getTag();
            match = tag != null && containsMobId(tag, MOB_ID);
        } else {
            match = false;
        }
        if (testLogBudget > 0) {
            testLogBudget--;
            LOGGER.info("[BuildingBridges] SilverfishJarIngredient.test: item={} match={} tag={}",
                    itemId, match, input.getTag());
        }
        return match;
    }

    /** Recursively searches an NBT tree for a string tag named "id" equal to {@code mobId}. */
    private static boolean containsMobId(net.minecraft.nbt.Tag node, String mobId) {
        if (node instanceof CompoundTag compound) {
            if (mobId.equals(compound.getString("id"))) {
                return true;
            }
            for (String key : compound.getAllKeys()) {
                if (containsMobId(compound.get(key), mobId)) {
                    return true;
                }
            }
        } else if (node instanceof net.minecraft.nbt.ListTag list) {
            for (net.minecraft.nbt.Tag child : list) {
                if (containsMobId(child, mobId)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IIngredientSerializer<? extends Ingredient> getSerializer() {
        return Serializer.INSTANCE;
    }

    @Override
    public JsonElement toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", ID.toString());
        return json;
    }

    public static final class Serializer implements IIngredientSerializer<SilverfishJarIngredient> {
        public static final Serializer INSTANCE = new Serializer();

        private Serializer() {}

        @Override
        public SilverfishJarIngredient parse(JsonObject json) {
            LOGGER.info("[BuildingBridges] SilverfishJarIngredient.parse(json) — a recipe is using buildingbridges:silverfish_jar");
            return new SilverfishJarIngredient();
        }

        @Override
        public SilverfishJarIngredient parse(FriendlyByteBuf buffer) {
            return new SilverfishJarIngredient();
        }

        @Override
        public void write(FriendlyByteBuf buffer, SilverfishJarIngredient ingredient) {
            // No data — the ingredient is fully described by its type id.
        }
    }
}
