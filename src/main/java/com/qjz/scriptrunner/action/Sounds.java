package com.qjz.scriptrunner.action;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Resolves a script sound name to a {@link SoundEvent}: a short built-in alias
 * first, then the sound registry by id (e.g. {@code entity.experience_orb.pickup}
 * or {@code minecraft:entity.experience_orb.pickup}).
 */
public final class Sounds {

    private Sounds() {}

    @Nullable
    public static SoundEvent resolve(String name) {
        if (name == null || name.isBlank()) return null;
        String n = name.toLowerCase(Locale.ROOT).trim();

        SoundEvent alias = alias(n);
        if (alias != null) return alias;

        ResourceLocation rl = ResourceLocation.tryParse(n);
        if (rl == null) return null;
        return BuiltInRegistries.SOUND_EVENT.get(rl);
    }

    @Nullable
    private static SoundEvent alias(String n) {
        return switch (n) {
            case "xp", "orb", "experience", "experienceorb" -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case "levelup", "level", "level_up" -> SoundEvents.PLAYER_LEVELUP;
            case "anvil", "anviluse" -> SoundEvents.ANVIL_USE;
            case "pickup", "item", "itempickup" -> SoundEvents.ITEM_PICKUP;
            default -> null;
        };
    }
}
