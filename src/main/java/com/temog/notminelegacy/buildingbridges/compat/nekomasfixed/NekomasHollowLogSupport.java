package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/**
 * Reads Nekoma's Fixed hollow-log blockstate properties BY NAME, off the block's own
 * {@code StateDefinition} -- never by importing {@code
 * net.greenjab.nekomasfixed.registry.block.HollowLogBlock} or any of its static {@code Property}
 * constants. This is what lets {@code NekomasHollowLogCrawlMixin} and {@code
 * NekomasHollowLogLadderMixin} (and this module's {@code build.gradle}) stay completely free of a
 * nekomasfixed compile dependency -- a {@code getStateDefinition().getProperty(name)} lookup
 * costs one map hit and saves having to remap NF's shadow jar. Safe to classload unconditionally
 * -- imports only vanilla types and {@link NekomasQuarkConfig}.
 *
 * <p>Property names verified against NF source ({@code HollowLogBlock.java}): {@code AXIS =
 * BlockStateProperties.AXIS} ("axis"), {@code SOLID_INSIDE = BooleanProperty.create("filled")},
 * {@code WATERLOGGED = BlockStateProperties.WATERLOGGED} ("waterlogged"). All twelve NF hollow
 * logs are constructed from this one block class, so this helper covers the whole set.
 */
public final class NekomasHollowLogSupport {

    private static final String AXIS_PROPERTY = "axis";
    private static final String FILLED_PROPERTY = "filled";
    private static final String WATERLOGGED_PROPERTY = "waterlogged";

    private NekomasHollowLogSupport() {}

    /**
     * Mirrors Quark's own {@code HollowPillarBlock.canCrawl} ({@code state.getValue(AXIS) ==
     * direction.getAxis()}), additionally refused when the log reports itself waterlogged (no
     * swimming-pose crawl into a water column) or filled (a belt-and-braces guard against a future
     * NF change -- on today's NF this branch can never actually fire, since {@code
     * HollowLogBlock.use} only ever sets {@code filled} on the {@code AXIS == Y} write path, and
     * Quark never calls this with a Y-axis travel direction; kept anyway because it costs one
     * property read and does NOT require reaching into {@code HollowLogBlockEntity}, which would
     * mean importing an NF type).
     *
     * <p>Reads {@link NekomasQuarkConfig#ENABLE_CRAWL} fresh on every call -- never cached, since
     * config values can change on a reload. Conservative on any lookup miss (missing property,
     * unexpected property type): returns {@code false} rather than guessing, since a false
     * negative here only means "not crawlable", never a crash.
     */
    public static boolean canCrawl(BlockState state, Direction direction) {
        if (!NekomasQuarkConfig.ENABLE_CRAWL.get()) {
            return false;
        }

        Direction.Axis axis = buildingbridges$readEnumValue(state, AXIS_PROPERTY, Direction.Axis.class);
        if (axis == null || axis != direction.getAxis()) {
            return false;
        }

        if (Boolean.TRUE.equals(buildingbridges$readBooleanValue(state, WATERLOGGED_PROPERTY))) {
            return false;
        }

        return !Boolean.TRUE.equals(buildingbridges$readBooleanValue(state, FILLED_PROPERTY));
    }

    /**
     * The predicate behind {@code NekomasHollowLogLadderMixin}'s {@code isLadder} override.
     * Replicates Quark's own {@code HollowPillarBlock.isLadderZeta} bytecode-for-bytecode -- true
     * only on a vertical log ({@code axis == Y}) whose bore the entity's eye position is actually
     * inside, i.e. within the 2px-thick bark on every side: {@code eye.x/z} strictly between
     * {@code pos + 0.125} and {@code pos + 0.875} on both horizontal axes. Quark's own vertical
     * hollow logs use exactly this margin (their bark is the same 2px), so climbing NF's logs
     * feels identical.
     *
     * <p>One addition beyond Quark's version: refused when {@code filled} is {@code true}, since
     * unlike {@link #canCrawl}'s guard on the same property (which can never actually fire --
     * Quark never calls it with a Y-axis travel direction) this one is genuinely reachable. NF's {@code
     * HollowLogBlock.use} sets {@code filled} only on the {@code AXIS == Y} write path -- storing a
     * full-cube block in a vertical log seals the bore -- so a filled vertical log correctly stops
     * being a ladder the instant something is stuffed inside it.
     *
     * <p>Reads {@link NekomasQuarkConfig#ENABLE_VERTICAL_LADDER_CLIMB} fresh on every call, never
     * cached. Conservative on any lookup miss, same as {@link #canCrawl}: a missing or
     * unexpected-type {@code axis}/{@code filled} property means "not a ladder", never a crash.
     * Vanilla only ever asks through {@code LivingEntity.onClimbable()}, which always has an
     * entity, but {@code isLadder} is public API any mod may call -- so a null entity is answered
     * with "not a ladder" instead of dereferenced.
     */
    public static boolean canClimb(BlockState state, BlockPos pos, LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (!NekomasQuarkConfig.ENABLE_VERTICAL_LADDER_CLIMB.get()) {
            return false;
        }

        Direction.Axis axis = buildingbridges$readEnumValue(state, AXIS_PROPERTY, Direction.Axis.class);
        if (axis != Direction.Axis.Y) {
            return false;
        }

        if (Boolean.TRUE.equals(buildingbridges$readBooleanValue(state, FILLED_PROPERTY))) {
            return false;
        }

        Vec3 eye = entity.getEyePosition();
        return eye.x > pos.getX() + 0.125D && eye.z > pos.getZ() + 0.125D
                && eye.x < pos.getX() + 0.875D && eye.z < pos.getZ() + 0.875D;
    }

    /**
     * Unchecked generic bridge for reading a {@link Property}'s value off a {@link BlockState}
     * when only the erased {@code Property<?>} is known at the call site (i.e. it was resolved by
     * name rather than by a typed constant). Safe under erasure: the returned object is always
     * whatever value is actually stored for that exact property instance.
     */
    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> T buildingbridges$readValue(BlockState state, Property<?> property) {
        return state.getValue((Property<T>) property);
    }

    private static Boolean buildingbridges$readBooleanValue(BlockState state, String propertyName) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(propertyName);
        if (!(property instanceof BooleanProperty)) {
            return null;
        }
        Comparable<?> value = buildingbridges$readValue(state, property);
        return value instanceof Boolean bool ? bool : null;
    }

    private static <E extends Enum<E>> E buildingbridges$readEnumValue(BlockState state, String propertyName, Class<E> enumType) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(propertyName);
        if (property == null) {
            return null;
        }
        Comparable<?> value = buildingbridges$readValue(state, property);
        return enumType.isInstance(value) ? enumType.cast(value) : null;
    }
}
