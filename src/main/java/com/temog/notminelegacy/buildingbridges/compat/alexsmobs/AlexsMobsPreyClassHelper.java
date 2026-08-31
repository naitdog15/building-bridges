package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.LivingEntity;

/**
 * Lazy class-handle resolver for AM prey types that are NOT on the compile
 * classpath. Pattern mirrors {@link CockroachSpiderPredation}.
 */
public final class AlexsMobsPreyClassHelper {

    private static Class<? extends LivingEntity> jerboaClass;
    private static boolean jerboaResolved;
    private static Class<? extends LivingEntity> kangarooClass;
    private static boolean kangarooResolved;
    private static Class<? extends LivingEntity> mooseClass;
    private static boolean mooseResolved;

    private AlexsMobsPreyClassHelper() {}

    public static Class<? extends LivingEntity> getJerboaClass() {
        if (!jerboaResolved) {
            jerboaResolved = true;
            jerboaClass = resolve("com.github.alexthe666.alexsmobs.entity.EntityJerboa");
        }
        return jerboaClass;
    }

    public static Class<? extends LivingEntity> getKangarooClass() {
        if (!kangarooResolved) {
            kangarooResolved = true;
            kangarooClass = resolve("com.github.alexthe666.alexsmobs.entity.EntityKangaroo");
        }
        return kangarooClass;
    }

    public static Class<? extends LivingEntity> getMooseClass() {
        if (!mooseResolved) {
            mooseResolved = true;
            mooseClass = resolve("com.github.alexthe666.alexsmobs.entity.EntityMoose");
        }
        return mooseClass;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends LivingEntity> resolve(String className) {
        try {
            return (Class<? extends LivingEntity>) Class.forName(className);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }
}
