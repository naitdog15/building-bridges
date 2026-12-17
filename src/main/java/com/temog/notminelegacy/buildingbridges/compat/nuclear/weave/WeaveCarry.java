package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The stacks a player holds that Create Nuclear's carried-item count does not see: the input grid of the player's own
 * 2x2 crafting, the input grid of an open crafting table, and the stack on the cursor. Each stack is counted once;
 * the result slot, other containers and armour are not counted. Create Nuclear counts the main inventory and the
 * offhand itself, and moving a stack between the grid and the inventory (shift-click) is one atomic change, so no
 * stack is ever in both places.
 */
public final class WeaveCarry {
    private WeaveCarry() {}

    public static List<ItemStack> extraStacks(Player player) {
        List<ItemStack> out = new ArrayList<>(4);
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null) {
            return out;
        }
        if (menu instanceof InventoryMenu || menu instanceof CraftingMenu) {
            for (Slot slot : menu.slots) {
                if (slot.container instanceof CraftingContainer && slot.hasItem()) {
                    out.add(slot.getItem());
                }
            }
        }
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty()) {
            out.add(carried);
        }
        return out;
    }
}
