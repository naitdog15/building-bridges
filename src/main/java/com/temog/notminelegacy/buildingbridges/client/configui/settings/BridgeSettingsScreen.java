package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiIcons;
import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.Badges;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.ConfigSession;
import com.temog.notminelegacy.buildingbridges.configui.EditPermission;
import com.temog.notminelegacy.buildingbridges.configui.catalog.SchemaResolver;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigDraft;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigEdit;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.EditError;
import com.temog.notminelegacy.buildingbridges.configui.model.EditResult;
import com.temog.notminelegacy.buildingbridges.configui.model.Invalid;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.LastingEffect;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterKey;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterMode;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.model.NodeType;
import com.temog.notminelegacy.buildingbridges.configui.model.ScopeRef;
import com.temog.notminelegacy.buildingbridges.configui.model.StoreSide;
import com.temog.notminelegacy.buildingbridges.configui.model.SubmitStatus;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStore;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStores;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * Per-bridge settings screen (§5.3). Edits go into one {@link ConfigDraft} owned by this screen object; nothing is
 * written until Done, which submits {@code draft.toEdits()} through the shared {@link ConfigSession}. Resize, snapshot
 * updates and child screens (list editor, confirm, unsaved dialog) rebuild widgets but never replace the draft,
 * the collapse state, the filter, the scroll position or the focused option.
 *
 * <p>Info mode (an {@code infoOnly} bridge, or the "Details" link) shows the summary, notes, mods and lasting effects.
 */
public class BridgeSettingsScreen extends Screen {
    static final String K = "buildingbridges.configui.settings.";
    private static final int FOOTER_H = 26;
    private static final int LINE_H = 10;
    private static final int MAX_TOOLTIP_LINES = 40;
    private static final long ERROR_MS = 8000L;
    private static final long STICKY = Long.MAX_VALUE;

    private final Screen parent;
    private final ConfigSession session;
    private final BridgeDef bridge;
    private final ConfigDraft draft;
    private final Runnable sessionListener = this::onSessionChangedAnyThread;

    // ---- state that survives init() ----
    private boolean listenerRegistered;
    private boolean closed;
    private boolean submitting;
    private boolean infoView;
    private final Map<KeyRef, Boolean> expanded = new HashMap<>();
    private String filterText = "";
    private double savedScroll;
    @Nullable
    private Object savedFocus;
    private int savedFocusChild;
    private boolean savedFilterFocus;
    private double infoScroll;
    private Map<KeyRef, Invalid> invalidCache = Map.of();
    private final Map<KeyRef, EditError> serverErrors = new HashMap<>();
    @Nullable
    private Component status;
    private int statusColor = ConfigUiTheme.COLOR_TEXT;
    private long statusUntil;
    /** True while the visible status is the "N invalid value(s)" notice; it follows the live invalid set. */
    private boolean invalidStatusShown;

    // ---- per init() ----
    private final Map<String, Boolean> storeEditableCache = new HashMap<>();
    private boolean editableAny;
    private boolean rebuildPending;
    private String lastSignature = "";
    @Nullable
    private SettingsListWidget list;
    @Nullable
    private EditBox filterBox;
    @Nullable
    private Button undoButton;
    @Nullable
    private Button resetAllButton;
    @Nullable
    private Button doneButton;
    private int cw;
    private int x0;
    private boolean stacked;
    private int summaryY;
    private int summaryLines;
    private List<FormattedCharSequence> summaryWrapped = List.of();
    private int detailsY = -1;
    private int listTop;
    private int listBottom;
    private List<InfoLine> infoLines = List.of();
    @Nullable
    private List<Component> pendingTooltip;

    private record InfoLine(FormattedCharSequence text, int color) {
    }

    public BridgeSettingsScreen(Screen parent, ConfigSession session, BridgeDef bridge) {
        super(bridge == null ? Component.literal("Building Bridges") : nameOf(bridge));
        this.parent = parent;
        this.session = Objects.requireNonNull(session, "session");
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.draft = new ConfigDraft(this::schemaNode, session.values());
        this.infoView = bridge.isInfoOnly();
    }

    private static Component nameOf(BridgeDef d) {
        Component c = ConfigUiText.bridgeName(d);
        return c == null ? Component.literal(d.displayName()) : c;
    }

    // =====================================================================================================
    // Text helpers
    // =====================================================================================================

    /** Translatable C2 string under {@code buildingbridges.configui.settings.}, English fallback when absent. */
    static Component tr(String suffix, String english, Object... args) {
        return trC1(K + suffix, english, args);
    }

    /** Any lang key with an English fallback (used for C1-owned common/badge keys). */
    static Component trC1(String key, String english, Object... args) {
        Component c = ConfigUiText.tr(key, english, args);
        return c == null ? Component.literal(english) : c;
    }

    static String lastingText(LastingEffect e) {
        if (e == null) {
            return "";
        }
        if (e.permanent() || e.undoneBy() == null) {
            return e.english();
        }
        return e.english() + " " + tr("lasting_until", "(until %s)", ConfigUiText.timing(e.undoneBy()).getString()).getString();
    }

    // =====================================================================================================
    // Accessors used by entries
    // =====================================================================================================

    BridgeDef bridge() {
        return this.bridge;
    }

    ConfigDraft draft() {
        return this.draft;
    }

    ConfigSession session() {
        return this.session;
    }

    boolean isStacked() {
        return this.stacked;
    }

    boolean isFilterActive() {
        return !this.filterText.isBlank();
    }

