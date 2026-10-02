package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.overdueoverhauls.OverdueScaleView;
import com.temog.notminelegacy.buildingbridges.config.NekomasShellPetsConfig;
import com.temog.notminelegacy.buildingbridges.config.OverdueScaleConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import org.slf4j.Logger;

import java.util.List;
import java.util.UUID;

/**
 * Lets Nekoma's Fixed's Nautilus Shells (regular, zombie, coral) take pets from other mods that the
 * shell itself turns away.
 *
 * <p><b>What the shell accepts today.</b> {@code NautilusBlock.use} stores a mob only if it is
 * leashed to the player, {@code instanceof Animal}, and its live bounding box is under 1 wide and
 * 1.5 tall. A source-level sweep of every mob mod in the pack found that this already takes nearly
 * every small pet (the Alex's Mobs, Naturalist, Twilight Forest, Aether, Critters and Companions
 * and vanilla ones). What it refuses is a short list of pets that fall just outside: tamable
 * mobs a hair too wide (gorilla, tarantula hawk, tortoise), mobs that sit exactly on a strict
 * {@code <} bound (Moobloom at 1.0 wide, shoebill at 1.5 tall) and small friendly mobs that are
 * not {@code Animal} at all. Those go in {@code #buildingbridges:nautilus_shell_pets}.
 *
 * <p><b>Why a Forge event and not a mixin.</b> The shipped Nekoma's Fixed jar is SRG-reobfuscated and
 * deliberately not a compile dependency of this module, so a mixin on its {@code use} override
 * cannot select the vanilla-inherited method name (see {@code NekomasHollowLogContentsDrop}). A
 * {@link PlayerInteractEvent.RightClickBlock} listener needs no NF type at all, and it fires before
 * {@code use}, so it can take the mobs NF would reject and leave everything else untouched.
 *
 * <p><b>How it stays out of NF's way.</b> It acts only on an <i>empty</i> shell, with the player not
 * sneaking, and only when NF's own search (reproduced in {@code nautilusWouldCapture}) would not capture anything itself. In
 * every other case it does nothing and NF's {@code use} runs unmodified -- including release,
 * which already works for any entity type, since it re-spawns the stored NBT through
 * {@code EntityType.loadEntityRecursive}.
 *
 * <p><b>How it stores.</b> NF keeps the guest as a list under the block entity's {@code "animal"}
 * key, each entry {@code {entity_data: <entity NBT>, tick_entered_hive: <long>}}, with the entity
 * NBT written by {@code saveWithoutId} plus an explicit {@code "id"} and pruned of
 * {@link #IRRELEVANT_NBT_KEYS}. This writes that exact shape and hands it to the block entity
 * through the vanilla {@code BlockEntity#load}, then reads it back to confirm the shell really took
 * it before the mob is removed -- if NF's format ever changes, the capture fails closed (the mob
 * stays where it is) rather than deleting a pet. NF's own on-disk format is therefore the contract:
 * the literals below are duplicated from NF on purpose (same call as the Quark donkey-chest key in
 * Overdue Overhauls / BB), and shell items and placed shells round-trip them through NF's own code.
 */
public final class NekomasNautilusShellPets {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** {@code NautilusBlock}'s exact class name; matched by string so no NF type is ever loaded. */
    private static final String NAUTILUS_BLOCK_CLASS =
            "net.greenjab.nekomasfixed.registry.block.NautilusBlock";

