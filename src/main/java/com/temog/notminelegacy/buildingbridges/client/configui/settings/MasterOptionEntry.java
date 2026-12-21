package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ToggleSwitchButton;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeSwitch;
import com.temog.notminelegacy.buildingbridges.configui.model.LastingEffect;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterKey;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterMode;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterState;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterView;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/**
 * Master switch row at the top of the settings list. It edits the draft (not immediate, unlike the list screen):
 * a SINGLE_KEY master flips one key, an ALL_OF master is a preset that writes every listed key. A NONE master
 * shows "Always on" with the catalog's reason and has no widget.
 */
public class MasterOptionEntry extends SettingsListWidget.Entry {
    public static final String IDENTITY = "master";

    private final BridgeSettingsScreen screen;
    private final BridgeDef bridge;
    private final MasterSpec spec;
    private final boolean toggleable;
    private final boolean editable;
    @Nullable
    private final ToggleSwitchButton toggle;
    @Nullable
    private final OptionEntry.Narration narration;
    private final Component label;

    private int labelY;
    private int widgetX;
    private int widgetY;
    private int widgetW;
    private int labelX;
    private int labelW;

    public MasterOptionEntry(BridgeSettingsScreen screen) {
        this.screen = screen;
        this.bridge = screen.bridge();
        this.spec = this.bridge.master();
        this.toggleable = BridgeSwitch.canToggle(this.bridge);
        this.editable = this.toggleable && screen.isMasterEditable();
        this.label = this.toggleable
                ? BridgeSettingsScreen.tr("master", "Bridge enabled")
                : BridgeSettingsScreen.tr("master_none", "Bridge");
        if (this.toggleable) {
            this.toggle = new ToggleSwitchButton(0, 0, BoolOptionEntry.SWITCH_W, BoolOptionEntry.SWITCH_H,
                    this.state() == MasterState.ON, ignored -> this.onToggle());
            this.toggle.setLabel(this.label);
            this.narration = new OptionEntry.Narration(this.toggle, () -> this.label);
        } else {
            this.toggle = null;
            this.narration = null;
        }
        this.refresh();
    }

    private MasterState state() {
        try {
            MasterState s = BridgeSwitch.state(this.bridge, k -> this.screen.draft().get(k));
            return s == null ? MasterState.UNAVAILABLE : s;
        } catch (RuntimeException e) {
            return MasterState.UNAVAILABLE;
        }
    }

    private void onToggle() {
        MasterState st = this.state();
        if (!this.editable || this.spec == null || st == MasterState.UNAVAILABLE || st == MasterState.NONE) {
            this.refresh();
            return;
        }
        boolean target = st != MasterState.ON;
        for (MasterKey mk : this.spec.keys()) {
            this.screen.draft().set(mk.key(), target ? mk.onValue() : mk.offValue());
        }
        this.screen.onValueChanged(null);
    }

    @Override
    public Object identity() {
        return IDENTITY;
    }

    @Override
    public void refresh() {
        if (this.toggle == null) {
            return;
        }
        MasterState st = this.state();
        this.toggle.setValue(st == MasterState.ON);
        this.toggle.setMixed(st == MasterState.MIXED);
        this.toggle.active = this.editable && st != MasterState.UNAVAILABLE && st != MasterState.NONE;
    }

    private boolean isDirty() {
        if (this.spec == null) {
            return false;
        }
        for (MasterKey mk : this.spec.keys()) {
            if (this.screen.draft().isDirty(mk.key())) {
                return true;
            }
        }
        return false;
    }

    private Component stateWord() {
        if (!this.toggleable) {
            return BridgeSettingsScreen.tr("always_on", "Always on");
        }
        return switch (this.state()) {
            case ON -> BridgeSettingsScreen.tr("on", "On");
            case OFF -> this.bridge.lastingEffects().isEmpty()
                    ? BridgeSettingsScreen.tr("off", "Off")
                    : BridgeSettingsScreen.tr("off_lasting", "Off (some effects remain)");
            case MIXED -> BridgeSettingsScreen.tr("mixed", "Mixed");
            default -> BridgeSettingsScreen.tr("unknown", "Unknown");
        };
    }

