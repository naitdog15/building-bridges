package com.temog.notminelegacy.buildingbridges.crafting;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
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

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/**
 * Generic recipe ingredient that matches any Supplementaries jar containing a specific captured mob.
 *
 * Usage in recipe JSON:
 * <pre>
 * { "type": "buildingbridges:mob_jar", "mob_id": "minecraft:silverfish" }
 * { "type": "buildingbridges:mob_jar", "mob_id": "minecraft:bee" }
 * { "type": "buildingbridges:mob_jar", "mob_id": "minecraft:endermite" }
 * </pre>
 *
 * Matching is a loose recursive scan of the item's full NBT for a string tag named {@code "id"}
 * equal to the target mob ID, so it is robust across Supplementaries NBT layout changes.
 *
 * The example stack (used by JEI/recipe-book) is built lazily on first access so this class
 * is safe to instantiate during recipe parsing even if registries resolve slightly later.
 */
public final class MobJarIngredient extends AbstractIngredient {

    public static final ResourceLocation ID = new ResourceLocation("buildingbridges", "mob_jar");

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SUPP_JAR_ID = new ResourceLocation("supplementaries", "jar");

    private final String mobId;

    MobJarIngredient(String mobId) {
        super(Stream.of(new LazyExampleValue(mobId)));
        this.mobId = mobId;
    }

    @Override
    public boolean test(@Nullable ItemStack input) {
        if (input == null || input.isEmpty()) return false;
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(input.getItem());
        if (itemId == null || !"supplementaries".equals(itemId.getNamespace())) return false;
        CompoundTag tag = input.getTag();
        return tag != null && containsMobId(tag, mobId);
    }

    /** Recursively searches an NBT tree for a string tag named {@code "id"} equal to {@code target}. */
    public static boolean containsMobId(Tag node, String target) {
        if (node instanceof CompoundTag compound) {
            if (target.equals(compound.getString("id"))) return true;
            for (String key : compound.getAllKeys()) {
                if (containsMobId(compound.get(key), target)) return true;
            }
        } else if (node instanceof ListTag list) {
            for (Tag child : list) {
                if (containsMobId(child, target)) return true;
            }
        }
        return false;
    }

    @Override
    public boolean isSimple() { return false; }

    @Override
    public IIngredientSerializer<? extends Ingredient> getSerializer() { return Serializer.INSTANCE; }

    @Override
    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", ID.toString());
        json.addProperty("mob_id", mobId);
        return json;
    }

    private static ItemStack buildExampleStack(String mobId) {
        Item jar = ForgeRegistries.ITEMS.getValue(SUPP_JAR_ID);
        if (jar == null) {
            LOGGER.warn("[BuildingBridges] MobJarIngredient: supplementaries:jar not found while building example stack for mob {}", mobId);
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(jar);

        CompoundTag entityData = new CompoundTag();
        entityData.putString("id", mobId);

        CompoundTag mobHolder = new CompoundTag();
        mobHolder.put("EntityData", entityData);
        mobHolder.putFloat("Scale", 0.5F);

        CompoundTag bet = new CompoundTag();
        bet.put("MobHolder", mobHolder);

        stack.getOrCreateTag().put("BlockEntityTag", bet);
        return stack;
    }

    /** Lazily builds the example stack so construction is safe during early recipe parsing. */
    private static final class LazyExampleValue implements Ingredient.Value {
        private final String mobId;
        private List<ItemStack> cached;

        LazyExampleValue(String mobId) { this.mobId = mobId; }

        @Override
        public Collection<ItemStack> getItems() {
            if (cached == null) {
                ItemStack s = buildExampleStack(mobId);
                cached = s.isEmpty() ? List.of() : List.of(s);
            }
            return cached;
        }

        @Override
        public JsonObject serialize() {
            JsonObject o = new JsonObject();
            o.addProperty("mob_id", mobId);
            return o;
        }
    }

    public static final class Serializer implements IIngredientSerializer<MobJarIngredient> {
        public static final Serializer INSTANCE = new Serializer();

        private Serializer() {}

        @Override
        public MobJarIngredient parse(JsonObject json) {
            String mobId = json.get("mob_id").getAsString();
            LOGGER.debug("[BuildingBridges] MobJarIngredient: loading ingredient for mob {}", mobId);
            return new MobJarIngredient(mobId);
        }

        @Override
        public MobJarIngredient parse(FriendlyByteBuf buffer) {
            return new MobJarIngredient(buffer.readUtf());
        }

        @Override
        public void write(FriendlyByteBuf buffer, MobJarIngredient ingredient) {
            buffer.writeUtf(ingredient.mobId);
        }
    }
}
