package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** LIST option: an "Edit list (N)" button that opens {@link ListEditorScreen}; read-only rows open it in view mode. */
public class ListOptionEntry extends OptionEntry {
    private static final int PREVIEW = 10;

    private final Button button;

    public ListOptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        this.button = Button.builder(Component.empty(), b -> this.open()).bounds(0, 0, 100, WIDGET_H).build();
        this.refresh();
    }

    private void open() {
        this.screen.openListEditor(this.node, this.editable);
    }

    static List<String> asList(@Nullable Object v) {
        if (!(v instanceof List<?> l)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(l.size());
        for (Object o : l) {
            out.add(o == null ? "" : String.valueOf(o));
        }
        return out;
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
        int n = asList(v).size();
        Component msg = v == null
                ? BridgeSettingsScreen.tr("list_unknown", "List (unknown)")
                : this.editable
                ? BridgeSettingsScreen.tr("edit_list", "Edit list (%s)", n)
                : BridgeSettingsScreen.tr("view_list", "View list (%s)", n);
        this.button.setMessage(msg);
        this.button.active = v != null;
    }

    @Override
    protected List<AbstractWidget> widgets() {
        return List.of(this.button);
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
        this.button.setX(x);
        this.button.setY(y);
        this.button.setWidth(w);
    }

    @Override
    @Nullable
    protected List<Component> widgetTooltip() {
        List<String> items = asList(this.value());
        List<Component> out = new ArrayList<>();
        if (items.isEmpty()) {
            out.add(BridgeSettingsScreen.tr("list_empty", "(empty list)").copy().withStyle(ChatFormatting.GRAY));
            return out;
        }
        int shown = Math.min(PREVIEW, items.size());
        for (int i = 0; i < shown; i++) {
            String s = items.get(i);
            out.add(Component.literal("- " + ConfigUiTheme.ellipsize(font(), s.isEmpty() ? "\"\"" : s, 260)));
        }
        if (items.size() > shown) {
            out.add(BridgeSettingsScreen.tr("more", "+%s more", items.size() - shown).copy().withStyle(ChatFormatting.GRAY));
        }
        return out;
    }
}
