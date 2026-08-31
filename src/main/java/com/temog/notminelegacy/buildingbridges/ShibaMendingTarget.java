package com.temog.notminelegacy.buildingbridges;

import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/**
 * One stack participating in {@link ShibaMendingFallbackHandler}'s even-split Mending pass,
 * together with the owner-specific work that must happen after its durability changes.
 *
 * <p>This is Building Bridges' OWN target abstraction. It is deliberately NOT a reuse, subtype,
 * or re-export of {@code overdueoverhauls.enchant.MendingTarget} -- {@link
 * ShibaMendingFallbackHandler} runs only when Overdue Overhauls is ABSENT, so it (and everything
 * it touches, including this record) must never import anything from the {@code overdueoverhauls}
 * package. A single such import would classload OO the moment this class is touched regardless
 * of whether OO is actually installed, which is exactly the hard dependency the OO-absent branch
 * exists to avoid (see CLAUDE.md's "Inter-module dependency rule"). This record mirrors OO's
 * {@code MendingTarget} shape purely by convention -- for anyone comparing the two algorithms
 * side by side -- never by inheritance or shared code. Do NOT "de-duplicate" the two records or
 * their owning classes; that is precisely how the hard dependency would sneak back in.
 *
 * <p>The callback exists because {@code ShibaWolfArmorHandler} keeps synced crack-level render
 * state (via {@code ShibaArmorMixin}) that vanilla does not broadcast on its own for a
 * durability-only change; a plain player-slot target has no such secondary state and uses the
 * no-op callback from {@link #of(ItemStack)}.
 */
record ShibaMendingTarget(ItemStack stack, DamageChangeCallback afterRepair) {

    private static final DamageChangeCallback NO_OP = (oldDamage, newDamage) -> {};

    ShibaMendingTarget {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(afterRepair, "afterRepair");
    }

    /** Creates a target whose owner has no secondary repair state to synchronize. */
    static ShibaMendingTarget of(ItemStack stack) {
        return new ShibaMendingTarget(stack, NO_OP);
    }

    @FunctionalInterface
    interface DamageChangeCallback {
        void afterRepair(int oldDamage, int newDamage);
    }
}