    @Override
    public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                       boolean hovered, float partialTick) {
        Font font = Minecraft.getInstance().font;
        boolean stacked = this.screen.isStacked();
        if (!stacked) {
            int lw = ConfigUiTheme.labelWidth(width);
            this.labelX = left;
            this.labelW = lw;
            this.labelY = top + (Math.max(height, OptionEntry.WIDGET_H) - 8) / 2;
            this.widgetX = left + lw + ConfigUiTheme.GAP;
            this.widgetY = top;
        } else {
            this.labelX = left;
            this.labelW = width;
            this.labelY = top + 1;
            this.widgetX = left;
            this.widgetY = top + 11;
        }
        this.widgetW = width - (this.widgetX - left);

        g.fill(left - 2, top - 2, left + width + 2, top + height + 2, 0x30FFFFFF);
        if (this.isDirty()) {
            g.drawString(font, "*", this.labelX, this.labelY, ConfigUiTheme.COLOR_WARN, false);
        }
        String text = ConfigUiTheme.ellipsize(font, this.label.getString(), this.labelW - 7);
        g.drawString(font, Component.literal(text).withStyle(ChatFormatting.BOLD), this.labelX + 7, this.labelY,
                ConfigUiTheme.COLOR_TEXT, false);

        int x = this.widgetX;
        if (this.toggle != null) {
            this.toggle.setX(x);
            this.toggle.setY(this.widgetY + (OptionEntry.WIDGET_H - BoolOptionEntry.SWITCH_H) / 2);
            this.toggle.render(g, mouseX, mouseY, partialTick);
            x += BoolOptionEntry.SWITCH_W + ConfigUiTheme.GAP;
        }
        int textY = this.widgetY + (OptionEntry.WIDGET_H - 8) / 2;
        int right = left + width;
        MasterState st = this.state();
        int color = !this.toggleable ? ConfigUiTheme.COLOR_ON
                : st == MasterState.ON ? ConfigUiTheme.COLOR_ON
                : st == MasterState.MIXED ? ConfigUiTheme.COLOR_MIXED
                : st == MasterState.OFF ? ConfigUiTheme.COLOR_DIM : ConfigUiTheme.COLOR_WARN;
        String word = ConfigUiTheme.ellipsize(font, this.stateWord().getString(), Math.max(0, right - x));
        g.drawString(font, word, x, textY, color, false);
        x += font.width(word) + ConfigUiTheme.GAP * 2;
        Component extra = this.extraBadge();
        if (extra != null && right - x > 20) {
            g.drawString(font, ConfigUiTheme.ellipsize(font, extra.getString(), right - x), x, textY, ConfigUiTheme.COLOR_DIM, false);
        }

        if (hovered && this.screen.isInList(mouseX, mouseY)) {
            this.screen.offerTooltip(this.tooltip());
        }
    }

    /** Committed-state note from the session ("Active until a restart"), else "Preset" for ALL_OF masters. */
    @Nullable
    private Component extraBadge() {
        try {
            MasterView view = this.screen.session().master(this.bridge);
            Component c = view == null ? null : ConfigUiText.masterBadge(view);
            if (c != null) {
                return c;
            }
        } catch (RuntimeException ignored) {
            // the badge is optional decoration
        }
        if (this.spec != null && this.spec.mode() == MasterMode.ALL_OF) {
            return BridgeSettingsScreen.tr("master_preset", "Preset (%s options)", this.spec.keys().size());
        }
        return null;
    }

    private List<Component> tooltip() {
        List<Component> out = new ArrayList<>();
        if (!this.toggleable) {
            out.add(BridgeSettingsScreen.tr("always_on", "Always on"));
            if (this.spec != null && this.spec.note() != null && !this.spec.note().isBlank()) {
                out.add(Component.literal(this.spec.note()).withStyle(ChatFormatting.GRAY));
            }
            return out;
        }
        out.add(BridgeSettingsScreen.tr("master_tip", "Master switch for the whole bridge"));
        if (this.spec != null) {
            if (this.spec.mode() == MasterMode.ALL_OF) {
                out.add(BridgeSettingsScreen.tr("master_preset_tip",
                        "Preset: switching sets these %s options at once:", this.spec.keys().size())
                        .copy().withStyle(ChatFormatting.GRAY));
                int shown = 0;
                for (MasterKey mk : this.spec.keys()) {
                    if (shown++ >= 8) {
                        out.add(BridgeSettingsScreen.tr("more", "+%s more", this.spec.keys().size() - 8)
                                .copy().withStyle(ChatFormatting.GRAY));
                        break;
                    }
                    out.add(Component.literal("- " + mk.key().display()).withStyle(ChatFormatting.DARK_GRAY));
                }
            }
            ApplyTiming t = this.spec.timing();
            if (t != null && t.needsAction()) {
                out.add(BridgeSettingsScreen.tr("takes_effect", "Takes effect: %s", ConfigUiText.timing(t).getString())
                        .copy().withStyle(ChatFormatting.GRAY));
            }
            if (this.spec.note() != null && !this.spec.note().isBlank()) {
                out.add(Component.literal(this.spec.note()).withStyle(ChatFormatting.GRAY));
            }
        }
        List<LastingEffect> lasting = this.bridge.lastingEffects();
        if (!lasting.isEmpty()) {
            out.add(BridgeSettingsScreen.tr("lasting_header", "Stays after turning off:").copy().withStyle(ChatFormatting.YELLOW));
            for (LastingEffect e : lasting) {
                out.add(Component.literal("- " + BridgeSettingsScreen.lastingText(e)).withStyle(ChatFormatting.GRAY));
            }
        }
        if (this.isDirty()) {
            out.add(BridgeSettingsScreen.tr("unsaved_value", "Changed, not saved yet").copy().withStyle(ChatFormatting.YELLOW));
        }
        if (!this.editable) {
            out.add(this.screen.masterReadOnlyReason().copy().withStyle(ChatFormatting.GRAY));
        }
        return out;
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return this.toggle == null ? List.of() : List.of(this.toggle);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
        return this.narration == null ? List.of() : List.of(this.narration);
    }
}
