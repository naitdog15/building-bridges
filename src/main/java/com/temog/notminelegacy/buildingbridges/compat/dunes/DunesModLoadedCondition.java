package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.Serializer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * buildingbridges:mod_loaded. Passes only when the named mod is loaded. JSON: {"condition":
 * "buildingbridges:mod_loaded", "modid": "vanillabackport"}. Used to guard compat loot entries.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DunesModLoadedCondition implements LootItemCondition {
    public static final LootItemConditionType TYPE = new LootItemConditionType(new ModLoadedSerializer());

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        event.register(Registries.LOOT_CONDITION_TYPE, helper ->
                helper.register(new ResourceLocation(BuildingBridges.MODID, "mod_loaded"), TYPE));
    }

    private final String modid;

    public DunesModLoadedCondition(String modid) {
        this.modid = modid;
    }

    @Override
    public LootItemConditionType getType() {
        return TYPE;
    }

    @Override
    public boolean test(LootContext context) {
        return ModList.get() != null && ModList.get().isLoaded(modid);
    }

    private static final class ModLoadedSerializer implements Serializer<DunesModLoadedCondition> {
        @Override
        public void serialize(JsonObject json, DunesModLoadedCondition value, JsonSerializationContext ctx) {
            json.addProperty("modid", value.modid);
        }

        @Override
        public DunesModLoadedCondition deserialize(JsonObject json, JsonDeserializationContext ctx) {
            return new DunesModLoadedCondition(GsonHelper.getAsString(json, "modid"));
        }
    }
}
