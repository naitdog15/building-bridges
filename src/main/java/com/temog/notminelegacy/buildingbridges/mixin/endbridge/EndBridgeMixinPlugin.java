package com.temog.notminelegacy.buildingbridges.mixin.endbridge;

import com.temog.notminelegacy.compat.EarlyModCheck;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Gate for the End bridge's own mixin config (kept separate from buildingbridges.mixins.json so a
 * Blueprint change can only ever disable this one bridge, never the rest of BuildingBridges).
 * Blueprint-targeting mixins apply only when Blueprint is loaded AND the switch in
 * config/buildingbridges/the-end-mixins.properties is on (default true). It is a plain properties
 * file because Forge configs are not loaded yet when mixin configs are read. Accepted values are
 * true and false (also 1/0, yes/no, on/off); anything else logs a warning and counts as true.
 */
public final class EndBridgeMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/End");
    private static final String BLUEPRINT_MODID = "blueprint";
    private static final String KEY = "blueprintEndSliceOrderFix";
    private boolean blueprint;
    private boolean endergetic;

    @Override
    public void onLoad(String mixinPackage) {
        blueprint = EarlyModCheck.isModLoadedEarlySafe(BLUEPRINT_MODID) && switchOn();
        LOGGER.info("End bridge: Blueprint End slice-order fix {}", blueprint ? "enabled" : "disabled");
        endergetic = EarlyModCheck.isModLoadedEarlySafe("endergetic");
    }

    private static boolean switchOn() {
        Path file = FMLPaths.CONFIGDIR.get().resolve("buildingbridges").resolve("the-end-mixins.properties");
        Properties props = new Properties();
        try {
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    props.load(in);
                }
            } else {
                Files.createDirectories(file.getParent());
                props.setProperty(KEY, "true");
                try (OutputStream out = Files.newOutputStream(file)) {
                    props.store(out, "BuildingBridges End bridge mixin switches (read at game start). "
                            + KEY + ": sort Blueprint's End biome slices by id so the End layout does not change "
                            + "between launches. Changing it changes where modded End biomes generate in NEW chunks. "
                            + "Accepted values: true, false.");
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("End bridge: could not read {}, using default (on): {}", file, e.toString());
            return true;
        }
        String value = props.getProperty(KEY, "true").trim().toLowerCase(java.util.Locale.ROOT);
        switch (value) {
            case "true":
            case "1":
            case "yes":
            case "on":
                return true;
            case "false":
            case "0":
            case "no":
            case "off":
                return false;
            default:
                LOGGER.warn("End bridge: unrecognised value '{}' for {} in {}, using default (on). Accepted values: true, false",
                        value, KEY, file);
                return true;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".blueprint.")) {
            return blueprint;
        }
        if (mixinClassName.contains(".endergetic.")) {
            return endergetic;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