    private static final TagKey<EntityType<?>> SHELL_PETS_TAG = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation("buildingbridges", "nautilus_shell_pets"));

    // Copy of NF's AnimalComponent.IRRELEVANT_ANIMAL_NBT_KEYS. Must stay in step with it: a key
    // missing here means a stale position/UUID/leash survives into the stored guest.
    private static final String[] IRRELEVANT_NBT_KEYS = {
            "Air", "ArmorDropChances", "HandDropChances", "Brain", "CanPickUpLoot", "DeathTime",
            "FallDistance", "FallFlying", "Fire", "HurtByTimestamp", "HurtTime", "LeftHanded", "Motion",
            "NoGravity", "OnGround", "PortalCooldown", "Pos", "Rotation",
            "SleepingX", "SleepingY", "SleepingZ", "CannotEnterHiveTicks", "HivePos", "Passengers",
            "Leash", "UUID"
    };

    private static final String ANIMAL_KEY = "animal";
    private static final String ENTITY_DATA_KEY = "entity_data";
    private static final String TICK_ENTERED_KEY = "tick_entered_hive";

    /** BB's own pickup radius: a tag-listed pet must be within 4 blocks of the shell. */
    private static final double MAX_PET_DISTANCE_SQR = 16.0D;

    private NekomasNautilusShellPets() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NekomasNautilusShellPets.class);
    }

    // LOWEST (not HIGH): capture is irreversible, so every claim/protection handler must have had its
    // chance to deny the click first. receiveCanceled stays false, so a denied click never reaches us.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (level.isClientSide() || event.getUseBlock() == Event.Result.DENY) {
            return;
        }
        if (!NekomasShellPetsConfig.ENABLE.get()) {
            return;
        }

        Player player = event.getEntity();
        if (player.isSecondaryUseActive() || player.isSpectator()) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!NAUTILUS_BLOCK_CLASS.equals(state.getBlock().getClass().getName())
                || !state.hasProperty(BlockStateProperties.OCCUPIED)
                || state.getValue(BlockStateProperties.OCCUPIED)) {
            return;
        }

        BlockEntity shell = level.getBlockEntity(pos);
        if (shell == null || hasGuest(shell)) {
            return;
        }

        // With Overdue Overhauls loaded, "size" means how big the mob LOOKS (its hitbox times the
        // render/hitbox ratio), not its raw hitbox, which is all Nekoma's Fixed can see.
        boolean visualSize = OverdueScaleConfig.SHELL_USE_SCALE.get() && OverdueScaleView.overdueLoaded();

        Mob nautilusPick = nautilusPick(level, player, Vec3.atCenterOf(pos));
        boolean nautilusRefused = nautilusPick != null && visualSize && !visuallyFits(nautilusPick);
        if (nautilusPick != null && !nautilusRefused) {
            return; // NF will take something itself; leave the click to it
        }

        Mob pet = findPet(level, player, pos, visualSize);
        if (pet == null || !capture(level, pos, state, shell, pet)) {
            if (nautilusRefused) {
                // NF would store a mob that looks too big, and there is nothing else to store: stop it
                // (also when a replacement capture failed, or NF would still take the oversized one)
                player.displayClientMessage(Component.translatable(
                        "message.buildingbridges.nautilus_shell.too_big", nautilusPick.getDisplayName()), true);
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            }
            return;
        }

        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /**
     * Reproduces NautilusBlock.use's two-stage search with vanilla types: an alive, leashable mob within
     * squared distance 10 of the shell triggers it, then any Animal leashed to the player within a 32-block
     * box around that trigger that passes NF's size test is taken. Returns the mob NF would capture, or
     * null when NF would capture nothing.
     */
    private static Mob nautilusPick(Level level, Player player, Vec3 center) {
        for (Entity entity : level.getEntities(player, player.getBoundingBox().inflate(10.0D))) {
            if (entity instanceof Mob trigger && trigger.canBeLeashed(player) && trigger.isAlive()
                    && trigger.distanceToSqr(center) < 10.0D) {
                AABB area = AABB.ofSize(trigger.getBoundingBox().getCenter(), 32.0D, 32.0D, 32.0D);
                for (Mob held : level.getEntitiesOfClass(Mob.class, area, other -> other.getLeashHolder() == player)) {
                    if (nautilusWouldTake(held)) {
                        return held;
                    }
                }
            }
        }
        return null;
    }

    /**
     * The one mob this click should store, or null. Independent of NF's own search. A mob qualifies if its
     * type is in the tag, or (visual-size mode only) it is an Animal whose raw hitbox NF refuses but that
     * LOOKS small enough -- a render-shrunk animal.
     */
    private static Mob findPet(Level level, Player player, BlockPos pos, boolean visualSize) {
        Vec3 center = Vec3.atCenterOf(pos);
        List<Mob> leashed = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(10.0D),
                mob -> mob.isAlive() && mob.getLeashHolder() == player
                        && mob.distanceToSqr(center) <= MAX_PET_DISTANCE_SQR);
        for (Mob mob : leashed) {
            if (!ownerAllows(mob, player)) {
                continue;
            }
            if (isShellPet(mob, visualSize)
                    || (visualSize && mob instanceof Animal && !nautilusWouldTake(mob) && visuallyFits(mob))) {
                return mob;
            }
        }
        return null;
    }

    /** NF's own acceptance test, minus the leash (already checked): Animal, width < 1, height < 1.5. */
    private static boolean nautilusWouldTake(Mob mob) {
        return mob instanceof Animal
                && mob.getBoundingBox().getXsize() < 1.0D
                && mob.getBoundingBox().getYsize() < 1.5D;
    }

    /** NF's size limits applied to how big the mob looks rather than to its raw hitbox. */
    private static boolean visuallyFits(Mob mob) {
        return OverdueScaleView.visualWidth(mob) < 1.0D && OverdueScaleView.visualHeight(mob) < 1.5D;
    }

    private static boolean isShellPet(Mob mob, boolean visualSize) {
        if (!mob.getType().is(SHELL_PETS_TAG)) {
            return false;
        }
        double width = visualSize ? OverdueScaleView.visualWidth(mob) : mob.getBbWidth();
        double height = visualSize ? OverdueScaleView.visualHeight(mob) : mob.getBbHeight();
        return width <= NekomasShellPetsConfig.MAX_WIDTH.get() && height <= NekomasShellPetsConfig.MAX_HEIGHT.get();
    }

    private static boolean ownerAllows(Mob mob, Player player) {
        if (NekomasShellPetsConfig.OWNER_ONLY.get() && mob instanceof OwnableEntity ownable) {
            UUID owner = ownable.getOwnerUUID();
            return owner == null || owner.equals(player.getUUID());
        }
        return true;
    }

    private static boolean hasGuest(BlockEntity shell) {
        return !shell.saveWithoutMetadata().getList(ANIMAL_KEY, Tag.TAG_COMPOUND).isEmpty();
    }

    private static boolean capture(Level level, BlockPos pos, BlockState state, BlockEntity shell, Mob pet) {
        // Same preparation NautilusBlockEntity#tryEnterNautilus does. stopRiding matters beyond tidiness:
        // Entity#save writes nothing for a riding entity, and an Aether Aerbunny clears the player's
        // "mounted bunny" capability from its own stopRiding.
        pet.stopRiding();
        pet.ejectPassengers();
        if (NekomasShellPetsConfig.CALM_ON_CAPTURE.get()) {
            if (pet instanceof NeutralMob neutral) {
                neutral.stopBeingAngry();
            }
            pet.setTarget(null);
            pet.setLastHurtByMob(null);
        }

        CompoundTag data = pet.saveWithoutId(new CompoundTag());
        for (String key : IRRELEVANT_NBT_KEYS) {
            data.remove(key);
        }
        data.putString("id", EntityType.getKey(pet.getType()).toString());

        CompoundTag entry = new CompoundTag();
        entry.put(ENTITY_DATA_KEY, data);
        entry.putLong(TICK_ENTERED_KEY, level.getGameTime());
        ListTag list = new ListTag();
        list.add(entry);

        CompoundTag shellTag = shell.saveWithoutMetadata();
        shellTag.put(ANIMAL_KEY, list);
        shell.load(shellTag);

        // fail closed: only remove the pet once the shell demonstrably holds it
        if (!hasGuest(shell)) {
            LOGGER.error("[buildingbridges] Nautilus Shell at {} did not accept {} -- left it in the world",
                    pos, EntityType.getKey(pet.getType()));
            return false;
        }

        pet.dropLeash(true, true);
        shell.setChanged();
        level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.OCCUPIED, true));
        level.playSound(null, pos, SoundEvents.BEEHIVE_ENTER, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(pet, state));
        pet.discard();
        return true;
    }
}
