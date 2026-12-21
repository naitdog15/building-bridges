package com.temog.notminelegacy.buildingbridges.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.mediumcore.MediumcoreHeartRules;
import com.temog.notminelegacy.buildingbridges.config.HeartPreviewConfig;
import com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartIconConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Previews, while the player holds a yellow/green/blue Baubley heart, the Mediumcore max-health hearts it would restore
 * (flashing containers) and the temporary overflow hearts it would grant (flashing gold), and always draws the player's
 * existing temporary hearts in that gold style. Amounts come from {@link MediumcoreHeartRules}, so only what is really
 * restorable shows.
 * <p>
 * Placement: a real Forge overlay ({@code buildingbridges:temp_hearts}) registered directly above the vanilla health overlay,
 * so it runs before the armor/air overlays and takes its row from {@link ForgeGui#leftHeight}, then raises {@code leftHeight}:
 * armor, air and every other left-stack bar move up instead of overlapping (absorption and extra heart rows are already counted
 * by the health overlays that ran before). Restorable containers go inline at the end of the first heart row only when that
 * slot range is free (no absorption, no temporary hearts, fits in 10); otherwise they join the stacked row. Being a registered
 * overlay, Raised treats it as its own layer (its id must be listed in Raised's layer config next to the vanilla health layer).
 * Client only; no mod class is linked beyond the vanilla-only rules class.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MediumcoreHeartPreviewOverlay {

    /** Overlay id, namespaced to this mod: {@code buildingbridges:temp_hearts}. Add it to Raised's layer list. */
    public static final String OVERLAY_ID = "temp_hearts";

    private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");
    private static final ResourceLocation MEDIUMCORE_HEARTS = new ResourceLocation("mediumcore", "textures/gui/mediumcore_hearts.png");

    private static final ResourceLocation TEMP_HEARTS = new ResourceLocation(BuildingBridges.MODID, "textures/gui/mediumcore/temp_hearts.png");

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static String lastDiag = "";

    private MediumcoreHeartPreviewOverlay() {}

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.PLAYER_HEALTH.id(), OVERLAY_ID, MediumcoreHeartPreviewOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int w, int h) {
        if (!HeartPreviewConfig.enabled()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || player.isCreative() || player.isSpectator()) return;

        MediumcoreHeartRules.Preview preview = heldPreview(player);
        float poolHp = MediumcoreHeartRules.tempPoolHp(player);
        int restoredCount = HeartPreviewLayout.count(preview.restoredHp());
        int previewTempCount = HeartPreviewLayout.count(preview.tempHp());
        int poolCount = HeartPreviewLayout.count(poolHp);
        if (restoredCount == 0 && previewTempCount == 0 && poolCount == 0) {
            diagnoseHeldHeart(player);
            return;
        }

        float normalMax = MediumcoreHeartRules.normalMaxHealth(player);
        float absorb = player.getAbsorptionAmount();
        float alpha = Math.max(0.15F, Math.min(0.85F, 0.5F + 0.35F * (float) Math.sin((player.tickCount + partialTick) * 0.3D)));
        boolean mediumcoreTexture = ModList.get().isLoaded("mediumcore");

        RenderSystem.enableBlend();
        // restorable containers: inline in the first heart row when the slots are free, else first in the stacked row
        boolean inline = HeartPreviewLayout.inlineFits(normalMax, absorb, poolHp, restoredCount);
        if (inline) {
            int start = HeartPreviewLayout.tempStartIndex(normalMax);
            for (int i = 0; i < restoredCount; i++) {
                drawRestorable(g, HeartPreviewLayout.x(w, start + i), h - 39, alpha, mediumcoreTexture);
            }
        }
        // stacked row(s) above the health stack: [restorable overflow] [existing temp] [preview temp]
        int stacked = (inline ? 0 : restoredCount) + poolCount + previewTempCount;
        int rows = HeartPreviewLayout.stackRows(stacked);
        int leftHeight = gui.leftHeight;
        int index = 0;
        if (!inline) {
            for (int i = 0; i < restoredCount; i++, index++) {
                drawRestorable(g, HeartPreviewLayout.stackX(w, index), HeartPreviewLayout.stackY(h, leftHeight, index), alpha, mediumcoreTexture);
            }
        }
        for (int i = 0; i < poolCount; i++, index++) {
            drawTemp(g, HeartPreviewLayout.stackX(w, index), HeartPreviewLayout.stackY(h, leftHeight, index), poolHp - i * 2.0F < 2.0F, 1.0F);
        }
        for (int i = 0; i < previewTempCount; i++, index++) {
            drawTemp(g, HeartPreviewLayout.stackX(w, index), HeartPreviewLayout.stackY(h, leftHeight, index), preview.tempHp() - i * 2.0F < 2.0F, alpha);
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        gui.leftHeight += rows * 10; // armor, air and the rest of the left stack move up
    }

    private static void drawRestorable(GuiGraphics g, int x, int y, float alpha, boolean mediumcoreTexture) {
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        g.blit(ICONS, x, y, 16, 0, 9, 9); // empty container
        g.setColor(1.0F, 1.0F, 1.0F, alpha);
        if (mediumcoreTexture) {
            g.blit(MEDIUMCORE_HEARTS, x, y, 0.0F, 0.0F, 9, 9, 64, 32);
        } else {
            g.blit(ICONS, x, y, 52, 0, 9, 9);
        }
    }

    /** One temporary heart: gold-tinted container outline plus the golden heart sprite (full or half). */
    private static void drawTemp(GuiGraphics g, int x, int y, boolean half, float alpha) {
        if (MediumcoreHeartIconConfig.on(MediumcoreHeartIconConfig.TEMPORARY) && MediumcoreHeartSkins.active()
                && Minecraft.getInstance().getResourceManager().getResource(TEMP_HEARTS).isPresent()) {
            int v = Minecraft.getInstance().level != null && Minecraft.getInstance().level.getLevelData().isHardcore() ? 9 : 0;
            g.setColor(1.0F, 1.0F, 1.0F, alpha);
            g.blit(TEMP_HEARTS, x, y, 0.0F, v, 9, 9, 36, 18);
            g.blit(TEMP_HEARTS, x, y, half ? 18.0F : 9.0F, v, 9, 9, 36, 18);
            return;
        }
        g.setColor(1.0F, 0.82F, 0.25F, alpha);
        g.blit(ICONS, x, y, 16, 0, 9, 9);
        g.setColor(1.0F, 1.0F, 1.0F, alpha);
        g.blit(ICONS, x, y, half ? 169 : 160, 0, 9, 9);
    }

    /** Logs (once per state change) why a held non-red Baubley heart shows no preview, so a silent HUD can be explained from latest.log. */
    private static void diagnoseHeldHeart(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.isEmpty()) continue;
            String id = String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()));
            if (!id.startsWith("bhc:") || id.equals("bhc:red_heart")) continue;
            String state = id + " modeOn=" + MediumcoreHeartRules.mediumcoreModeOn(player)
                    + " lostHp=" + MediumcoreHeartRules.lostMaxHealth(player) + " poolHp=" + MediumcoreHeartRules.tempPoolHp(player);
            if (!state.equals(lastDiag)) {
                lastDiag = state;
                LOGGER.info("[BuildingBridges] Heart preview: nothing to show for {}", state);
            }
            return;
        }
    }

    private static MediumcoreHeartRules.Preview heldPreview(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.isEmpty()) continue;
            MediumcoreHeartRules.Preview p = MediumcoreHeartRules.previewFor(player, stack);
            if (p.restoredHp() > 0.0F || p.tempHp() > 0.0F) return p;
        }
        return MediumcoreHeartRules.Preview.NONE;
    }
}
