package com.temog.notminelegacy.buildingbridges.compat.jade;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.block.CockroachOothecaBlock;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.BearTemper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerCampState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerReserve;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachGapNavigation;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.theme.IThemeHelper;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

import java.util.HashMap;
import java.util.Map;

import net.minecraftforge.fml.ModList;

@WailaPlugin(BuildingBridges.MODID)
public final class BuildingBridgesJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(ContainerCockroachProvider.INSTANCE, BlockEntity.class);
        if (ModList.get().isLoaded("naturalist")) {
            Class<? extends net.minecraft.world.entity.Entity> bearClass = buildingbridges$naturalistBearClass();
            if (bearClass != null) registration.registerEntityDataProvider(BearTemperProvider.INSTANCE, bearClass);
        }
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(ContainerCockroachProvider.INSTANCE, Block.class);
        registration.registerBlockComponent(OothecaProvider.INSTANCE, CockroachOothecaBlock.class);
        registration.registerBlockComponent(TurtleEggProvider.INSTANCE, TurtleEggBlock.class);
        if (ModList.get().isLoaded("naturalist")) {
            Class<? extends net.minecraft.world.entity.Entity> bearClass = buildingbridges$naturalistBearClass();
            if (bearClass != null) registration.registerEntityComponent(BearTemperProvider.INSTANCE, bearClass);
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends net.minecraft.world.entity.Entity> buildingbridges$naturalistBearClass() {
        try {
            return (Class<? extends net.minecraft.world.entity.Entity>)
                    Class.forName("com.starfish_studios.naturalist.common.entity.Bear");
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    private enum ContainerCockroachProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        private static final ResourceLocation UID =
                ResourceLocation.fromNamespaceAndPath(BuildingBridges.MODID, "container_cockroaches");
        private static final String DATA_KEY = "BuildingBridgesContainerCockroaches";

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            BlockPos pos = accessor.getPosition();
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(accessor.getLevel(), pos)) {
                return;
            }

            int count = accessor.getLevel().getEntitiesOfClass(
                    LivingEntity.class,
                    buildingbridges$storageSearchBox(accessor, pos),
                    entity -> entity instanceof CockroachContainerCampState campState
                            && buildingbridges$isCampingInAnyStorageHalf(accessor, pos, campState)
            ).size() + CockroachContainerReserve.count(accessor.getLevel(), pos);
            if (count > 0) {
                data.putInt(DATA_KEY, count);
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(accessor.getLevel(), accessor.getPosition())) {
                return;
            }

            int count = accessor.getServerData().getInt(DATA_KEY);
            if (count <= 0) {
                return;
            }

            IElementHelper elements = tooltip.getElementHelper();
            tooltip.append(0, elements.text(Component.literal(" \uD83E\uDEB3x" + count).withStyle(ChatFormatting.GRAY))
                    .align(IElement.Align.RIGHT)
                    .tag(UID));
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        @Override
        public int getDefaultPriority() {
            return -4500;
        }

        private static AABB buildingbridges$storageSearchBox(BlockAccessor accessor, BlockPos pos) {
            AABB box = new AABB(pos);
            for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(accessor.getLevel(), pos)) {
                box = box.minmax(new AABB(containerPos));
            }
            return box.inflate(0.75D);
        }

        private static boolean buildingbridges$isCampingInAnyStorageHalf(
                BlockAccessor accessor, BlockPos pos, CockroachContainerCampState campState) {
            for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(accessor.getLevel(), pos)) {
                if (campState.buildingbridges$isCampingInContainerAt(containerPos)) {
                    return true;
                }
            }
            return false;
        }
    }

    private enum OothecaProvider implements IBlockComponentProvider {
        INSTANCE;

        private static final ResourceLocation UID =
                ResourceLocation.fromNamespaceAndPath(BuildingBridges.MODID, "cockroach_ootheca_timer");
        private static final HatchDisplayTimers TIMERS = new HatchDisplayTimers();

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockState().getBlock() instanceof CockroachOothecaBlock)) {
                return;
            }

            int hatch = accessor.getBlockState().getValue(CockroachOothecaBlock.HATCH);
            int remainingTicks = TIMERS.remainingTicks(accessor, hatch, CockroachOothecaBlock.BUILDINGBRIDGES_HATCH_TICKS);
            if (remainingTicks > 0) {
                tooltip.add(Component.translatable("jade.buildingbridges.hatching_time",
                        IThemeHelper.get().seconds(remainingTicks)));
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        @Override
        public int getDefaultPriority() {
            return -4500;
        }
    }

    private enum TurtleEggProvider implements IBlockComponentProvider {
        INSTANCE;

        private static final ResourceLocation UID =
                ResourceLocation.fromNamespaceAndPath(BuildingBridges.MODID, "turtle_egg_timer");
        private static final int TURTLE_EGG_HATCH_TICKS = 24000;
        private static final HatchDisplayTimers TIMERS = new HatchDisplayTimers();

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockState().getBlock() instanceof TurtleEggBlock)) {
                return;
            }

            int hatch = accessor.getBlockState().getValue(TurtleEggBlock.HATCH);
            int remainingTicks = TIMERS.remainingTicks(accessor, hatch, TURTLE_EGG_HATCH_TICKS);
            if (remainingTicks > 0) {
                tooltip.add(Component.translatable("jade.buildingbridges.hatching_time",
                        IThemeHelper.get().seconds(remainingTicks)));
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        @Override
        public int getDefaultPriority() {
            return -4500;
        }
    }

    private enum BearTemperProvider implements IEntityComponentProvider, IServerDataProvider<EntityAccessor> {
        INSTANCE;

        private static final ResourceLocation UID =
                ResourceLocation.fromNamespaceAndPath(BuildingBridges.MODID, "bear_temper");

        private static final String KEY_TEMPER   = "BB_JadeTemper";
        private static final String KEY_TAME     = "BB_JadeTame";
        private static final String KEY_LOCKED   = "BB_JadeLocked";
        private static final String KEY_OWNER    = "BB_JadeOwner";

        @Override
        public void appendServerData(CompoundTag data, EntityAccessor accessor) {
            if (!(accessor.getEntity() instanceof AgeableMob bear) || bear.isBaby()) return;
            if (!new ResourceLocation("naturalist", "bear").equals(
                    net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(bear.getType()))) return;
            if (!(bear instanceof
                    com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion tame)) return;
            int temper = tame.buildingbridges$getTemper();
            if (temper <= 0) return;
            data.putInt(KEY_TEMPER, temper);
            data.putBoolean(KEY_TAME,   tame.buildingbridges$isTame());
            data.putBoolean(KEY_LOCKED, tame.buildingbridges$isTemperLocked());
            UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
            if (ownerUUID != null && accessor.getLevel() instanceof ServerLevel sl) {
                Player owner = sl.getPlayerByUUID(ownerUUID);
                if (owner != null) data.putString(KEY_OWNER, owner.getName().getString());
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            if (!data.contains(KEY_TEMPER)) return;

            int temper   = data.getInt(KEY_TEMPER);
            boolean tame    = data.getBoolean(KEY_TAME);
            boolean locked  = data.getBoolean(KEY_LOCKED);

            BearTemper bt = BearTemper.fromValue(temper);
            String label = tame ? bt.tamedLabel() : bt.wildLabel(locked);
            ChatFormatting labelColor = tame ? bt.tamedColor() : bt.wildColor(locked);

            tooltip.add(Component.translatable("jade.buildingbridges.bear_temper")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(label).withStyle(labelColor)));

            if (data.contains(KEY_OWNER)) {
                tooltip.add(Component.translatable("jade.buildingbridges.bear_owner",
                        data.getString(KEY_OWNER))
                    .withStyle(ChatFormatting.GRAY));
            }
        }

        @Override public ResourceLocation getUid() { return UID; }
        @Override public int getDefaultPriority() { return -4500; }
    }

    private static final class HatchDisplayTimers {
        private static final int HATCH_STAGES = 3;
        private static final int MAX_TRACKED_TIMERS = 256;
        private final Map<String, HatchDisplayTimer> timers = new HashMap<>();

        int remainingTicks(BlockAccessor accessor, int hatch, int totalTicks) {
            int stageTicks = totalTicks / HATCH_STAGES;
            int estimatedStageRemaining = Math.max(stageTicks, totalTicks - hatch * stageTicks);
            long gameTime = accessor.getLevel().getGameTime();
            String key = accessor.getLevel().dimension().location() + ":" + accessor.getPosition().asLong();
            HatchDisplayTimer timer = timers.get(key);
            if (timer == null || timer.hatch != hatch || timer.lastSeen + totalTicks < gameTime) {
                timer = new HatchDisplayTimer(hatch, gameTime, gameTime);
                timers.put(key, timer);
                if (timers.size() > MAX_TRACKED_TIMERS) {
                    timers.entrySet().removeIf(entry -> entry.getValue().lastSeen + totalTicks < gameTime);
                }
            } else {
                timer.lastSeen = gameTime;
            }

            int elapsedTicks = (int) Math.max(0L, gameTime - timer.stageStartedAt);
            return Math.max(0, estimatedStageRemaining - elapsedTicks);
        }
    }

    private static final class HatchDisplayTimer {
        private final int hatch;
        private final long stageStartedAt;
        private long lastSeen;

        private HatchDisplayTimer(int hatch, long stageStartedAt, long lastSeen) {
            this.hatch = hatch;
            this.stageStartedAt = stageStartedAt;
            this.lastSeen = lastSeen;
        }
    }
}
