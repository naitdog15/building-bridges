package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Operator-only status report for the AE2 x Oh My Meteors compat: {@code /bb meteors status}.
 *
 * The existing Building Bridges command root is "bb" (see BuildingBridgesCommands). Brigadier merges a literal
 * that is registered twice, so the "meteors" branch is added to that same root without touching that class.
 * The long root name "buildingbridges" is registered as a small alias that carries only this one branch, so
 * {@code /buildingbridges meteors status} works too. Read-only: it only prints.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsStatusCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsStatusCommand.class);

    private MeteorsStatusCommand() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
            dispatcher.register(root("bb"));
            dispatcher.register(root("buildingbridges"));
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not register the Meteors status command", e);
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root(String name) {
        return Commands.literal(name)
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("meteors")
                        .then(Commands.literal("status")
                                .executes(MeteorsStatusCommand::status)));
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        try {
            boolean active = MeteorsCompatModule.isActive();
            send(src, "Meteors compat (AE2 x Oh My Meteors): " + (active ? "ACTIVE" : "inactive")
                    + " [config enabled=" + MeteorsCompatConfig.isEnabled()
                    + ", required mods loaded=" + MeteorsCompatModule.IMPACTS.allLoaded() + "]");
            send(src, "Versions: ae2 " + MeteorsStatus.ae2Version + " (pinned " + MeteorsCompatModule.PINNED_AE2
                    + "), ohmymeteors " + MeteorsStatus.ommVersion + " (pinned " + MeteorsCompatModule.PINNED_OMM
                    + "), pin check " + (MeteorsStatus.versionOk ? "ok" : "MISMATCH (warn only)")
                    + ", ignoreVersionPin=" + MeteorsCompatConfig.ignoreVersionPin());
            send(src, "Flags: stripFluixResearcherTrades=" + MeteorsCompatConfig.stripFluixResearcherTrades()
                    + " (skyStone=" + MeteorsCompatConfig.stripSkyStoneTrade()
                    + ", presses=" + MeteorsCompatConfig.stripPressTrades()
                    + ", compass=" + MeteorsCompatConfig.stripCompassTrade() + ")"
                    + ", cleanExistingVillagers=" + MeteorsCompatConfig.cleanExistingVillagers()
                    + ", endGuardEnabled=" + MeteorsCompatConfig.endGuardEnabled()
                    + ", blockPlaneSkyDust=" + MeteorsCompatConfig.blockPlaneSkyDust());
            int stripped = MeteorsStatus.strippedListings;
            int expected = MeteorsTradeFilter.expectedStrippedCount();
            send(src, "Fluix Researcher listings stripped: " + stripped + " (expected " + expected
                    + " with the current flags on AE2 15.4.11" + (stripped == expected ? ", as expected"
                    : stripped == 0 ? ", none counted yet" : ", DIFFERENT") + ")");
            send(src, "Existing villagers cleaned: " + MeteorsStatus.villagersCleaned.get()
                    + ", End meteors blocked: " + MeteorsStatus.endMeteorsBlocked.get());
            send(src, "Packs registered: server data=" + MeteorsStatus.serverPackRegistered
                    + ", client resources=" + MeteorsStatus.clientPackRegistered);
            sendAe2Variant(src, active);
            if (!MeteorsStartupAudit.hasRun()) {
                send(src, "Startup audit: not run in this session (compat was inactive when the server started).");
            } else {
                for (String line : MeteorsStartupAudit.lastTemplates()) {
                    send(src, "Impact structure " + line);
                }
                List<String> findings = MeteorsStartupAudit.lastFindings();
                if (findings.isEmpty()) {
                    send(src, "Config audit at server start: no drift found.");
                } else {
                    send(src, "Config audit at server start: " + findings.size() + " setting(s) differ from what the compat expects:");
                    for (String finding : findings) {
                        send(src, " - " + finding);
                    }
                }
            }
            return 1;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors status command failed", e);
            src.sendFailure(Component.literal("Meteors status could not be read; see the log."));
            return 0;
        }
    }

    /** AE2 meteor variant block of the status report. Reads config and static status fields only; never throws. */
    private static void sendAe2Variant(CommandSourceStack src, boolean active) {
        try {
            boolean on = MeteorsCompatConfig.ae2VariantEnabled();
            send(src, "AE2 meteor variant: " + (!active ? "inactive (compat inactive)" : on ? "ON" : "OFF (ae2VariantEnabled=false)")
                    + ", chance " + MeteorsCompatConfig.ae2VariantChancePercent() + "%"
                    + ", sizes " + MeteorsCompatConfig.ae2VariantMinSize() + ".." + MeteorsCompatConfig.ae2VariantMaxSize()
                    + ", radius " + MeteorsCompatConfig.ae2VariantMinRadius() + ".." + MeteorsCompatConfig.ae2VariantMaxRadius()
                    + ", dimensions " + MeteorsCompatConfig.ae2VariantAllowedDimensions());
            send(src, "AE2 variant site: craters " + MeteorsCompatConfig.ae2VariantCraterWeights()
                    + ", cube " + MeteorsCompatConfig.ae2VariantCubeChancePercent() + "%"
                    + ", certusFloor=" + MeteorsCompatConfig.ae2VariantCertusFloor()
                    + ", blast " + MeteorsCompatConfig.ae2VariantBlastPower()
                    + ", maxChanges " + MeteorsCompatConfig.ae2VariantMaxChanges()
                    + ", requireGriefing=" + MeteorsCompatConfig.ae2VariantRequireMeteorGriefing()
                    + ", trail=" + MeteorsCompatConfig.ae2VariantTrailEnabled()
                    + " (every " + MeteorsCompatConfig.ae2VariantTrailIntervalTicks() + " ticks)"
                    + ", impactFx=" + MeteorsCompatConfig.ae2VariantImpactFxEnabled());
            send(src, "AE2 variant counts: rolled " + MeteorsStatus.ae2VariantsRolled.get()
                    + ", landed " + MeteorsStatus.ae2VariantsLanded.get()
                    + ", fell back to plain " + MeteorsStatus.ae2VariantsFallback.get()
                    + ", failed " + MeteorsStatus.ae2VariantsFailed.get()
                    + ", tracked in flight " + MeteorsStatus.ae2TrailTracked);
            send(src, "AE2 variant hook: mixin observed=" + MeteorsStatus.ae2HookObserved
                    + (MeteorsStatus.ae2HookObserved ? "" : " (not seen yet: no Oh My Meteors meteor has exploded since start, or the mixin did not apply)")
                    + ", Oh My Meteors seam resolved=" + MeteorsStatus.ae2OmmSeamResolved
                    + ", " + (active ? describeSeam() : "seam not checked while inactive"));
            String failure = MeteorsStatus.ae2LastFailure;
            send(src, "AE2 variant last seed: " + MeteorsStatus.ae2LastSeed + ", last fallback/failure: "
                    + (failure == null || failure.isEmpty() ? "none" : failure));
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors AE2 variant status lines failed", e);
            send(src, "AE2 meteor variant: status could not be read; see the log.");
        }
    }

    /** One line from the reflection helper. It lives in another class, so guard against it being absent or broken. */
    private static String describeSeam() {
        try {
            return MeteorsOmmReflection.describe();
        } catch (RuntimeException | LinkageError e) {
            return "seam description unavailable";
        }
    }

    private static void send(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }
}
