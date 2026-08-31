package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Shared helpers for the unified "mob in a jar" interaction logic (place / release / break / catch).
 * Used by the bee, silverfish, endermite and firefly jar event handlers so all jars behave the same.
 */
public final class JarSupport {
    public static final ResourceLocation SUPPLEMENTARIES_JAR_ID = new ResourceLocation("supplementaries", "jar");
    public static final ResourceLocation QUARK_CLEAR_SHARD_ID = new ResourceLocation("quark", "clear_shard");

    public static final String MOB_TYPE_TAG = "BuildingBridgesMobType";
    public static final String BEE_TYPE = "bee";
    public static final String SILVERFISH_TYPE = "silverfish";
    public static final String ENDERMITE_TYPE = "endermite";

    private static Item supplementariesJar;
    private static Item quarkClearShard;

    private JarSupport() {}

    public static Item supplementariesJar() {
        if (supplementariesJar == null) {
            supplementariesJar = ForgeRegistries.ITEMS.getValue(SUPPLEMENTARIES_JAR_ID);
        }
        return supplementariesJar;
    }

    private static Item quarkClearShard() {
        if (quarkClearShard == null) {
            quarkClearShard = ForgeRegistries.ITEMS.getValue(QUARK_CLEAR_SHARD_ID);
        }
        return quarkClearShard;
    }

    /** True when the player's breaking tool carries Silk Touch. */
    public static boolean hasSilkTouch(Player player) {
        return EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, player.getMainHandItem()) > 0;
    }

    /** Quark drops glass shards when glass is broken without Silk Touch; mirror that for jars. */
    public static void dropGlassShards(ServerLevel level, BlockPos pos) {
        if (!FireflyBridgeCompat.isQuarkLoaded()) {
            return;
        }
        Item shard = quarkClearShard();
        if (shard == null) {
            return;
        }
        int count = 2 + level.random.nextInt(3); // 2-4
        Block.popResource(level, pos, new ItemStack(shard, count));
    }

    /** Supplementaries-style placement target: the clicked block if replaceable, else the adjacent face. */
    public static BlockPos resolvePlacePos(Level level, BlockPos clicked, Direction face) {
        BlockState state = level.getBlockState(clicked);
        return state.getCollisionShape(level, clicked).isEmpty() ? clicked : clicked.relative(face);
    }

    /** Replace the consumed filled jar/bottle in hand with an empty Supplementaries jar (survival only). */
    public static void swapHeldForEmptyJar(Player player, InteractionHand hand, ItemStack held) {
        if (player.getAbilities().instabuild) {
            return;
        }
        Item supp = supplementariesJar();
        if (supp == null) {
            return;
        }
        ItemStack emptyJar = new ItemStack(supp);
        if (held.getCount() == 1) {
            player.setItemInHand(hand, emptyJar);
        } else {
            held.shrink(1);
            if (!player.getInventory().add(emptyJar)) {
                player.drop(emptyJar, false);
            }
        }
    }

    /** Recreate and spawn an entity from saved jar/bottle NBT. */
    public static Entity releaseFromTag(ServerLevel level, EntityType<?> type, CompoundTag savedTag,
                                        String uuidKey, Vec3 pos, float yaw) {
        Entity entity = type.create(level);
        if (entity == null) {
            return null;
        }
        CompoundTag tag = savedTag.copy();
        if (uuidKey != null && tag.hasUUID(uuidKey)) {
            tag.putUUID("UUID", tag.getUUID(uuidKey));
        }
        entity.load(tag);
        entity.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        if (!level.addFreshEntity(entity)) {
            return null;
        }
        return entity;
    }

    /** Where a mob released from a held jar should appear: at the looked-at block face, else in front of the player. */
    public static Vec3 releasePos(Player player, BlockHitResult hit) {
        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos adjacent = hit.getBlockPos().relative(hit.getDirection());
            return Vec3.atBottomCenterOf(adjacent).add(0.0D, 0.15D, 0.0D);
        }
        return player.getEyePosition().add(player.getLookAngle().scale(1.5D));
    }
}
