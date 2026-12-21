package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;

/**
 * Scrolling list of the per-bridge settings screen. Row height is fixed per instance (24 wide, 36 stacked),
 * so the screen recreates this widget in every {@code init()} and restores scroll and focus by entry identity.
 */
public class SettingsListWidget extends ContainerObjectSelectionList<SettingsListWidget.Entry> {
    private final int rowWidth;

    public SettingsListWidget(Minecraft mc, int screenWidth, int screenHeight, int top, int bottom, int itemHeight,
                              int rowWidth) {
        super(mc, screenWidth, screenHeight, top, bottom, itemHeight);
        this.rowWidth = Math.max(40, rowWidth);
    }

    @Override
    public int getRowWidth() {
        return this.rowWidth;
    }

    @Override
    protected int getScrollbarPosition() {
        return this.getRowRight() + 2;
    }

    public int itemHeight() {
        return this.itemHeight;
    }

    public void setEntries(List<Entry> entries) {
        this.replaceEntries(entries == null ? List.of() : entries);
    }

    public List<Entry> entries() {
        return new ArrayList<>(this.children());
    }

    @Nullable
    public Entry findByIdentity(Object identity) {
        if (identity == null) {
            return null;
        }
        for (Entry e : this.children()) {
            if (identity.equals(e.identity())) {
                return e;
            }
        }
        return null;
    }

    /** Scrolls so that the entry sits roughly in the middle of the list. */
    public void scrollToEntry(Entry e) {
        if (e != null && this.children().contains(e)) {
            this.centerScrollOn(e);
        }
    }

    /** Gives keyboard/mouse focus to the entry and, if possible, to its child at {@code childIndex}. */
    public void focusEntry(Entry e, int childIndex) {
        if (e == null || !this.children().contains(e)) {
            return;
        }
        this.setFocused(e);
        List<? extends GuiEventListener> kids = e.children();
        if (!kids.isEmpty()) {
            int i = Math.max(0, Math.min(childIndex, kids.size() - 1));
            e.setFocused(kids.get(i));
        }
    }

    /** Index of the entry's focused child, or 0. */
    public static int focusedChildIndex(Entry e) {
        if (e == null || e.getFocused() == null) {
            return 0;
        }
        int i = e.children().indexOf(e.getFocused());
        return Math.max(0, i);
    }

    public boolean isInListArea(double mouseX, double mouseY) {
        return mouseY >= this.y0 && mouseY <= this.y1 && mouseX >= this.x0 && mouseX <= this.x1;
    }

    /** Base type of every row in the settings list. */
    public abstract static class Entry extends ContainerObjectSelectionList.Entry<Entry> {
        /** Stable identity (KeyRef, or a string tag) used to restore focus and scroll across rebuilds. */
        public abstract Object identity();

        /** Pull the current draft value into the row's widgets without firing callbacks. */
        public void refresh() {
        }

        /** Called on every mouse release anywhere on the screen (slider drags may end outside the slider). */
        public void onMouseReleasedAnywhere() {
        }

        /** Called once per client tick while the screen is shown. */
        public void tick() {
        }
    }
}
