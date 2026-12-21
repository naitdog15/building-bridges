package com.temog.notminelegacy.buildingbridges.client.configui;

import com.temog.notminelegacy.buildingbridges.configui.model.ActionScope;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues;
import com.temog.notminelegacy.buildingbridges.configui.model.EditError;
import com.temog.notminelegacy.buildingbridges.configui.model.Invalid;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterState;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterView;
import com.temog.notminelegacy.buildingbridges.configui.model.NodeType;
import com.temog.notminelegacy.buildingbridges.configui.model.PathNames;
import com.temog.notminelegacy.buildingbridges.configui.model.PendingAction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Every piece of UI text for the config screens. Each method prefers a lang key and falls back to English, so a
 * missing lang entry (or a bridge without an optional name key) still renders readable text. Render thread only.
 */
public final class ConfigUiText {
    private static final String P = "buildingbridges.configui.";

    private ConfigUiText() {}

    // ---------------------------------------------------------------- core helper

    /** {@code I18n.exists(key) ? translatable(key, args) : literal(String.format(englishFallback, args))}. */
    public static Component tr(String key, String englishFallback, Object... args) {
        Object[] safeArgs = args == null ? new Object[0] : args;
        if (key != null && I18n.exists(key)) {
            return Component.translatable(key, padArgs(englishFallback, safeArgs));
        }
        return Component.literal(format(englishFallback, safeArgs));
    }

    private static String format(String fallback, Object[] args) {
        String f = fallback == null ? "" : fallback;
        if (args.length == 0 && !f.contains("%")) return f;
        Object[] plain = padArgs(f, args);
        for (int i = 0; i < plain.length; i++) {
            if (plain[i] instanceof Component c) plain[i] = c.getString();
            else if (plain[i] == null) plain[i] = "";
        }
        try {
            return String.format(Locale.ROOT, f, plain);
        } catch (IllegalFormatException e) {
            return f;
        }
    }

    /** Pads args with "" up to the number of %s placeholders in the English text, so short arg lists never break. */
    private static Object[] padArgs(String fallback, Object[] args) {
        int need = countPlaceholders(fallback);
        if (args.length >= need) return args.clone();
        Object[] out = new Object[need];
        System.arraycopy(args, 0, out, 0, args.length);
        for (int i = args.length; i < need; i++) out[i] = "";
        return out;
    }

