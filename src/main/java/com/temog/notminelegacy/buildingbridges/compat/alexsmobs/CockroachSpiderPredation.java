package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.LivingEntity;

public final class CockroachSpiderPredation {
    private static final String COCKROACH_CLASS_NAME = "com.github.alexthe666.alexsmobs.entity.EntityCockroach";
    private static Class<? extends LivingEntity> cockroachClass;
    private static boolean cockroachClassResolved;

    private CockroachSpiderPredation() {
    }

    public static boolean isCockroach(LivingEntity entity) {
        Class<? extends LivingEntity> resolvedClass = getCockroachClass();
        return resolvedClass != null && resolvedClass.isInstance(entity);
    }

    public static Class<? extends LivingEntity> getCockroachClass() {
        if (cockroachClassResolved) {
            return cockroachClass;
        }

        cockroachClassResolved = true;
        try {
            Class<?> loadedClass = Class.forName(COCKROACH_CLASS_NAME);
            if (LivingEntity.class.isAssignableFrom(loadedClass)) {
                cockroachClass = loadedClass.asSubclass(LivingEntity.class);
            }
        } catch (ClassNotFoundException ignored) {
            cockroachClass = null;
        }
        return cockroachClass;
    }
}
