package com.temog.notminelegacy.buildingbridges.client.configui;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.client.configui.net.ConfigSessions;
import com.temog.notminelegacy.buildingbridges.client.configui.settings.BridgeSettingsScreen;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.ConfigSession;
import com.temog.notminelegacy.buildingbridges.configui.EditPermission;
import com.temog.notminelegacy.buildingbridges.configui.catalog.BridgeCatalog;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeFilter;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeSwitch;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigEdit;
import com.temog.notminelegacy.buildingbridges.configui.model.EditError;
import com.temog.notminelegacy.buildingbridges.configui.model.EditResult;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.LastingEffect;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterKey;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterMode;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterState;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterView;
import com.temog.notminelegacy.buildingbridges.configui.model.PendingAction;
import com.temog.notminelegacy.buildingbridges.configui.model.SessionMode;
import com.temog.notminelegacy.buildingbridges.configui.model.StoreSide;
import com.temog.notminelegacy.buildingbridges.configui.model.SubmitStatus;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStore;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStores;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * The Building Bridges menu: every bridge in one searchable list, each with its master switch and a button into
 * its settings screen. Opened from the Mods list, the title/pause screen button or the key mapping.
 *
 * <p>State that must survive resize, child screens and snapshot updates (session, search text, group filter,
 * selection, scroll, in-flight requests, status line) lives in fields and is restored at the end of every
 * {@link #init()}. The session is opened once and closed only when the screen returns to its parent.
 */
public class BridgeListScreen extends Screen {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "buildingbridges.configui.";
    private static final long STATUS_MS = 6000L;
    private static final int FILTER_Y = 32, FILTER_H = 20, GROUP_W = 100, BANNER_H = 12, FOOTER_OFFSET = 26;

    private final Screen parent;

    // ---- state preserved across init() calls
    private ConfigSession session;
    private Runnable sessionListener;
    private boolean sessionClosed;
    private List<BridgeDef> bridges;
    private Component catalogError;
    private String searchText = "";
    private BridgeGroup groupFilter;
    private String selectedId;
    private double scroll;
    private boolean searchFocused;
    private final Set<String> inFlight = new HashSet<>();
    private boolean bulkInFlight;
    private Component status;
    private int statusColor = ConfigUiTheme.COLOR_ERROR;
    private long statusUntil;
    private boolean dirtyWhileHidden;
    private boolean rowsDirty;
    /** Set just before this screen opens one of its own child screens, so removed() keeps the session. */
    private boolean openingChild;
    /** The session was released because another screen replaced this one; init() reopens it if shown again. */
    private boolean released;

    // ---- rebuilt by init()
    private int cw, left;
    /** bannerWanted: pending actions exist. bannerShown: there was room to draw them above the list. */
    private boolean bannerWanted, bannerShown;
    /** Banner text row: under the filter row, which is two rows tall when the group button stacks. */
    private int bannerY = FILTER_Y + FILTER_H + 3;
    private Component bannerText;
    private Component bannerFull;
    private EditBox search;
    private Button groupButton, enableAll, disableAll, done;
    private BridgeListWidget list;
    private final List<BridgeListWidget.RowModel> shownModels = new ArrayList<>();
    private int onCount;

    public BridgeListScreen(Screen parent) {
        super(ConfigUiText.tr(P + "list.title", "Building Bridges"));
        this.parent = parent;
    }

    // ================================================================= lifecycle

    @Override
    protected void init() {
        // Keep the old list's scroll when init() runs again (resize, return from a child, banner change).
        if (list != null) scroll = list.getScrollAmount();
        if (search != null) searchFocused = search.isFocused();

        openSessionOnce();
        loadCatalogOnce();

        cw = ConfigUiTheme.contentWidth(width);
        left = (width - cw) / 2;

        // Filter row. On narrow windows the group button gets its own row under the search box.
        int groupW = Math.min(GROUP_W, Math.max(40, cw / 3));
        boolean stackFilter = cw - groupW - ConfigUiTheme.GAP < 80;
        int searchW = stackFilter ? cw : cw - groupW - ConfigUiTheme.GAP;
        search = new EditBox(font, left, FILTER_Y, Math.max(20, searchW), FILTER_H,
                ConfigUiText.tr(P + "list.search", "Search bridges or mods"));
        search.setMaxLength(128);
        search.setHint(ConfigUiText.tr(P + "list.search", "Search bridges or mods").copy()
                .withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(searchText);
        search.setResponder(s -> {
            if (!s.equals(searchText)) {
                searchText = s;
                rebuildRows(false);
            }
        });
        addRenderableWidget(search);

        int groupY = stackFilter ? FILTER_Y + FILTER_H + 2 : FILTER_Y;
        groupButton = Button.builder(ConfigUiText.group(groupFilter), b -> cycleGroup())
                .bounds(stackFilter ? left : left + cw - groupW, groupY, stackFilter ? cw : groupW, FILTER_H)
                .tooltip(Tooltip.create(ConfigUiText.tr(P + "list.group_tip",
                        "Show one group of bridges. Shift-click goes back.")))
                .build();
        addRenderableWidget(groupButton);

        // Optional pending-action banner pushes the list down.
        int top = groupY + FILTER_H + 2;
        bannerY = groupY + FILTER_H + 3;
        int bottom = height - 32 - ConfigUiTheme.STATUS_RESERVE;
        Set<PendingAction> pending = pendingActions();
        bannerWanted = !pending.isEmpty();
        // On a short window the banner moves to the status line instead of pushing the list over the footer.
        bannerShown = bannerWanted && bottom - (top + BANNER_H) >= ConfigUiTheme.ROW_HEIGHT;
        if (bannerWanted) {
            Component acts = ConfigUiText.actions(pending);
            bannerFull = ConfigUiText.tr(P + "list.banner", "Some changes may need: %s", acts);
            bannerText = Component.literal(ConfigUiTheme.ellipsize(font, bannerFull.getString(), cw));
            if (bannerShown) top += BANNER_H;
            else if (status == null || Util.getMillis() >= statusUntil) setStatus(bannerFull, ConfigUiTheme.COLOR_WARN);
        } else {
            bannerFull = null;
            bannerText = null;
        }

        // Never past the footer: on very short windows the list shrinks instead.
        list = new BridgeListWidget(this, minecraft, width, height, top, Math.max(top, bottom), cw);
        addWidget(list);

        // Footer.
        int footerY = height - FOOTER_OFFSET;
        Component[] labels = {
                ConfigUiText.tr(P + "common.enable_all", "Enable all shown"),
                ConfigUiText.tr(P + "common.disable_all", "Disable all shown"),
                ConfigUiText.tr(P + "common.done", "Done")};
        int[] bw = ConfigUiTheme.buttonWidths(font, labels, cw, 4);
        enableAll = addRenderableWidget(Button.builder(labels[0],
                b -> askBulk(true)).bounds(left, footerY, bw[0], 20).build());
        disableAll = addRenderableWidget(Button.builder(labels[1],
                b -> askBulk(false)).bounds(left + bw[0] + 4, footerY, bw[1], 20).build());
        done = addRenderableWidget(Button.builder(labels[2],
                b -> onClose()).bounds(left + bw[0] + bw[1] + 8, footerY, bw[2], 20).build());

        rebuildRows(true);
        dirtyWhileHidden = false;

        if (searchFocused) setInitialFocus(search);
    }

    private void openSessionOnce() {
        if (released) {
            // shown again after another screen replaced it: start a fresh session
            released = false;
            sessionClosed = false;
            session = null;
            sessionListener = null;
        }
        if (session != null || sessionClosed) return;
        try {
            session = ConfigSessions.open();
            sessionListener = () -> runOnMain(this::onSessionChanged);
            session.addListener(sessionListener);
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("[BuildingBridges] could not open a config session", e);
            session = null;
            setStatus(ConfigUiText.tr(P + "list.session_failed", "Could not read the settings: %s", String.valueOf(e.getMessage())),
                    ConfigUiTheme.COLOR_ERROR);
        }
    }

    private void loadCatalogOnce() {
        if (bridges != null) return;
        try {
            List<BridgeDef> all = BridgeCatalog.get().bridges();
            bridges = all == null ? List.of() : List.copyOf(all);
            catalogError = null;
        } catch (RuntimeException | LinkageError e) {
            LOG.error("[BuildingBridges] could not build the bridge catalog", e);
            bridges = List.of();
            catalogError = ConfigUiText.tr(P + "list.catalog_error", "Could not load the bridge list: %s",
                    String.valueOf(e.getMessage()));
        }
    }

    /** Called (on the main thread) after a snapshot, mirror or commit. */
    private void onSessionChanged() {
        if (sessionClosed) return;
        if (minecraft == null || minecraft.screen != this) {
            dirtyWhileHidden = true; // init() rebuilds when this screen is shown again
            return;
        }
        boolean wantBanner = !pendingActions().isEmpty();
        if (wantBanner != bannerWanted) {
            rebuildWidgets();
        } else {
            if (bannerShown) {
                bannerFull = ConfigUiText.tr(P + "list.banner", "Some changes may need: %s",
                        ConfigUiText.actions(pendingActions()));
                bannerText = Component.literal(ConfigUiTheme.ellipsize(font, bannerFull.getString(), cw));
            }
            rebuildRows(true);
        }
    }

    @Override
    public void tick() {
        if (search != null) search.tick();
        if (dirtyWhileHidden && minecraft != null && minecraft.screen == this) {
            dirtyWhileHidden = false;
            onSessionChanged();
        }
        flushRows();
    }

    @Override
    public void removed() {
        // Runs whenever another screen replaces this one. Our own children (settings, confirm) return here, so
        // the session stays open for them; any other screen (death, disconnect, another mod) releases it.
        if (list != null) scroll = list.getScrollAmount();
        if (openingChild) {
            openingChild = false;
            return;
        }
        if (!sessionClosed) {
            closeSession();
            released = true;
        }
    }

    /** Opens a child screen that returns here, keeping the session open across it. */
    private void openChild(Screen child) {
        openingChild = true;
        try {
            minecraft.setScreen(child);
        } finally {
            openingChild = false;
        }
    }

    @Override
    public void onClose() {
        closeSession();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    private void closeSession() {
        if (sessionClosed) return;
        sessionClosed = true;
        if (session != null) {
            try {
                if (sessionListener != null) session.removeListener(sessionListener);
                session.close();
            } catch (RuntimeException e) {
                LOG.warn("[BuildingBridges] error while closing the config session", e);
            }
        }
    }

    // ================================================================= rows

    private void rebuildRows(boolean keepScroll) {
        if (list == null) return;
        double keep = keepScroll ? list.getScrollAmount() : 0;
        if (keepScroll && list.children().isEmpty()) keep = scroll;

        List<BridgeDef> all = bridges == null ? List.of() : bridges;
        List<BridgeDef> shown;
        try {
            shown = new ArrayList<>(BridgeFilter.filter(all, searchText, groupFilter,
                    d -> ConfigUiText.bridgeName(d).getString()));
        } catch (RuntimeException e) {
            LOG.warn("[BuildingBridges] bridge filter failed", e);
            shown = new ArrayList<>(all);
        }
        shown.sort(Comparator.comparingInt((BridgeDef d) -> d.group() == null ? Integer.MAX_VALUE : d.group().ordinal()));

        Map<BridgeGroup, Integer> perGroup = new EnumMap<>(BridgeGroup.class);
        for (BridgeDef d : shown) if (d.group() != null) perGroup.merge(d.group(), 1, Integer::sum);
        boolean headers = groupFilter == null && perGroup.size() > 1;

        Context ctx = new Context();
        shownModels.clear();
        onCount = 0;
        List<BridgeListWidget.Row> rows = new ArrayList<>();
        BridgeGroup current = null;
        boolean first = true;
        for (BridgeDef d : shown) {
            if (headers && (first || d.group() != current)) {
                current = d.group();
                Component label = ConfigUiText.group(current).copy().append(" (" + perGroup.getOrDefault(current, 0) + ")");
                rows.add(new BridgeListWidget.HeaderRow(label));
            }
            first = false;
            BridgeListWidget.RowModel m = buildModel(d, ctx);
            shownModels.add(m);
            if (m.configured() == MasterState.ON) onCount++;
            rows.add(list.new BridgeRow(m));
        }
        BridgeListWidget.FocusMemo focus = list.captureFocus();
        list.setRows(rows);
        list.setScrollAmount(keep);
        list.restoreFocus(focus);
        scroll = list.getScrollAmount();
        if (selectedId != null && shownModels.stream().noneMatch(m -> m.def().id().equals(selectedId))) {
            selectedId = null;
        }
        list.selectById(selectedId);
        updateFooterState();
    }

    /** Per-rebuild caches so a 60-row rebuild asks the session each question once. */
    private final class Context {
        final Set<PendingAction> pending = pendingActions();
        final Map<StoreSide, EditPermission> perms = new EnumMap<>(StoreSide.class);
        final Function<String, StoreSide> storeSides = BridgeListScreen::storeSide;

        EditPermission permission(StoreSide side) {
            return perms.computeIfAbsent(side, s -> {
                if (session == null) return EditPermission.OFFLINE;
                try {
                    EditPermission p = session.permission(s);
                    return p == null ? EditPermission.LOADING : p;
                } catch (RuntimeException e) {
                    return EditPermission.LOADING;
                }
            });
        }
    }

    private BridgeListWidget.RowModel buildModel(BridgeDef d, Context ctx) {
        StoreSide side = sideOf(d, ctx);
        boolean canToggle = safe(() -> BridgeSwitch.canToggle(d), false);
        MasterView view = session == null ? null : safe(() -> session.master(d), null);
        MasterState configured = view == null || view.configured() == null ? MasterState.UNAVAILABLE : view.configured();
        if (!canToggle) configured = MasterState.NONE;
        EditPermission perm = ctx.permission(side);
        // Before the first server snapshot nothing is known yet: no "Unavailable"/"Needs" noise, just "Loading".
        boolean loading = perm == EditPermission.LOADING;
        MasterSpec master = d.master();

        List<String> missing = new ArrayList<>();
        if (!loading) {
            for (String mod : nonNull(d.requiredMods())) {
                boolean present = session == null || safe(() -> session.isModPresent(mod), true);
                if (!present) missing.add(mod);
            }
        }
        boolean masterStoreOk = true;
        if (canToggle && master != null && session != null) {
            for (MasterKey mk : nonNull(master.keys())) {
                String storeId = mk.key().storeId();
                if (!safe(() -> session.isStoreAvailable(storeId), false)) masterStoreOk = false;
            }
        }
        boolean unavailable = canToggle && !loading && (configured == MasterState.UNAVAILABLE || !masterStoreOk);
        boolean pending = inFlight.contains(d.id());
        boolean editable = perm == EditPermission.EDITABLE;
        boolean toggleEnabled = canToggle && editable && !unavailable && !pending && !bulkInFlight;

        // ---- badges (in priority order; the row shows as many as fit, the tooltip shows all)
        List<BridgeListWidget.Badge> badges = new ArrayList<>();
        if (!missing.isEmpty()) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.needs_mods", "Needs: %s", shortMods(missing)),
                    ConfigUiTheme.COLOR_WARN));
        }
        if (!canToggle) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.always_on", "Always on"), ConfigUiTheme.COLOR_DIM));
        }
        if (loading && canToggle) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.loading", "Loading..."), ConfigUiTheme.COLOR_DIM));
        }
        Component masterExtra = canToggle && !loading ? ConfigUiText.masterBadge(view, untilFor(d, ctx.pending)) : null;
        if (masterExtra != null) {
            int c = view != null && view.awaitingAction() ? ConfigUiTheme.COLOR_WARN : ConfigUiTheme.COLOR_DIM;
            badges.add(new BridgeListWidget.Badge(masterExtra, c));
        }
        if (canToggle && configured == MasterState.MIXED) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.mixed", "Mixed"), ConfigUiTheme.COLOR_MIXED));
        }
        if (unavailable) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.unavailable", "Unavailable"), ConfigUiTheme.COLOR_ERROR));
        }
        if (pending) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.pending", "Saving..."), ConfigUiTheme.COLOR_DIM));
        }
        ApplyTiming timing = d.timing();
        if (timing != null && timing.needsAction()) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.timing(timing), ConfigUiTheme.COLOR_DIM));
        }
        if (side == StoreSide.CLIENT) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.client", "Client"), ConfigUiTheme.COLOR_DIM));
        }
        if (canToggle && !editable && !unavailable) {
            badges.add(new BridgeListWidget.Badge(ConfigUiText.tr(P + "badge.read_only", "Read-only"), ConfigUiTheme.COLOR_DIM));
        }

        Component name = ConfigUiText.bridgeName(d);
        List<Component> tooltip = rowTooltip(d, name, badges, missing, master);
        Component toggleTip = canToggle ? toggleTooltip(d, configured, perm, unavailable, pending, master) : null;

        Component buttonLabel = null, buttonTip = null;
        boolean hasScopes = !nonNull(d.scopes()).isEmpty();
        if (hasScopes && !d.isInfoOnly()) {
            buttonLabel = ConfigUiText.tr(P + "common.settings", "Settings");
            buttonTip = ConfigUiText.tr(P + "list.settings_tip", "Open this bridge's settings");
        } else {
            buttonLabel = ConfigUiText.tr(P + "common.info", "Info");
            buttonTip = ConfigUiText.tr(P + "list.info_tip", "About this bridge");
        }

        boolean dimmed = !missing.isEmpty() || unavailable;
        return new BridgeListWidget.RowModel(d, name, ConfigUiIcons.stack(d.iconItem()), dimmed,
                canToggle, toggleEnabled, pending, configured, List.copyOf(badges), List.copyOf(tooltip), toggleTip,
                buttonLabel, buttonTip);
    }

    private List<Component> rowTooltip(BridgeDef d, Component name, List<BridgeListWidget.Badge> badges,
                                       List<String> missing, MasterSpec master) {
        List<Component> t = new ArrayList<>();
        t.add(name.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        Component summary = ConfigUiText.bridgeSummary(d);
        if (!summary.getString().isBlank()) t.add(summary.copy().withStyle(ChatFormatting.GRAY));
        if (d.group() != null) {
            t.add(ConfigUiText.tr(P + "list.tip_group", "Group: %s", ConfigUiText.group(d.group())).copy()
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!badges.isEmpty()) {
            MutableComponent line = Component.empty();
            boolean first = true;
            for (BridgeListWidget.Badge b : badges) {
                if (!first) line.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY));
                first = false;
                line.append(Component.literal(b.text().getString()).withStyle(s -> s.withColor(b.color() & 0xFFFFFF)));
            }
            t.add(line);
        }
        if (!missing.isEmpty()) {
            t.add(ConfigUiText.tr(P + "list.needs_tip", "Needs these mods to act: %s", String.join(", ", missing)).copy()
                    .withStyle(ChatFormatting.GOLD));
            t.add(ConfigUiText.tr(P + "list.missing_note", "Settings can still be changed ahead of time.").copy()
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        List<String> optional = nonNull(d.optionalMods());
        if (!optional.isEmpty()) {
            t.add(ConfigUiText.tr(P + "list.optional_tip", "Works with: %s", String.join(", ", optional)).copy()
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (master != null && master.note() != null && !master.note().isBlank()) {
            t.add(Component.literal(master.note()).withStyle(ChatFormatting.YELLOW));
        }
        List<LastingEffect> lasting = nonNull(d.lastingEffects());
        if (!lasting.isEmpty()) {
            t.add(ConfigUiText.tr(P + "list.lasting_header", "Stays even when off:").copy().withStyle(ChatFormatting.GOLD));
            for (LastingEffect e : lasting) {
                if (e == null || e.english() == null) continue;
                String suffix = !e.permanent() && e.undoneBy() != null
                        ? " (" + ConfigUiText.untilTiming(e.undoneBy()).getString() + ")" : "";
                t.add(Component.literal("- " + e.english() + suffix).withStyle(ChatFormatting.GRAY));
            }
        }
        List<String> notes = nonNull(d.notes());
        if (!notes.isEmpty()) {
            t.add(ConfigUiText.tr(P + "list.notes_header", "Notes:").copy().withStyle(ChatFormatting.DARK_AQUA));
            for (String n : notes) if (n != null && !n.isBlank()) t.add(Component.literal("- " + n).withStyle(ChatFormatting.GRAY));
        }
        t.add(Component.literal(d.id()).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        return t;
    }

    private Component toggleTooltip(BridgeDef d, MasterState configured, EditPermission perm, boolean unavailable,
                                    boolean pending, MasterSpec master) {
        MutableComponent tip;
        if (pending || bulkInFlight) {
            tip = ConfigUiText.tr(P + "badge.pending", "Saving...").copy();
        } else if (unavailable) {
            tip = ConfigUiText.tr(P + "list.unavailable_tip", "This bridge's settings file is not available here.").copy();
        } else if (perm == EditPermission.NOT_OP) {
            tip = ConfigUiText.tr(P + "list.no_permission", "You need operator permission to change server settings.").copy();
        } else if (perm == EditPermission.LOADING) {
            tip = ConfigUiText.tr(P + "list.loading", "Server settings are still loading.").copy();
        } else if (perm == EditPermission.OFFLINE) {
            tip = ConfigUiText.tr(P + "list.offline", "Not connected to the server.").copy();
        } else if (configured == MasterState.MIXED) {
            tip = ConfigUiText.tr(P + "list.toggle_mixed", "Some parts are on and some are off. Click to turn everything on.").copy();
        } else if (configured == MasterState.ON) {
            tip = ConfigUiText.tr(P + "list.toggle_on", "On. Click to turn this bridge off.").copy();
        } else {
            tip = ConfigUiText.tr(P + "list.toggle_off", "Off. Click to turn this bridge on.").copy();
        }
        if (master != null && master.mode() == MasterMode.ALL_OF) {
            tip.append("\n").append(ConfigUiText.tr(P + "list.preset_note",
                    "This switch is a preset: it sets several options at once."));
        }
        ApplyTiming t = master == null ? null : master.timing();
        if (t != null && t.needsAction()) {
            tip.append("\n").append(ConfigUiText.tr(P + "tooltip.timing", "Takes effect: %s", ConfigUiText.timing(t)));
        }
        return tip;
    }

    /** "restart" / "server restart" from the master keys' pending actions, else from the master timing. */
    private Component untilFor(BridgeDef d, Set<PendingAction> pending) {
        MasterSpec m = d.master();
        if (m == null) return null;
        Set<KeyRef> keys = new HashSet<>();
        for (MasterKey mk : nonNull(m.keys())) if (mk != null) keys.add(mk.key());
        List<PendingAction> mine = new ArrayList<>();
        for (PendingAction a : pending) if (a != null && keys.contains(a.key())) mine.add(a);
        if (!mine.isEmpty()) return ConfigUiText.untilActions(mine);
        return ConfigUiText.untilTiming(m.timing());
    }

    private StoreSide sideOf(BridgeDef d, Context ctx) {
        try {
            StoreSide s = d.side(ctx.storeSides);
            return s == null ? StoreSide.COMMON : s;
        } catch (RuntimeException e) {
            return StoreSide.COMMON;
        }
    }

    private static StoreSide storeSide(String storeId) {
        try {
            Optional<ConfigStore> s = ConfigStores.get(storeId);
            return s.map(ConfigStore::side).orElse(StoreSide.COMMON);
        } catch (RuntimeException e) {
            return StoreSide.COMMON;
        }
    }

    private static String shortMods(List<String> mods) {
        if (mods.size() <= 2) return String.join(", ", mods);
        return mods.get(0) + ", " + mods.get(1) + " +" + (mods.size() - 2);
    }

    private Set<PendingAction> pendingActions() {
        if (session == null) return Set.of();
        try {
            Set<PendingAction> s = session.pendingActions();
            return s == null ? Set.of() : s;
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    private void updateFooterState() {
        boolean canAct = session != null && !bulkInFlight && shownModels.stream().anyMatch(BridgeListWidget.RowModel::toggleEnabled);
        if (enableAll != null) enableAll.active = canAct;
        if (disableAll != null) disableAll.active = canAct;
    }

    // ================================================================= actions

    /** Selection is owned by the screen (vanilla clears the list's selection when it loses focus). */
    String selectedId() {
        return selectedId;
    }

    void onRowSelected(String id) {
        selectedId = id;
    }

    /** Called by a row's switch after it flipped itself. Submits immediately (the list has no draft). */
    void onToggle(BridgeDef d, boolean on) {
        selectedId = d.id();
        // Runs inside the row's click/key handler: never rebuild rows here, only mark them dirty.
        if (session == null || sessionClosed || inFlight.contains(d.id()) || bulkInFlight) {
            markRowsDirty(); // restores the switch's real state
            return;
        }
        List<ConfigEdit> edits;
        try {
            edits = BridgeSwitch.setEdits(d, on, session.values());
        } catch (RuntimeException e) {
            LOG.warn("[BuildingBridges] could not build master edits for {}", d.id(), e);
            setStatus(ConfigUiText.tr(P + "list.unknown_error", "Something went wrong: %s", String.valueOf(e.getMessage())),
                    ConfigUiTheme.COLOR_ERROR);
            markRowsDirty();
            return;
        }
        if (edits == null || edits.isEmpty()) {
            markRowsDirty();
            return;
        }
        submit(edits, List.of(d.id()), false);
    }

    void openSettings(BridgeDef d) {
        if (d == null || minecraft == null) return;
        selectedId = d.id();
        if (session == null) {
            setStatus(ConfigUiText.tr(P + "list.no_session", "Settings are not available right now."), ConfigUiTheme.COLOR_ERROR);
            return;
        }
        if (list != null) scroll = list.getScrollAmount();
        try {
            openChild(new BridgeSettingsScreen(this, session, d));
        } catch (RuntimeException | LinkageError e) {
            LOG.error("[BuildingBridges] could not open settings for {}", d.id(), e);
            minecraft.setScreen(this);
            setStatus(ConfigUiText.tr(P + "list.open_failed", "Could not open settings: %s", String.valueOf(e.getMessage())),
                    ConfigUiTheme.COLOR_ERROR);
        }
    }

    private void cycleGroup() {
        BridgeGroup[] all = BridgeGroup.values();
        int idx = groupFilter == null ? -1 : groupFilter.ordinal();
        int next = hasShiftDown() ? idx - 1 : idx + 1;
        if (next < -1) next = all.length - 1;
        if (next >= all.length) next = -1;
        groupFilter = next < 0 ? null : all[next];
        if (groupButton != null) groupButton.setMessage(ConfigUiText.group(groupFilter));
        rebuildRows(false);
    }

    private void askBulk(boolean on) {
        if (session == null || bulkInFlight || minecraft == null) return;
        MasterState target = on ? MasterState.ON : MasterState.OFF;
        List<BridgeDef> targets = new ArrayList<>();
        int client = 0, world = 0;
        boolean restart = false;
        Context ctx = new Context();
        for (BridgeListWidget.RowModel m : shownModels) {
            if (!m.toggleEnabled() || m.configured() == target) continue;
            BridgeDef d = m.def();
            targets.add(d);
            if (sideOf(d, ctx) == StoreSide.CLIENT) client++;
            else world++;
            ApplyTiming t = d.master() == null ? null : d.master().timing();
            if (t == ApplyTiming.RESTART || d.timing() == ApplyTiming.RESTART) restart = true;
        }
        if (targets.isEmpty()) {
            setStatus(ConfigUiText.tr(P + "list.bulk_none", "Nothing to change in the shown bridges."), ConfigUiTheme.COLOR_DIM);
            return;
        }
        int n = targets.size();
        Component title = on
                ? ConfigUiText.tr(P + "list.bulk_enable_title", "Enable %s bridges?", n)
                : ConfigUiText.tr(P + "list.bulk_disable_title", "Disable %s bridges?", n);
        MutableComponent msg = Component.empty();
        if (client > 0 && world > 0) {
            msg.append(ConfigUiText.tr(P + "list.bulk_split", "%s world, %s this client.", world, client));
        } else if (client > 0) {
            msg.append(ConfigUiText.tr(P + "list.bulk_client_only", "All on this client."));
        }
        if (restart) {
            if (!msg.getString().isEmpty()) msg.append(" ");
            msg.append(ConfigUiText.tr(P + "list.bulk_restart", "Some changes may need a restart."));
        }
        List<String> ids = new ArrayList<>();
        for (BridgeDef d : targets) ids.add(d.id());
        if (list != null) scroll = list.getScrollAmount();
        openChild(new ConfirmScreen(ok -> {
            minecraft.setScreen(this);
            if (ok) runBulk(ids, on);
        }, title, msg));
    }

    private void runBulk(List<String> ids, boolean on) {
        if (session == null || sessionClosed) return;
        List<ConfigEdit> edits = new ArrayList<>();
        List<String> touched = new ArrayList<>();
        Set<KeyRef> seen = new LinkedHashSet<>();
        for (String id : ids) {
            BridgeDef d = findBridge(id);
            if (d == null || !BridgeSwitch.canToggle(d)) continue;
            try {
                // Recompute from current values: the snapshot may have changed while the dialog was open.
                List<ConfigEdit> e = BridgeSwitch.setEdits(d, on, session.values());
                if (e == null || e.isEmpty()) continue;
                boolean dup = false;
                for (ConfigEdit ce : e) if (seen.contains(ce.key())) dup = true;
                if (dup) {
                    // Two bridges sharing a master key: the first one already covers it.
                    for (ConfigEdit ce : e) if (seen.add(ce.key())) edits.add(ce);
                } else {
                    for (ConfigEdit ce : e) seen.add(ce.key());
                    edits.addAll(e);
                }
                touched.add(id);
            } catch (RuntimeException ex) {
                LOG.warn("[BuildingBridges] could not build master edits for {}", id, ex);
            }
        }
        if (edits.isEmpty()) {
            setStatus(ConfigUiText.tr(P + "list.bulk_none", "Nothing to change in the shown bridges."), ConfigUiTheme.COLOR_DIM);
            markRowsDirty();
            return;
        }
        submit(edits, touched, true);
    }

    private BridgeDef findBridge(String id) {
        if (bridges == null) return null;
        for (BridgeDef d : bridges) if (d.id().equals(id)) return d;
        return null;
    }

    private void submit(List<ConfigEdit> edits, List<String> ids, boolean bulk) {
        CompletableFuture<EditResult> future;
        inFlight.addAll(ids);
        if (bulk) bulkInFlight = true;
        try {
            future = session.submit(List.copyOf(edits));
        } catch (RuntimeException e) {
            inFlight.removeAll(ids);
            if (bulk) bulkInFlight = false;
            LOG.warn("[BuildingBridges] config submit failed", e);
            setStatus(ConfigUiText.tr(P + "list.unknown_error", "Something went wrong: %s", String.valueOf(e.getMessage())),
                    ConfigUiTheme.COLOR_ERROR);
            markRowsDirty();
            return;
        }
        markRowsDirty();
        if (future == null) {
            runOnMain(() -> onSubmitDone(ids, bulk, edits, null, null));
            return;
        }
        future.whenComplete((res, err) -> runOnMain(() -> onSubmitDone(ids, bulk, edits, res, err)));
    }

    private void onSubmitDone(List<String> ids, boolean bulk, List<ConfigEdit> edits, EditResult res, Throwable err) {
        inFlight.removeAll(ids);
        if (bulk) bulkInFlight = false;
        if (sessionClosed) return;

        if (err != null || res == null) {
            String why = err == null ? "no result" : String.valueOf(err.getMessage());
            setStatus(ConfigUiText.tr(P + "list.unknown_error", "Something went wrong: %s", why), ConfigUiTheme.COLOR_ERROR);
        } else if (res.status() == SubmitStatus.APPLIED) {
            reportApplied(res, bulk);
        } else if (res.status() == SubmitStatus.PARTIAL) {
            int applied = res.applied() == null ? 0 : res.applied().size();
            MutableComponent c = ConfigUiText.tr(P + "status.partial",
                    "Only some changes were saved (%s of %s). The rest are still marked.", applied, edits.size()).copy();
            List<EditError> errors = res.errors() == null ? List.of() : res.errors();
            if (!errors.isEmpty()) c.append(" ").append(ConfigUiText.error(errors.get(0)));
            setStatus(c, ConfigUiTheme.COLOR_ERROR);
        } else {
            List<EditError> errors = res.errors() == null ? List.of() : res.errors();
            MutableComponent c = errors.isEmpty()
                    ? ConfigUiText.tr(P + "error.save_failed", "Could not save").copy()
                    : ConfigUiText.error(errors.get(0)).copy();
            if (errors.size() > 1) c.append(ConfigUiText.tr(P + "list.more_errors", " (+%s more)", errors.size() - 1));
            setStatus(c, ConfigUiTheme.COLOR_ERROR);
        }

        if (minecraft != null && minecraft.screen == this) onSessionChanged();
        else dirtyWhileHidden = true;
    }

    private void reportApplied(EditResult res, boolean bulk) {
        Set<PendingAction> acts = res.actions() == null ? Set.of() : res.actions();
        Component perSide = bulk ? perSideLine(res) : null;
        if (!acts.isEmpty()) {
            MutableComponent c = ConfigUiText.tr(P + "list.saved_actions", "Saved. Some changes may need: %s",
                    ConfigUiText.actions(acts)).copy();
            if (perSide != null) c.append(" ").append(perSide);
            setStatus(c, ConfigUiTheme.COLOR_WARN);
        } else if (res.worstTiming() != null && res.worstTiming().needsAction()) {
            MutableComponent c = ConfigUiText.tr(P + "list.saved_timing", "Saved. Takes effect: %s",
                    ConfigUiText.timing(res.worstTiming())).copy();
            if (perSide != null) c.append(" ").append(perSide);
            setStatus(c, ConfigUiTheme.COLOR_DIM);
        } else if (perSide != null) {
            setStatus(perSide, ConfigUiTheme.COLOR_DIM);
        }
    }

    /** "World: applied 12. This client: applied 3." when a bulk change touched both sides, else null. */
    private Component perSideLine(EditResult res) {
        if (res.applied() == null || res.applied().isEmpty()) return null;
        int client = 0, world = 0;
        for (KeyRef k : res.applied()) {
            if (k != null && storeSide(k.storeId()) == StoreSide.CLIENT) client++;
            else world++;
        }
        if (client == 0 || world == 0) {
            return ConfigUiText.tr(P + "status.applied_count", "Applied %s changes.", client + world);
        }
        return ConfigUiText.tr(P + "status.per_side", "World: %s. This client: %s.",
                ConfigUiText.tr(P + "status.applied", "applied %s", world),
                ConfigUiText.tr(P + "status.applied", "applied %s", client));
    }

    private void setStatus(Component text, int color) {
        status = text;
        statusColor = color;
        statusUntil = Util.getMillis() + STATUS_MS;
    }

    /**
     * Always queues (never runs inline): session callbacks and completed futures can fire synchronously inside a
     * row's click handler, and rebuilding the rows there would leave vanilla focusing a dead entry.
     */
    private static void runOnMain(Runnable r) {
        Minecraft.getInstance().tell(r);
    }

    /** Rebuild the rows at the next render or tick, outside any input handler. */
    private void markRowsDirty() {
        rowsDirty = true;
    }

    private void flushRows() {
        if (rowsDirty && list != null) {
            rowsDirty = false;
            rebuildRows(true);
        }
    }

    // ================================================================= input

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean searchHasFocus = search != null && search.isFocused();
        if (key == GLFW.GLFW_KEY_F && hasControlDown()) {
            if (search != null) {
                setFocused(search);
                search.setFocused(true);
            }
            return true;
        }
        // Up/Down move the selection only from the list, the search box or nothing focused; on a button they
        // keep vanilla focus navigation.
        boolean listKeys = getFocused() == null || getFocused() == list || searchHasFocus;
        if ((key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) && listKeys && list != null) {
            list.selectById(selectedId);
            list.moveSelection(key == GLFW.GLFW_KEY_UP ? -1 : 1);
            String id = list.selectedId();
            if (id != null) selectedId = id;
            setFocused(list);
            return true;
        }
        if (searchHasFocus && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            // Enter in the search box jumps into the results.
            if (list != null) {
                list.selectById(selectedId);
                list.selectFirstIfNone();
                String id = list.selectedId();
                if (id != null) selectedId = id;
                setFocused(list);
            }
            return true;
        }
        if (super.keyPressed(key, scan, mods)) return true;
        if (searchHasFocus || list == null) return false;
        BridgeListWidget.BridgeRow row = selectedRow();
        if (row == null) return false;
        if (key == GLFW.GLFW_KEY_SPACE) {
            row.pressToggle();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (row.canOpen()) openSettings(row.model().def());
            return true;
        }
        return false;
    }

    private BridgeListWidget.BridgeRow selectedRow() {
        if (list == null || selectedId == null) return null;
        for (BridgeListWidget.BridgeRow r : list.bridgeRows()) {
            if (selectedId.equals(r.model().def().id())) return r;
        }
        return null;
    }

    // ================================================================= render

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        flushRows();
        renderBackground(g);
        if (list != null) list.render(g, mouseX, mouseY, partialTick);

        // Header.
        g.drawCenteredString(font, title, width / 2, 8, ConfigUiTheme.COLOR_TEXT);
        if (list != null && bridges != null && !bridges.isEmpty()) {
            String count = ConfigUiText.tr(P + "list.count", "%s shown, %s on", shownModels.size(), onCount).getString();
            int titleRight = width / 2 + font.width(title) / 2 + 8;
            int cx = left + cw - font.width(count);
            if (cx > titleRight) g.drawString(font, count, cx, 8, ConfigUiTheme.COLOR_FAINT, false);
        }
        Component mode = modeLine();
        g.drawCenteredString(font, ConfigUiTheme.ellipsize(font, mode.getString(), cw), width / 2, 20, ConfigUiTheme.COLOR_DIM);

        if (bannerShown && bannerText != null) {
            int by = bannerY;
            g.drawString(font, bannerText, left, by, ConfigUiTheme.COLOR_WARN, true);
            if (bannerFull != null && mouseY >= by - 1 && mouseY < by + 10 && mouseX >= left && mouseX < left + cw
                    && !bannerFull.getString().equals(bannerText.getString())) {
                setTooltipForNextRenderPass(ConfigUiText.wrap(font, List.of(bannerFull), 260));
            }
        }

        // Empty state.
        if (list != null && list.bridgeRowCount() == 0) {
            Component empty = catalogError != null ? catalogError
                    : ConfigUiText.tr(P + "list.empty", "No bridges match your search.");
            int midY = (list.getTop() + list.getBottom()) / 2 - 4;
            int color = catalogError != null ? ConfigUiTheme.COLOR_ERROR : ConfigUiTheme.COLOR_DIM;
            g.drawCenteredString(font, ConfigUiTheme.ellipsize(font, empty.getString(), cw), width / 2, midY, color);
        }

        // Status line (always inside its reserved strip above the footer).
        if (status != null && Util.getMillis() < statusUntil) {
            int sy = height - FOOTER_OFFSET - ConfigUiTheme.STATUS_RESERVE + 2;
            String s = ConfigUiTheme.ellipsize(font, status.getString(), cw);
            g.drawCenteredString(font, s, width / 2, sy, statusColor);
            if (!s.equals(status.getString()) && mouseY >= sy - 1 && mouseY < sy + 10
                    && mouseX >= left && mouseX < left + cw) {
                setTooltipForNextRenderPass(ConfigUiText.wrap(font, List.of(status), 260));
            }
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    private Component modeLine() {
        if (session == null) {
            return ConfigUiText.tr(P + "mode.offline", "Settings are not available right now.");
        }
        SessionMode mode;
        try {
            mode = session.mode();
        } catch (RuntimeException e) {
            mode = null;
        }
        if (mode == SessionMode.DIRECT) return ConfigUiText.tr(P + "mode.direct", "Editing config files (no world open)");
        if (mode == SessionMode.INTEGRATED) return ConfigUiText.tr(P + "mode.integrated", "World settings");
        EditPermission p;
        try {
            p = session.permission(StoreSide.COMMON);
        } catch (RuntimeException e) {
            p = EditPermission.LOADING;
        }
        if (p == null || p == EditPermission.LOADING) return ConfigUiText.tr(P + "mode.loading", "Loading server settings...");
        if (p == EditPermission.OFFLINE) return ConfigUiText.tr(P + "mode.offline", "Server settings: not connected");
        if (p == EditPermission.EDITABLE) return ConfigUiText.tr(P + "mode.server", "Server settings");
        return ConfigUiText.tr(P + "mode.server_read_only", "Server settings: read-only (operator required)");
    }

    // ================================================================= small helpers

    private static <T> List<T> nonNull(List<T> l) {
        return l == null ? List.of() : l;
    }

    private interface Q<T> {
        T get();
    }

    private static <T> T safe(Q<T> q, T fallback) {
        try {
            T v = q.get();
            return v == null ? fallback : v;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