    private static int countPlaceholders(String s) {
        if (s == null) return 0;
        int n = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '%') {
                char c = s.charAt(i + 1);
                if (c == '%') { i++; continue; }
                if (c == 's' || c == 'd') n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- bridges and options

    public static Component bridgeName(BridgeDef d) {
        if (d == null) return Component.literal("?");
        String en = d.displayName() == null || d.displayName().isBlank() ? d.id() : d.displayName();
        return tr(d.nameKey(), en);
    }

    public static Component bridgeSummary(BridgeDef d) {
        if (d == null) return Component.empty();
        return tr(d.summaryKey(), d.summary() == null ? "" : d.summary());
    }

    /** Lang key, else KeyOverride label key or label, else the humanised key name. */
    public static Component optionLabel(BridgeDef d, ConfigNode n) {
        if (n == null) return Component.empty();
        if (d != null && n.key() != null) {
            String langKey = PathNames.optionLangKey(d.id(), n.key().path());
            if (langKey != null && I18n.exists(langKey)) return Component.translatable(langKey);
            KeyOverride o = overrideFor(d, n);
            if (o != null) {
                String lk = o.labelKeyOrNull();
                if (lk != null && I18n.exists(lk)) return Component.translatable(lk);
                String label = o.labelOrNull();
                if (label != null && !label.isBlank()) return Component.literal(label);
            }
        }
        String name = n.name();
        if (name == null || name.isEmpty()) return d == null ? Component.empty() : bridgeName(d);
        return Component.literal(PathNames.humanise(name));
    }

    /** Full label, comment lines, default, range, choices, timing, override note and the file key. */
    public static List<Component> optionTooltip(BridgeDef d, ConfigNode n) {
        List<Component> out = new ArrayList<>();
        if (n == null) return out;
        out.add(optionLabel(d, n).copy().withStyle(ChatFormatting.WHITE));
        String comment = n.comment();
        if (comment != null && !comment.isBlank()) {
            for (String line : comment.split("\n")) {
                String t = line.strip();
                if (!t.isEmpty()) out.add(Component.literal(t).withStyle(ChatFormatting.GRAY));
            }
        }
        if (n.type() != NodeType.SECTION) {
            Object def = n.defaultValue();
            if (def != null) {
                out.add(tr(P + "tooltip.default", "Default: %s", ConfigValues.display(def)).copy()
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            if (n.min() != null || n.max() != null) {
                String lo = n.min() == null ? "-" : String.valueOf(n.min());
                String hi = n.max() == null ? "-" : String.valueOf(n.max());
                out.add(tr(P + "tooltip.range", "Range: %s - %s", lo, hi).copy().withStyle(ChatFormatting.DARK_GRAY));
            }
            List<String> choices = n.choices();
            if (choices != null && !choices.isEmpty() && choices.size() <= 12) {
                out.add(tr(P + "tooltip.choices", "Choices: %s", String.join(", ", choices)).copy()
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            ApplyTiming t = n.timing();
            if (t != null && t.needsAction()) {
                out.add(tr(P + "tooltip.timing", "Takes effect: %s", timing(t)).copy().withStyle(ChatFormatting.GOLD));
            }
            if (!n.isEditable()) {
                out.add(tr(P + "badge.read_only", "Read-only").copy().withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        if (d != null) {
            KeyOverride o = overrideFor(d, n);
            if (o != null && o.noteOrNull() != null && !o.noteOrNull().isBlank()) {
                out.add(Component.literal(o.noteOrNull()).withStyle(ChatFormatting.YELLOW));
            }
        }
        if (n.key() != null && !n.key().path().isEmpty()) {
            out.add(Component.literal(String.join(".", n.key().path())).withStyle(ChatFormatting.DARK_GRAY,
                    ChatFormatting.ITALIC));
        }
        return out;
    }

    private static KeyOverride overrideFor(BridgeDef d, ConfigNode n) {
        if (d == null || n == null || n.key() == null) return null;
        List<KeyOverride> overrides = d.overrides();
        if (overrides == null) return null;
        for (KeyOverride o : overrides) {
            if (o != null && n.key().equals(o.key())) return o;
        }
        return null;
    }

    // ---------------------------------------------------------------- enums

    public static Component timing(ApplyTiming t) {
        if (t == null) return Component.empty();
        String en = switch (t) {
            case LIVE -> "Live";
            case NEXT_SPAWN -> "Next spawn";
            case NEXT_LOGIN -> "Next login";
            case NEW_CHUNKS -> "New chunks";
            case RESOURCE_RELOAD -> "Resource reload";
            case DATAPACK_RELOAD -> "/reload";
            case WORLD_RELOAD -> "World reload";
            case RESTART -> "Restart";
        };
        return tr(t.langKey(), en);
    }

    public static Component group(BridgeGroup g) {
        if (g == null) return tr(P + "list.all_groups", "All groups");
        String en = switch (g) {
            case CREATURES -> "Creatures";
            case WORLD -> "World";
            case ITEMS -> "Items";
            case SURVIVAL -> "Survival";
            case VISUALS -> "Visuals";
            case DATA_PACKS -> "Data packs";
            case FRAMEWORKS -> "Frameworks";
            case FIXES -> "Fixes";
        };
        return tr(g.langKey(), en);
    }

    /** Error message plus its detail ("Invalid value: must be below max"). */
    public static Component error(EditError e) {
        if (e == null) return tr(P + "error.unknown", "Something went wrong");
        EditError.Code code = e.code();
        String en = code == null ? "Something went wrong" : switch (code) {
            case NO_PERMISSION -> "You do not have permission to change this";
            case UNKNOWN_STORE -> "Unknown settings file";
            case UNKNOWN_KEY -> "Unknown setting";
            case STORE_UNAVAILABLE -> "Settings file unavailable";
            case INVALID_VALUE -> "Invalid value";
            case CONFLICT -> "Changed elsewhere; review and try again";
            case READ_ONLY -> "This setting is read-only";
            case SAVE_FAILED -> "Could not save";
            case TOO_MANY -> "Too many changes at once";
            case RATE_LIMITED -> "Too many requests; wait a moment";
            case TIMEOUT -> "No reply from the server";
            case SCHEMA_MISMATCH -> "Settings differ between this client and the server";
            case DUPLICATE_KEY -> "The same setting was changed twice";
            case MALFORMED -> "Malformed request";
            case ROLLBACK_FAILED -> "Could not undo a failed save";
        };
        MutableComponent c = (code == null ? Component.literal(en) : tr(e.langKey(), en)).copy();
        String detail = e.detail();
        if (detail != null && !detail.isBlank()) c.append(": " + detail.strip());
        return c;
    }

    public static Component invalid(Invalid inv) {
        if (inv == null) return Component.empty();
        String key = inv.langKey() == null ? "" : inv.langKey();
        String suffix = key.startsWith(P + "invalid.") ? key.substring((P + "invalid.").length()) : "";
        String en = switch (suffix) {
            case "type" -> "Wrong type of value";
            case "number" -> "Not a valid number";
            case "range" -> "Must be between %s and %s";
            case "choice" -> "Not one of the allowed choices";
            case "validator" -> "Rejected by this setting's check";
            case "element" -> "Entry %s is invalid %s";
            case "read_only" -> "This setting is read-only";
            case "list_size" -> "At most %s entries";
            case "too_long" -> "At most %s characters";
            case "delimiter" -> "Entries cannot contain \"%s\"";
            default -> "Invalid value";
        };
        List<Object> raw = inv.args() == null ? List.of() : inv.args();
        Object[] args = raw.toArray();
        if ("element".equals(suffix) && args.length >= 2 && args[1] != null && !String.valueOf(args[1]).isBlank()) {
            args[1] = "(" + args[1] + ")";
        }
        return tr(key, en, args);
    }

    // ---------------------------------------------------------------- pending actions and master state

    /** "a server restart, /reload": one phrase per distinct ActionScope, in enum order. Empty set gives "". */
    public static Component actions(Set<PendingAction> actions) {
        return joinScopes(scopes(actions), "action.");
    }

    /** Short form for row badges: "restart", "server restart", "/reload". Empty set gives "". */
    public static Component untilActions(Collection<PendingAction> actions) {
        return joinScopes(scopes(actions), "until.");
    }

    /** Short "until" phrase for a timing when no pending action is known (latched bridges): RESTART gives "restart". */
    public static Component untilTiming(ApplyTiming t) {
        if (t == null) return tr(P + "until.unknown", "the change applies");
        return switch (t) {
            case RESTART -> tr(P + "until.restart", "restart");
            case WORLD_RELOAD -> tr(P + "until.world", "rejoin");
            case DATAPACK_RELOAD -> tr(P + "until.datapacks", "/reload");
            case RESOURCE_RELOAD -> tr(P + "until.resources", "resource reload");
            case NEXT_SPAWN -> tr(P + "until.next_spawn", "new spawns");
            case NEXT_LOGIN -> tr(P + "until.next_login", "next login");
            case NEW_CHUNKS -> tr(P + "until.new_chunks", "new chunks");
            case LIVE -> tr(P + "until.unknown", "the change applies");
        };
    }

    private static EnumSet<ActionScope> scopes(Collection<PendingAction> actions) {
        EnumSet<ActionScope> set = EnumSet.noneOf(ActionScope.class);
        if (actions != null) {
            for (PendingAction a : actions) {
                if (a != null && a.scope() != null) set.add(a.scope());
            }
        }
        return set;
    }

    private static Component joinScopes(EnumSet<ActionScope> set, String prefix) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (ActionScope s : set) {
            if (!first) out.append(", ");
            first = false;
            out.append(scopePhrase(s, prefix));
        }
        return out;
    }

    private static Component scopePhrase(ActionScope s, String prefix) {
        boolean longForm = "action.".equals(prefix);
        String en = switch (s) {
            case GAME -> longForm ? "a game restart" : "restart";
            case SERVER -> longForm ? "a server restart" : "server restart";
            case WORLD -> longForm ? "rejoining the world" : "rejoin";
            case DATAPACKS -> "/reload";
            case RESOURCES -> longForm ? "a resource reload (F3+T)" : "resource reload";
        };
        return tr(P + prefix + s.name().toLowerCase(Locale.ROOT), en);
    }

    /** Extra master text for a row, or null when there is nothing to add. The action is unknown here. */
    public static Component masterBadge(MasterView v) {
        return masterBadge(v, null);
    }

    /**
     * Extra master text for a row, or null. {@code until} names what makes the change apply ("restart"); null means
     * unknown and reads "the change applies".
     */
    public static Component masterBadge(MasterView v, Component until) {
        if (v == null) return null;
        Component u = until == null || until.getString().isEmpty() ? tr(P + "until.unknown", "the change applies") : until;
        if (v.awaitingAction()) {
            if (v.configured() == MasterState.ON) return tr(P + "badge.inactive_until", "Inactive until %s", u);
            return tr(P + "badge.active_until", "Active until %s", u);
        }
        if (v.lastingEffects() && v.configured() == MasterState.OFF) {
            return tr(P + "badge.lasting", "Off (some effects remain)");
        }
        return null;
    }

    // ---------------------------------------------------------------- layout helper

    /** Wraps tooltip lines to {@code width} px for {@code Screen.setTooltipForNextRenderPass(List)}. */
    public static List<FormattedCharSequence> wrap(Font font, List<Component> lines, int width) {
        List<FormattedCharSequence> out = new ArrayList<>();
        if (font == null || lines == null) return out;
        int w = Math.max(40, width);
        for (Component c : lines) {
            if (c == null) continue;
            if (c.getString().isEmpty()) {
                out.add(FormattedCharSequence.EMPTY);
                continue;
            }
            out.addAll(font.split(c, w));
        }
        return out;
    }
}