    @Nullable
    private SchemaResolver schemas() {
        try {
            return this.session.schemas();
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private ConfigNode schemaNode(KeyRef k) {
        SchemaResolver s = this.schemas();
        if (s == null || k == null) {
            return null;
        }
        try {
            return s.node(k).orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    StoreSide sideOf(String storeId) {
        try {
            return ConfigStores.get(storeId).map(ConfigStore::side).orElse(StoreSide.COMMON);
        } catch (RuntimeException e) {
            return StoreSide.COMMON;
        }
    }

    String displayFile(String storeId) {
        try {
            return ConfigStores.get(storeId).map(ConfigStore::displayFile).filter(f -> !f.isBlank()).orElse(storeId);
        } catch (RuntimeException e) {
            return storeId;
        }
    }

    private boolean isStoreAvailable(String storeId) {
        SchemaResolver s = this.schemas();
        try {
            return s != null && this.session.isStoreAvailable(storeId) && s.store(storeId).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private EditPermission permissionFor(String storeId) {
        try {
            EditPermission p = this.session.permission(this.sideOf(storeId));
            return p == null ? EditPermission.LOADING : p;
        } catch (RuntimeException e) {
            return EditPermission.OFFLINE;
        }
    }

    private boolean isStoreEditable(String storeId) {
        return this.storeEditableCache.computeIfAbsent(storeId,
                id -> this.isStoreAvailable(id) && this.permissionFor(id) == EditPermission.EDITABLE);
    }

    boolean isEditable(ConfigNode node) {
        return node != null && node.isEditable() && node.type() != NodeType.READ_ONLY && node.type() != NodeType.SECTION
                && this.isStoreEditable(node.key().storeId());
    }

    boolean isMasterEditable() {
        MasterSpec spec = this.bridge.master();
        if (spec == null || spec.mode() == MasterMode.NONE || spec.keys().isEmpty()) {
            return false;
        }
        for (MasterKey mk : spec.keys()) {
            ConfigNode n = this.schemaNode(mk.key());
            if (n == null || !n.isEditable() || !this.isStoreEditable(mk.key().storeId())) {
                return false;
            }
        }
        return true;
    }

    Component readOnlyReason(ConfigNode node) {
        if (node == null) {
            return tr("ro_unknown", "Read-only");
        }
        if (!node.isEditable() || node.type() == NodeType.READ_ONLY) {
            return tr("ro_node", "Read-only: this option cannot be edited here");
        }
        return this.storeReason(node.key().storeId());
    }

    Component masterReadOnlyReason() {
        MasterSpec spec = this.bridge.master();
        if (spec != null) {
            for (MasterKey mk : spec.keys()) {
                if (!this.isStoreEditable(mk.key().storeId())) {
                    return this.storeReason(mk.key().storeId());
                }
            }
        }
        return tr("ro_unknown", "Read-only");
    }

    private Component storeReason(String storeId) {
        if (!this.isStoreAvailable(storeId)) {
            return tr("store_unavailable", "Unavailable on this client");
        }
        return switch (this.permissionFor(storeId)) {
            case NOT_OP -> tr("ro_not_op", "Read-only: operator permission is required");
            case OFFLINE -> tr("ro_offline", "Read-only: not connected");
            case LOADING -> tr("ro_loading", "Loading server settings...");
            default -> tr("ro_unknown", "Read-only");
        };
    }

    @Nullable
    Invalid invalidFor(KeyRef k) {
        return k == null ? null : this.invalidCache.get(k);
    }

    @Nullable
    EditError serverErrorFor(KeyRef k) {
        return k == null ? null : this.serverErrors.get(k);
    }

    boolean isInList(double mouseX, double mouseY) {
        return this.list != null && this.list.isInListArea(mouseX, mouseY);
    }

    void offerTooltip(List<Component> lines) {
        if (lines != null && !lines.isEmpty()) {
            this.pendingTooltip = lines;
        }
    }

    // =====================================================================================================
    // Schema walking
    // =====================================================================================================

    private List<ConfigNode> scopeNodes(ScopeRef scope) {
        SchemaResolver s = this.schemas();
        if (s == null || scope == null || !this.isStoreAvailable(scope.storeId())) {
            return List.of();
        }
        try {
            List<ConfigNode> nodes = s.scope(scope);
            return nodes == null ? List.of() : nodes;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static void collectLeaves(ConfigNode n, List<ConfigNode> out) {
        if (n == null || n.isHidden()) {
            return;
        }
        if (n.type() == NodeType.SECTION) {
            for (ConfigNode c : n.children()) {
                collectLeaves(c, out);
            }
        } else {
            out.add(n);
        }
    }

    /** Every non-hidden leaf of every available scope, in display order (ignores collapse and filter). */
    private List<ConfigNode> allLeaves() {
        List<ConfigNode> out = new ArrayList<>();
        for (ScopeRef scope : this.bridge.scopes()) {
            for (ConfigNode n : this.scopeNodes(scope)) {
                collectLeaves(n, out);
            }
        }
        return out;
    }

    int leafCount(ConfigNode section) {
        List<ConfigNode> out = new ArrayList<>();
        collectLeaves(section, out);
        return out.size();
    }

    private List<ConfigNode> leavesOf(ConfigNode section) {
        List<ConfigNode> out = new ArrayList<>();
        collectLeaves(section, out);
        return out;
    }

    boolean isSectionDirty(ConfigNode section) {
        for (ConfigNode n : this.leavesOf(section)) {
            if (this.draft.isDirty(n.key())) {
                return true;
            }
        }
        return false;
    }

    private boolean differsFromDefault(ConfigNode n) {
        if (this.draft.raw(n.key()) != null) {
            return true;
        }
        Object v = this.draft.get(n.key());
        Object def = n.defaultValue();
        return v != null && def != null && !ConfigValues.same(v, def);
    }

    boolean isSectionResettable(ConfigNode section) {
        for (ConfigNode n : this.leavesOf(section)) {
            if (this.isEditable(n) && this.differsFromDefault(n)) {
                return true;
            }
        }
        return false;
    }

    private Map<KeyRef, Invalid> snapshotInvalid() {
        Map<KeyRef, Invalid> out = new HashMap<>();
        try {
            Map<KeyRef, Invalid> m = this.draft.invalid();
            if (m != null) {
                m.forEach((k, v) -> {
                    if (k != null && v != null) {
                        out.put(k, v);
                    }
                });
            }
        } catch (RuntimeException ignored) {
            // treat as no known problems; Done re-validates through toEdits()
        }
        return out;
    }

    private boolean anyEditable() {
        if (this.bridge.isInfoOnly()) {
            return false;
        }
        if (this.isMasterEditable()) {
            return true;
        }
        for (ConfigNode n : this.allLeaves()) {
            if (this.isEditable(n)) {
                return true;
            }
        }
        return false;
    }

    boolean isExpanded(ConfigNode section) {
        return this.expanded.computeIfAbsent(section.key(), k -> this.leafCount(section) <= 8);
    }

    /**
     * Collapse/expand. The row rebuild is deferred until the input event has finished: on a mouse click the list
     * calls {@code setFocused(clickedEntry)} after the entry handled it, which would otherwise re-focus a removed row.
     */
    void toggleSection(ConfigNode section) {
        if (this.isFilterActive()) {
            return;
        }
        this.expanded.put(section.key(), !this.isExpanded(section));
        this.rebuildPending = true;
    }

    private void applyPendingRebuild() {
        if (this.rebuildPending) {
            this.rebuildPending = false;
            this.rebuildEntries();
        }
    }

    /** Store availability, permission and mod presence: a change here needs a full rebuild, values alone do not. */
    private String sessionSignature() {
        StringBuilder sb = new StringBuilder();
        Set<String> stores = new java.util.LinkedHashSet<>();
        for (ScopeRef s : this.bridge.scopes()) {
            if (s != null) {
                stores.add(s.storeId());
            }
        }
        MasterSpec spec = this.bridge.master();
        if (spec != null) {
            for (MasterKey mk : spec.keys()) {
                stores.add(mk.key().storeId());
            }
        }
        for (String id : stores) {
            sb.append(id).append('=').append(this.isStoreAvailable(id)).append('/').append(this.permissionFor(id)).append(';');
        }
        for (String m : this.bridge.requiredMods()) {
            sb.append(m).append(this.modPresent(m) ? '+' : '-');
        }
        for (String m : this.bridge.optionalMods()) {
            sb.append(m).append(this.modPresent(m) ? '+' : '-');
        }
        return sb.toString();
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    protected void init() {
        if (!this.listenerRegistered && !this.closed) {
            this.session.addListener(this.sessionListener);
            this.listenerRegistered = true;
        }
        this.storeEditableCache.clear();
        this.rebuildPending = false;
        this.invalidCache = this.snapshotInvalid();
        this.editableAny = this.anyEditable();
        this.lastSignature = this.sessionSignature();
        this.cw = ConfigUiTheme.contentWidth(this.width);
        this.x0 = (this.width - this.cw) / 2;
        int rowW = ConfigUiTheme.rowWidth(this.cw);
        this.stacked = ConfigUiTheme.stacked(rowW);
        int itemH = this.stacked ? 36 : ConfigUiTheme.ROW_HEIGHT;

        boolean wantFilter = !this.infoView && this.allLeaves().size() > 12;
        boolean showFilter = this.layoutHeader(itemH, wantFilter);
        if (wantFilter && !showFilter) {
            // no room for the box on this window, so no hidden filter may stay applied either
            this.filterText = "";
        }

        this.filterBox = null;
        if (showFilter) {
            EditBox box = new EditBox(this.font, this.x0 + 1, this.listTop - ConfigUiTheme.GAP - 18, this.cw - 2, 16,
                    tr("filter", "Filter options"));
            box.setMaxLength(256);
            box.setValue(this.filterText);
            box.setHint(tr("filter_hint", "Filter options").copy().withStyle(ChatFormatting.DARK_GRAY));
            box.setResponder(this::onFilterChanged);
            this.filterBox = this.addRenderableWidget(box);
        }

        if (!this.infoView) {
            SettingsListWidget l = new SettingsListWidget(this.minecraft, this.width, this.height, this.listTop,
                    this.listBottom, itemH, rowW);
            this.list = l;
            this.addWidget(l);
            l.setEntries(this.buildEntries());
            l.setScrollAmount(this.savedScroll);
        } else {
            this.list = null;
            this.infoLines = this.buildInfoLines();
            this.infoScroll = Mth.clamp(this.infoScroll, 0, this.maxInfoScroll());
        }

        this.buildFooter();
        this.refreshFooter();
        this.restoreFocus();
    }

    /** Lays out the header; returns whether the filter box fits (it is dropped first on short windows). */
    private boolean layoutHeader(int itemH, boolean showFilter) {
        Component summary = ConfigUiText.bridgeSummary(this.bridge);
        this.summaryWrapped = summary == null || summary.getString().isBlank()
                ? List.of() : this.font.split(summary, this.cw);
        int footerTop = this.height - FOOTER_H;
        this.listBottom = footerTop - ConfigUiTheme.STATUS_RESERVE;
        this.summaryY = 32;
        int filterH = showFilter ? 18 + ConfigUiTheme.GAP : 0;
        int maxLines = this.infoView ? 0 : Math.min(2, this.summaryWrapped.size());
        for (int lines = maxLines; lines >= 0; lines--) {
            int y = this.summaryY + lines * LINE_H + (lines > 0 ? 1 : 0);
            int details = this.infoView ? -1 : y;
            int after = (this.infoView ? y + LINE_H + 2 : y + LINE_H) + filterH;
            int top = after + ConfigUiTheme.GAP;
            if (lines == 0 || this.listBottom - top >= 3 * itemH) {
                this.summaryLines = lines;
                this.detailsY = details;
                this.listTop = top;
                break;
            }
        }
        if (this.listTop > this.listBottom - itemH) {
            if (showFilter) {
                return this.layoutHeader(itemH, false);
            }
            this.summaryLines = 0;
            this.listTop = Math.max(this.summaryY, this.listBottom - itemH);
            // never a negative list height on very short windows
            this.listBottom = Math.max(this.listBottom, this.listTop);
        }
        return showFilter;
    }

    @Override
    protected void rebuildWidgets() {
        this.captureListState();
        super.rebuildWidgets();
    }

    private void captureListState() {
        this.savedFilterFocus = this.filterBox != null && this.getFocused() == this.filterBox;
        if (this.list == null) {
            return;
        }
        this.savedScroll = this.list.getScrollAmount();
        SettingsListWidget.Entry f = this.list.getFocused();
        if (this.getFocused() == this.list && f != null) {
            this.savedFocus = f.identity();
            this.savedFocusChild = SettingsListWidget.focusedChildIndex(f);
        } else {
            this.savedFocus = null;
            this.savedFocusChild = 0;
        }
    }

    private void restoreFocus() {
        if (this.list != null && this.savedFocus != null) {
            SettingsListWidget.Entry e = this.list.findByIdentity(this.savedFocus);
            if (e != null) {
                this.setFocused(this.list);
                this.list.focusEntry(e, this.savedFocusChild);
                return;
            }
        }
        if (this.savedFilterFocus && this.filterBox != null) {
            this.setFocused(this.filterBox);
        }
    }

    /** Focus a specific widget of an entry (used by the compact slider's type-in mode). */
    void focusChild(SettingsListWidget.Entry entry, AbstractWidget widget) {
        if (this.list == null || entry == null || widget == null) {
            return;
        }
        this.setFocused(this.list);
        this.list.focusEntry(entry, Math.max(0, entry.children().indexOf(widget)));
    }

    /** Rebuild the list rows in place, keeping scroll and focus by identity. */
    private void rebuildEntries() {
        if (this.list == null) {
            return;
        }
        this.captureListState();
        this.storeEditableCache.clear();
        this.invalidCache = this.snapshotInvalid();
        this.list.setEntries(this.buildEntries());
        this.list.setScrollAmount(this.savedScroll);
        this.restoreFocus();
    }

    private void buildFooter() {
        this.undoButton = null;
        this.resetAllButton = null;
        this.doneButton = null;
        int y = this.height - FOOTER_H + 3;
        int gap = ConfigUiTheme.GAP;
        if (this.infoView) {
            Component back = trC1("buildingbridges.configui.common.back", "Back");
            int w = Math.min(this.cw, 150);
            this.addRenderableWidget(Button.builder(back, b -> this.onInfoBack())
                    .bounds((this.width - w) / 2, y, w, 20).build());
            return;
        }
        if (!this.editableAny) {
            Component back = trC1("buildingbridges.configui.common.back", "Back");
            int w = Math.min(this.cw, 150);
            this.doneButton = this.addRenderableWidget(Button.builder(back, b -> this.goBack())
                    .bounds((this.width - w) / 2, y, w, 20).build());
            return;
        }
        Component[] labels = {
                trC1("buildingbridges.configui.common.undo", "Undo"),
                trC1("buildingbridges.configui.common.reset_all", "Reset all"),
                trC1("buildingbridges.configui.common.cancel", "Cancel"),
                trC1("buildingbridges.configui.common.done", "Done")};
        int[] w = ConfigUiTheme.buttonWidths(this.font, labels, this.cw, gap);
        int x = this.x0;
        this.undoButton = this.addRenderableWidget(Button.builder(labels[0], b -> this.undo())
                .bounds(x, y, w[0], 20).build());
        x += w[0] + gap;
        this.resetAllButton = this.addRenderableWidget(Button.builder(labels[1], b -> this.resetAll())
                .bounds(x, y, w[1], 20).build());
        x += w[1] + gap;
        this.addRenderableWidget(Button.builder(labels[2], b -> this.onClose())
                .bounds(x, y, w[2], 20).build());
        x += w[2] + gap;
        this.doneButton = this.addRenderableWidget(Button.builder(labels[3], b -> this.onDone())
                .bounds(x, y, w[3], 20).build());
    }


    private void refreshFooter() {
        if (this.undoButton != null) {
            this.undoButton.active = !this.submitting && this.draft.canUndo();
        }
        if (this.resetAllButton != null) {
            this.resetAllButton.active = !this.submitting;
        }
        if (this.doneButton != null) {
            this.doneButton.active = !this.submitting;
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.applyPendingRebuild();
        if (this.filterBox != null) {
            this.filterBox.tick();
        }
        if (this.list != null) {
            for (SettingsListWidget.Entry e : this.list.children()) {
                e.tick();
            }
        }
    }

    // =====================================================================================================
    // Entries
    // =====================================================================================================

    private List<SettingsListWidget.Entry> buildEntries() {
        List<SettingsListWidget.Entry> out = new ArrayList<>();
        MasterSpec spec = this.bridge.master();
        if (!this.bridge.isInfoOnly() && spec != null) {
            out.add(new MasterOptionEntry(this));
        }
        String q = this.filterText.trim().toLowerCase(Locale.ROOT);
        List<ScopeRef> scopes = this.bridge.scopes();
        boolean multi = scopes.size() > 1;
        for (ScopeRef scope : scopes) {
            if (scope == null) {
                continue;
            }
            boolean available = this.isStoreAvailable(scope.storeId());
            if (multi || !available) {
                out.add(new StoreHeaderEntry(this, scope.storeId(), available));
            }
            for (ConfigNode n : this.scopeNodes(scope)) {
                this.addNode(out, n, 0, q, false);
            }
        }
        if (!q.isEmpty() && out.stream().noneMatch(e -> e instanceof OptionEntry)) {
            this.setStatus(tr("filter_none", "No options match \"%s\"", this.filterText.trim()), ConfigUiTheme.COLOR_DIM, 3000L);
        }
        return out;
    }

    private void addNode(List<SettingsListWidget.Entry> out, ConfigNode n, int depth, String q, boolean parentMatched) {
        if (n == null || n.isHidden()) {
            return;
        }
        if (n.type() == NodeType.SECTION) {
            if (this.leafCount(n) == 0) {
                return;
            }
            boolean selfMatch = !q.isEmpty() && this.matches(n, q);
            if (!q.isEmpty() && !parentMatched && !selfMatch && !this.subtreeMatches(n, q)) {
                return;
            }
            out.add(new SectionHeaderEntry(this, n, depth));
            if (!q.isEmpty() || this.isExpanded(n)) {
                for (ConfigNode c : n.children()) {
                    this.addNode(out, c, depth + 1, q, parentMatched || selfMatch);
                }
            }
            return;
        }
        if (!q.isEmpty() && !parentMatched && !this.matches(n, q)) {
            return;
        }
        out.add(this.createEntry(n, depth));
    }

    private SettingsListWidget.Entry createEntry(ConfigNode n, int depth) {
        NodeType t = n.type();
        if (t == NodeType.READ_ONLY) {
            return new ReadOnlyEntry(this, n, depth);
        }
        if (t == NodeType.LIST) {
            return new ListOptionEntry(this, n, depth);
        }
        if (!n.isEditable()) {
            return new ReadOnlyEntry(this, n, depth);
        }
        return switch (t) {
            case BOOL -> new BoolOptionEntry(this, n, depth);
            case INT, LONG, DOUBLE -> new NumberOptionEntry(this, n, depth);
            case ENUM -> new ChoiceOptionEntry(this, n, depth);
            case STRING -> n.choices().isEmpty()
                    ? new TextOptionEntry(this, n, depth)
                    : new ChoiceOptionEntry(this, n, depth);
            default -> new ReadOnlyEntry(this, n, depth);
        };
    }

    private boolean matches(ConfigNode n, String q) {
        if (contains(n.name(), q) || contains(String.join(".", n.key().path()), q) || contains(n.comment(), q)) {
            return true;
        }
        Component l = ConfigUiText.optionLabel(this.bridge, n);
        return l != null && contains(l.getString(), q);
    }

    private boolean subtreeMatches(ConfigNode section, String q) {
        for (ConfigNode c : section.children()) {
            if (c == null || c.isHidden()) {
                continue;
            }
            if (this.matches(c, q)) {
                return true;
            }
            if (c.type() == NodeType.SECTION && this.subtreeMatches(c, q)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(@Nullable String s, String q) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(q);
    }

    private void onFilterChanged(String text) {
        String next = text == null ? "" : text;
        if (next.equals(this.filterText)) {
            return;
        }
        this.filterText = next;
        if (this.list != null) {
            this.list.setScrollAmount(0);
            this.savedScroll = 0;
        }
        this.rebuildEntries();
    }

    // =====================================================================================================
    // Edits
    // =====================================================================================================

    /** Called by every row after it mutated the draft. {@code key} null = several keys may have changed. */
    void onValueChanged(@Nullable KeyRef key) {
        if (key != null) {
            this.serverErrors.remove(key);
        }
        this.invalidCache = this.snapshotInvalid();
        if (this.invalidStatusShown) {
            if (this.invalidCache.isEmpty()) {
                this.status = null;
                this.invalidStatusShown = false;
            } else {
                this.showInvalidStatus(this.invalidCache.size());
            }
        }
        if (this.list != null) {
            for (SettingsListWidget.Entry e : this.list.children()) {
                e.refresh();
            }
        }
        this.refreshFooter();
    }

    private void flushSliders() {
        if (this.list != null) {
            for (SettingsListWidget.Entry e : this.list.children()) {
                e.onMouseReleasedAnywhere();
            }
        }
    }

    private void undo() {
        if (this.submitting) {
            return;
        }
        this.flushSliders();
        if (this.draft.undo()) {
            this.onValueChanged(null);
        }
    }

    private void redo() {
        if (this.submitting) {
            return;
        }
        this.flushSliders();
        if (this.draft.redo()) {
            this.onValueChanged(null);
        }
    }

    private void resetAll() {
        if (this.submitting) {
            return;
        }
        this.flushSliders();
        List<KeyRef> keys = new ArrayList<>();
        for (ConfigNode n : this.allLeaves()) {
            if (this.isEditable(n) && this.differsFromDefault(n)) {
                keys.add(n.key());
            }
        }
        if (keys.isEmpty()) {
            this.setStatus(tr("already_default", "Every option is already at its default"), ConfigUiTheme.COLOR_DIM, 3000L);
            return;
        }
        this.draft.resetAll(keys);
        this.onValueChanged(null);
        this.setStatus(tr("reset_all_done", "%s options reset to default (Ctrl+Z to undo)", keys.size()),
                ConfigUiTheme.COLOR_DIM, 4000L);
    }

    void resetSection(ConfigNode section) {
        if (this.submitting || section == null) {
            return;
        }
        this.flushSliders();
        List<KeyRef> keys = new ArrayList<>();
        for (ConfigNode n : this.leavesOf(section)) {
            if (this.isEditable(n) && this.differsFromDefault(n)) {
                keys.add(n.key());
            }
        }
        if (!keys.isEmpty()) {
            this.draft.resetAll(keys);
            this.onValueChanged(null);
        }
    }

    void openListEditor(ConfigNode node, boolean editable) {
        if (node == null || this.minecraft == null || this.submitting) {
            return;
        }
        this.flushSliders();
        KeyRef k = node.key();
        List<String> current = ListOptionEntry.asList(this.draft.get(k));
        this.minecraft.setScreen(new ListEditorScreen(this, this.bridge, node, current, editable ? value -> {
            if (!this.draft.set(k, value)) {
                this.setStatus(tr("list_rejected", "That list could not be stored"), ConfigUiTheme.COLOR_ERROR, ERROR_MS);
            }
            this.onValueChanged(k);
        } : null));
    }

    // =====================================================================================================
    // Done / Cancel / Back
    // =====================================================================================================

    private void onDone() {
        if (this.submitting || this.closed) {
            return;
        }
        this.flushSliders();
        if (this.infoView) {
            this.onInfoBack();
            return;
        }
        if (!this.editableAny || !this.draft.isDirty()) {
            this.goBack();
            return;
        }
        Map<KeyRef, Invalid> invalid = this.draft.invalid();
        this.invalidCache = Map.copyOf(invalid);
        if (!invalid.isEmpty()) {
            this.onValueChanged(null);
            this.showInvalidStatus(invalid.size());
            this.reveal(this.firstInDisplayOrder(invalid.keySet()));
            return;
        }
        List<ConfigEdit> edits;
        try {
            edits = this.draft.toEdits();
        } catch (IllegalStateException e) {
            this.setStatus(tr("invalid_generic", "Some values are invalid: fix them before saving"), ConfigUiTheme.COLOR_ERROR, ERROR_MS);
            return;
        }
        if (edits == null || edits.isEmpty()) {
            this.goBack();
            return;
        }
        Set<KeyRef> touched = new HashSet<>();
        for (ConfigEdit e : edits) {
            touched.add(e.key());
        }
        List<String> blocks = new ArrayList<>();
        List<String> warns = new ArrayList<>();
        this.evaluateRules(touched, blocks, warns);
        if (!blocks.isEmpty()) {
            String msg = blocks.get(0) + (blocks.size() > 1 ? " (+" + (blocks.size() - 1) + ")" : "");
            this.setStatus(Component.literal(msg), ConfigUiTheme.COLOR_ERROR, STICKY);
            return;
        }
        if (!warns.isEmpty() && this.minecraft != null) {
            StringBuilder sb = new StringBuilder();
            for (String w : warns) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append("- ").append(w);
            }
            this.minecraft.setScreen(new ConfirmScreen(yes -> {
                this.minecraft.setScreen(this);
                if (yes) {
                    this.submit(edits);
                }
            }, tr("warn_title", "Save anyway?"), Component.literal(sb.toString()),
                    trC1("buildingbridges.configui.common.save", "Save"),
                    tr("warn_back", "Go back")));
            return;
        }
        this.submit(edits);
    }

    /** CrossFieldRules apply only when the submission edits one of their own keys; unknown values skip the rule. */
    private void evaluateRules(Set<KeyRef> touched, List<String> blocks, List<String> warns) {
        List<CrossFieldRule> rules = this.bridge.rules();
        if (rules == null) {
            return;
        }
        for (CrossFieldRule rule : rules) {
            if (rule == null || rule.keys() == null || rule.keys().stream().noneMatch(touched::contains)) {
                continue;
            }
            Map<KeyRef, Object> values = new LinkedHashMap<>();
            boolean unknown = false;
            for (KeyRef k : rule.keys()) {
                Object v = this.draft.get(k);
                if (v == null) {
                    unknown = true;
                    break;
                }
                values.put(k, v);
            }
            if (unknown) {
                continue;
            }
            boolean ok;
            try {
                ok = rule.ok() != null && rule.ok().test(Collections.unmodifiableMap(values));
            } catch (RuntimeException e) {
                ok = false;
            }
            if (!ok) {
                String text = rule.english() == null || rule.english().isBlank()
                        ? tr("rule_failed", "A combination of these settings is not allowed").getString()
                        : rule.english();
                (rule.blocking() ? blocks : warns).add(text);
            }
        }
    }

    private void submit(List<ConfigEdit> edits) {
        if (this.submitting || this.closed) {
            return;
        }
        this.submitting = true;
        this.serverErrors.clear();
        this.setStatus(tr("saving", "Saving..."), ConfigUiTheme.COLOR_DIM, STICKY);
        this.refreshFooter();
        CompletableFuture<EditResult> future;
        try {
            future = this.session.submit(edits);
        } catch (RuntimeException e) {
            future = null;
            this.onSubmitted(edits, null, e);
            return;
        }
        if (future == null) {
            this.onSubmitted(edits, null, new IllegalStateException("no result"));
            return;
        }
        future.whenComplete((res, err) -> runOnMain(() -> this.onSubmitted(edits, res, err)));
    }

    private static void runOnMain(Runnable r) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) {
            r.run();
        } else {
            mc.execute(r);
        }
    }

    private void onSubmitted(List<ConfigEdit> edits, @Nullable EditResult res, @Nullable Throwable err) {
        this.submitting = false;
        if (err != null || res == null || res.status() == null) {
            String why = err == null ? "?" : String.valueOf(err.getMessage());
            this.setStatus(tr("save_failed", "Saving failed: %s", why), ConfigUiTheme.COLOR_ERROR, STICKY);
            this.onValueChanged(null);
            return;
        }
        for (EditError e : res.errors()) {
            if (e != null && e.key() != null) {
                this.serverErrors.put(e.key(), e);
            }
        }
        SubmitStatus st = res.status();
        if (st == SubmitStatus.APPLIED) {
            this.draft.rebase(this.session.values());
            this.showSavedToast(res);
            if (!this.closed && this.minecraft != null && this.minecraft.screen == this) {
                this.goBack();
            } else {
                this.onValueChanged(null);
            }
            return;
        }
        if (st == SubmitStatus.PARTIAL) {
            // The session has already replaced its committed values with the result's fresh snapshot.
            this.draft.rebase(this.session.values());
            this.setStatus(tr("partial", "Only some changes were saved (%s of %s). The rest are still marked.",
                    res.applied().size(), edits.size()), ConfigUiTheme.COLOR_WARN, STICKY);
            this.afterRejectOrPartial();
            return;
        }
        boolean conflict = res.errors().stream().anyMatch(e -> e != null && e.code() == EditError.Code.CONFLICT);
        if (conflict) {
            try {
                this.session.refresh();
            } catch (RuntimeException ignored) {
                // a failed refresh leaves the current snapshot; the user can retry
            }
            this.draft.rebase(this.session.values());
            // The server sent the touched stores before this result, so the values on screen are current: they
            // become the expected values of the next save. Without this every later save would conflict again.
            List<KeyRef> conflicted = new ArrayList<>();
            for (EditError e : res.errors()) {
                if (e != null && e.code() == EditError.Code.CONFLICT && e.key() != null) {
                    conflicted.add(e.key());
                }
            }
            this.draft.acceptBase(conflicted);
            this.setStatus(tr("conflict", "Settings changed elsewhere; review and save again"), ConfigUiTheme.COLOR_WARN, STICKY);
        } else {
            EditError first = res.errors().isEmpty() ? null : res.errors().get(0);
            Component msg = first == null ? tr("rejected", "Nothing was saved") : ConfigUiText.error(first);
            if (res.errors().size() > 1) {
                msg = msg.copy().append(Component.literal(" (+" + (res.errors().size() - 1) + ")"));
            }
            this.setStatus(msg, ConfigUiTheme.COLOR_ERROR, STICKY);
        }
        this.afterRejectOrPartial();
    }

    private void afterRejectOrPartial() {
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.rebuildWidgets();
        } else {
            this.onValueChanged(null);
        }
        if (!this.serverErrors.isEmpty()) {
            this.reveal(this.firstInDisplayOrder(this.serverErrors.keySet()));
        }
    }

    private void showSavedToast(EditResult res) {
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        Component title = tr("saved_toast", "Saved: %s", nameOf(this.bridge).getString());
        Component msg = null;
        try {
            if (res.actions() != null && !res.actions().isEmpty()) {
                msg = tr("saved_needs", "Some changes may need: %s", ConfigUiText.actions(res.actions()).getString());
            } else if (res.worstTiming() != null && res.worstTiming() != ApplyTiming.LIVE) {
                msg = tr("saved_timing", "Takes effect: %s", ConfigUiText.timing(res.worstTiming()).getString());
            }
        } catch (RuntimeException ignored) {
            msg = null;
        }
        if (msg == null) {
            SystemToast.addOrUpdate(mc.getToasts(), SystemToast.SystemToastIds.PERIODIC_NOTIFICATION, title, null);
        } else {
            mc.getToasts().addToast(SystemToast.multiline(mc, SystemToast.SystemToastIds.PERIODIC_NOTIFICATION, title, msg));
        }
    }

    @Nullable
    private KeyRef firstInDisplayOrder(Set<KeyRef> keys) {
        if (keys == null || keys.isEmpty()) {
            return null;
        }
        MasterSpec spec = this.bridge.master();
        if (spec != null) {
            for (MasterKey mk : spec.keys()) {
                if (keys.contains(mk.key())) {
                    return mk.key();
                }
            }
        }
        for (ConfigNode n : this.allLeaves()) {
            if (keys.contains(n.key())) {
                return n.key();
            }
        }
        return keys.iterator().next();
    }

    /** Make the row for {@code k} visible: clear a hiding filter, expand its sections, scroll to it. */
    private void reveal(@Nullable KeyRef k) {
        if (k == null || this.list == null) {
            return;
        }
        Object target = k;
        MasterSpec spec = this.bridge.master();
        if (spec != null && this.list.findByIdentity(k) == null
                && spec.keys().stream().anyMatch(mk -> k.equals(mk.key()))) {
            target = MasterOptionEntry.IDENTITY;
        }
        if (this.list.findByIdentity(target) == null) {
            if (this.isFilterActive()) {
                this.filterText = "";
                if (this.filterBox != null) {
                    this.filterBox.setResponder(s -> { });
                    this.filterBox.setValue("");
                    this.filterBox.setResponder(this::onFilterChanged);
                }
            }
            List<String> p = k.path();
            for (int i = 1; i < p.size(); i++) {
                this.expanded.put(new KeyRef(k.storeId(), p.subList(0, i)), true);
            }
            this.rebuildEntries();
        }
        SettingsListWidget.Entry e = this.list.findByIdentity(target);
        if (e != null) {
            this.list.scrollToEntry(e);
        }
    }

    private void goBack() {
        if (this.listenerRegistered) {
            try {
                this.session.removeListener(this.sessionListener);
            } catch (RuntimeException ignored) {
                // the session may already be closed
            }
            this.listenerRegistered = false;
        }
        this.closed = true;
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        if (this.submitting) {
            return;
        }
        if (this.infoView && !this.bridge.isInfoOnly()) {
            this.onInfoBack();
            return;
        }
        this.flushSliders();
        if (this.editableAny && this.draft.isDirty() && this.minecraft != null) {
            this.minecraft.setScreen(new UnsavedChangesScreen(this, this.draft.dirtyCount(),
                    () -> {
                        this.minecraft.setScreen(this);
                        this.onDone();
                    },
                    () -> {
                        this.draft.discard();
                        this.goBack();
                    }));
            return;
        }
        this.goBack();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !this.submitting;
    }

    private void openInfo() {
        if (this.infoView) {
            return;
        }
        this.infoView = true;
        this.infoScroll = 0;
        this.rebuildWidgets();
    }

    private void onInfoBack() {
        if (this.bridge.isInfoOnly()) {
            this.goBack();
            return;
        }
        this.infoView = false;
        this.rebuildWidgets();
    }

    // =====================================================================================================
    // Session updates
    // =====================================================================================================

    private void onSessionChangedAnyThread() {
        runOnMain(this::onSessionChanged);
    }

    private void onSessionChanged() {
        if (this.closed) {
            return;
        }
        this.draft.rebase(this.session.values());
        this.storeEditableCache.clear();
        boolean current = this.minecraft != null && this.minecraft.screen == this;
        String sig = this.sessionSignature();
        if (current && !sig.equals(this.lastSignature)) {
            // availability, permission or mod presence changed: rows, footer and badges must be rebuilt
            this.rebuildWidgets();
            return;
        }
        // values only: refresh rows in place (boxes whose text already matches keep their cursor; drags continue)
        this.onValueChanged(null);
        if (current && this.infoView) {
            this.infoLines = this.buildInfoLines();
            this.infoScroll = Mth.clamp(this.infoScroll, 0, this.maxInfoScroll());
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.submitting) {
            return true;
        }
        if (hasControlDown() && !this.infoView) {
            // Vanilla EditBox has no undo of its own; draft undo coalesces a typing run into one step.
            if (keyCode == GLFW.GLFW_KEY_Z) {
                if (hasShiftDown()) {
                    this.redo();
                } else {
                    this.undo();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Y) {
                this.redo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_S) {
                this.onDone();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_F && this.filterBox != null) {
                this.setFocused(this.filterBox);
                return true;
            }
        }
        boolean r = super.keyPressed(keyCode, scanCode, modifiers);
        this.applyPendingRebuild();
        return r;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return !this.submitting && super.charTyped(c, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.submitting) {
            return true;
        }
        if (!this.infoView && this.detailsY >= 0 && button == 0 && mouseY >= this.detailsY - 1
                && mouseY < this.detailsY + 9 && mouseX >= this.x0 && mouseX < this.x0 + this.detailsWidth()) {
            this.openInfo();
            return true;
        }
        boolean r = super.mouseClicked(mouseX, mouseY, button);
        this.applyPendingRebuild();
        return r;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean r = super.mouseReleased(mouseX, mouseY, button);
        this.flushSliders();
        return r;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.infoView) {
            this.infoScroll = Mth.clamp(this.infoScroll - delta * LINE_H * 2, 0, this.maxInfoScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    // =====================================================================================================
    // Rendering
    // =====================================================================================================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.pendingTooltip = null;
        this.renderBackground(g);
        if (this.infoView) {
            this.renderInfo(g);
        } else if (this.list != null) {
            this.list.render(g, mouseX, mouseY, partialTick);
        }
        this.renderHeader(g, mouseX, mouseY);
        super.render(g, mouseX, mouseY, partialTick);
        this.renderStatus(g);
        if (this.pendingTooltip != null) {
            this.setTooltipForNextRenderPass(this.wrapTooltip(this.pendingTooltip));
        }
    }

    private List<FormattedCharSequence> wrapTooltip(List<Component> lines) {
        int maxW = Math.max(100, Math.min(320, this.width - 30));
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component c : lines) {
            if (c == null) {
                continue;
            }
            if (c.getString().isEmpty()) {
                out.add(FormattedCharSequence.EMPTY);
            } else {
                out.addAll(this.font.split(c, maxW));
            }
            if (out.size() >= MAX_TOOLTIP_LINES) {
                out = new ArrayList<>(out.subList(0, MAX_TOOLTIP_LINES));
                out.add(Component.literal("...").withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
                break;
            }
        }
        return out;
    }

    private int detailsWidth() {
        return this.font.width(this.detailsText());
    }

    private Component detailsText() {
        return tr("details", "Details and notes >");
    }

    private void renderHeader(GuiGraphics g, int mouseX, int mouseY) {
        int iconX = this.x0;
        try {
            g.renderItem(ConfigUiIcons.stack(this.bridge.iconItem()), iconX, 4);
        } catch (RuntimeException ignored) {
            // an icon is decoration only
        }
        int nameX = this.x0 + 20;
        int nameRoom = this.cw - 20;
        String name = ConfigUiTheme.ellipsize(this.font, this.title.getString(), nameRoom);
        g.drawString(this.font, Component.literal(name).withStyle(ChatFormatting.BOLD), nameX, 6, ConfigUiTheme.COLOR_TEXT, false);

        int bx = nameX;
        int right = this.x0 + this.cw;
        for (Badge b : this.headerBadges()) {
            if (right - bx < 12) {
                break;
            }
            int drawn = Badges.draw(g, this.font, bx, 19, b.text(), b.color(), right - bx);
            if (drawn <= 0) {
                break;
            }
            bx += drawn;
        }

        for (int i = 0; i < this.summaryLines && i < this.summaryWrapped.size(); i++) {
            FormattedCharSequence line = this.summaryWrapped.get(i);
            if (i == this.summaryLines - 1 && this.summaryWrapped.size() > this.summaryLines) {
                String s = ConfigUiTheme.ellipsize(this.font, this.lineString(line) + " ...", this.cw);
                g.drawString(this.font, s, this.x0, this.summaryY + i * LINE_H, ConfigUiTheme.COLOR_DIM, false);
            } else {
                g.drawString(this.font, line, this.x0, this.summaryY + i * LINE_H, ConfigUiTheme.COLOR_DIM, false);
            }
        }

        if (this.detailsY >= 0) {
            boolean hover = mouseY >= this.detailsY - 1 && mouseY < this.detailsY + 9 && mouseX >= this.x0
                    && mouseX < this.x0 + this.detailsWidth();
            g.drawString(this.font, this.detailsText(), this.x0, this.detailsY,
                    hover ? ConfigUiTheme.COLOR_TEXT : 0xFF8FB8FF, false);
            if (hover) {
                this.offerTooltip(this.detailsTooltip());
            }
        }
        if (this.infoView) {
            g.drawString(this.font, tr("info_title", "About this bridge").copy().withStyle(ChatFormatting.UNDERLINE),
                    this.x0, this.summaryY, ConfigUiTheme.COLOR_TEXT, false);
        }
    }

    private String lineString(FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        seq.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        return sb.toString();
    }

    private record Badge(Component text, int color) {
    }

    private List<Badge> headerBadges() {
        List<Badge> out = new ArrayList<>();
        StoreSide side;
        try {
            side = this.bridge.side(this::sideOf);
        } catch (RuntimeException e) {
            side = StoreSide.COMMON;
        }
        out.add(side == StoreSide.CLIENT
                ? new Badge(trC1("buildingbridges.configui.badge.client", "This client"), ConfigUiTheme.COLOR_MIXED)
                : new Badge(trC1("buildingbridges.configui.badge.server", "Server"), ConfigUiTheme.COLOR_ON));
        ApplyTiming t = this.bridge.timing();
        if (t != null && t != ApplyTiming.LIVE) {
            out.add(new Badge(ConfigUiText.timing(t), ConfigUiTheme.COLOR_WARN));
        }
        if (!this.bridge.isInfoOnly() && !this.editableAny) {
            out.add(new Badge(trC1("buildingbridges.configui.badge.read_only", "Read-only"), ConfigUiTheme.COLOR_DIM));
        }
        List<String> missing = this.missingMods();
        if (!missing.isEmpty()) {
            String list = missing.size() <= 2 ? String.join(", ", missing)
                    : String.join(", ", missing.subList(0, 2)) + " +" + (missing.size() - 2);
            out.add(new Badge(tr("needs", "Needs: %s", list), ConfigUiTheme.COLOR_ERROR));
        }
        return out;
    }

    private List<String> missingMods() {
        List<String> out = new ArrayList<>();
        for (String id : this.bridge.requiredMods()) {
            if (!this.modPresent(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private boolean modPresent(String id) {
        try {
            return this.session.isModPresent(id);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private List<Component> detailsTooltip() {
        List<Component> out = new ArrayList<>();
        if (this.summaryLines < this.summaryWrapped.size()) {
            Component s = ConfigUiText.bridgeSummary(this.bridge);
            if (s != null) {
                out.add(s);
            }
        }
        for (String n : this.bridge.notes()) {
            out.add(Component.literal("- " + n).withStyle(ChatFormatting.GRAY));
        }
        if (out.isEmpty()) {
            out.add(tr("details_tip", "Required mods, notes and what stays after turning the bridge off"));
        }
        out.add(tr("details_click", "Click for details").copy().withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    private void renderStatus(GuiGraphics g) {
        Component s = this.status;
        if (s == null) {
            return;
        }
        if (Util.getMillis() > this.statusUntil) {
            this.status = null;
            return;
        }
        String text = ConfigUiTheme.ellipsize(this.font, s.getString(), this.cw);
        g.drawString(this.font, text, this.x0, this.height - FOOTER_H - ConfigUiTheme.STATUS_RESERVE + 2, this.statusColor, false);
    }

    private void showInvalidStatus(int count) {
        this.setStatus(tr("invalid_block", "%s invalid value(s): fix them before saving", count),
                ConfigUiTheme.COLOR_ERROR, ERROR_MS);
        this.invalidStatusShown = true;
    }

    private void setStatus(Component text, int color, long durationMs) {
        this.status = text;
        this.statusColor = color;
        this.statusUntil = durationMs == STICKY ? STICKY : Util.getMillis() + durationMs;
        this.invalidStatusShown = false;
    }

    // =====================================================================================================
    // Info view
    // =====================================================================================================

    private List<InfoLine> buildInfoLines() {
        List<InfoLine> out = new ArrayList<>();
        int w = Math.max(40, this.cw - 8);
        Component summary = ConfigUiText.bridgeSummary(this.bridge);
        if (summary != null && !summary.getString().isBlank()) {
            this.addWrapped(out, summary, ConfigUiTheme.COLOR_TEXT, w);
            out.add(new InfoLine(FormattedCharSequence.EMPTY, 0));
        }
        MasterSpec spec = this.bridge.master();
        if (spec != null) {
            if (spec.mode() == MasterMode.NONE) {
                this.addWrapped(out, tr("info_always_on", "Always on: %s",
                        spec.note() == null ? "" : spec.note()), ConfigUiTheme.COLOR_ON, w);
            } else if (spec.mode() == MasterMode.ALL_OF) {
                this.addWrapped(out, tr("info_preset", "Master switch is a preset over %s options", spec.keys().size()),
                        ConfigUiTheme.COLOR_DIM, w);
            }
            if (spec.mode() != MasterMode.NONE && spec.note() != null && !spec.note().isBlank()) {
                this.addWrapped(out, Component.literal(spec.note()), ConfigUiTheme.COLOR_DIM, w);
            }
        }
        ApplyTiming t = this.bridge.timing();
        if (t != null && t != ApplyTiming.LIVE) {
            this.addWrapped(out, tr("takes_effect", "Takes effect: %s", ConfigUiText.timing(t).getString()), ConfigUiTheme.COLOR_WARN, w);
        }
        this.addMods(out, tr("info_required", "Required mods:"), this.bridge.requiredMods(), w);
        this.addMods(out, tr("info_optional", "Optional mods:"), this.bridge.optionalMods(), w);
        if (!this.bridge.notes().isEmpty()) {
            out.add(new InfoLine(FormattedCharSequence.EMPTY, 0));
            this.addWrapped(out, tr("info_notes", "Notes:"), ConfigUiTheme.COLOR_TEXT, w);
            for (String n : this.bridge.notes()) {
                this.addWrapped(out, Component.literal("- " + n), ConfigUiTheme.COLOR_DIM, w);
            }
        }
        if (!this.bridge.lastingEffects().isEmpty()) {
            out.add(new InfoLine(FormattedCharSequence.EMPTY, 0));
            this.addWrapped(out, tr("lasting_header", "Stays after turning off:"), ConfigUiTheme.COLOR_WARN, w);
            for (LastingEffect e : this.bridge.lastingEffects()) {
                this.addWrapped(out, Component.literal("- " + lastingText(e)), ConfigUiTheme.COLOR_DIM, w);
            }
        }
        if (!this.bridge.scopes().isEmpty()) {
            out.add(new InfoLine(FormattedCharSequence.EMPTY, 0));
            this.addWrapped(out, tr("info_files", "Config files:"), ConfigUiTheme.COLOR_TEXT, w);
            for (ScopeRef s : this.bridge.scopes()) {
                String side = this.sideOf(s.storeId()) == StoreSide.CLIENT
                        ? trC1("buildingbridges.configui.badge.client", "This client").getString()
                        : trC1("buildingbridges.configui.badge.server", "Server").getString();
                this.addWrapped(out, Component.literal("- " + this.displayFile(s.storeId()) + " (" + side + ")"),
                        ConfigUiTheme.COLOR_DIM, w);
            }
        }
        return out;
    }

    private void addMods(List<InfoLine> out, Component header, List<String> mods, int w) {
        if (mods == null || mods.isEmpty()) {
            return;
        }
        out.add(new InfoLine(FormattedCharSequence.EMPTY, 0));
        this.addWrapped(out, header, ConfigUiTheme.COLOR_TEXT, w);
        for (String id : mods) {
            boolean present = this.modPresent(id);
            Component line = present
                    ? tr("mod_present", "  [x] %s", id)
                    : tr("mod_absent", "  [ ] %s (not installed)", id);
            this.addWrapped(out, line, present ? ConfigUiTheme.COLOR_ON : ConfigUiTheme.COLOR_ERROR, w);
        }
    }

    private void addWrapped(List<InfoLine> out, Component c, int color, int w) {
        for (FormattedCharSequence s : this.font.split(c, w)) {
            out.add(new InfoLine(s, color));
        }
    }

    private int infoTop() {
        return this.listTop;
    }

    private int maxInfoScroll() {
        int visible = this.listBottom - this.infoTop() - 8;
        return Math.max(0, this.infoLines.size() * LINE_H - visible);
    }

    private void renderInfo(GuiGraphics g) {
        int top = this.infoTop();
        int bottom = this.listBottom;
        g.fill(this.x0 - 4, top - 2, this.x0 + this.cw + 4, bottom + 2, 0xA0000000);
        g.enableScissor(this.x0 - 4, top, this.x0 + this.cw + 4, bottom);
        int y = top + 4 - (int) this.infoScroll;
        for (InfoLine l : this.infoLines) {
            if (y + LINE_H >= top && y <= bottom) {
                g.drawString(this.font, l.text(), this.x0, y, l.color(), false);
            }
            y += LINE_H;
        }
        g.disableScissor();
        int max = this.maxInfoScroll();
        if (max > 0) {
            int h = bottom - top;
            int barH = Math.max(16, h * h / Math.max(1, h + max));
            int barY = top + (int) ((h - barH) * (this.infoScroll / max));
            int bx = this.x0 + this.cw + 1;
            g.fill(bx, top, bx + 3, bottom, 0xFF000000);
            g.fill(bx, barY, bx + 3, barY + barH, 0xFF808080);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return this.parent == null || this.parent.isPauseScreen();
    }

    /** Lookup for callers that only hold the identity (proof harness, tests). */
    public Optional<SettingsListWidget.Entry> entryFor(Object identity) {
        return this.list == null ? Optional.empty() : Optional.ofNullable(this.list.findByIdentity(identity));
    }
}
