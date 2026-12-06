package com.qjz.scriptrunner.action;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Maps script key names onto the client's {@link KeyMapping}s. */
public final class KeyBindings {

    private KeyBindings() {}

    @Nullable
    public static KeyMapping resolve(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return null;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "attack", "leftclick", "mouseleft", "lmb" -> mc.options.keyAttack;
            case "use", "rightclick", "mouseright", "rmb" -> mc.options.keyUse;
            case "jump", "space", "spacebar" -> mc.options.keyJump;
            case "sneak", "shift", "crouch" -> mc.options.keyShift;
            case "sprint" -> mc.options.keySprint;
            case "inventory", "e", "inv" -> mc.options.keyInventory;
            case "drop", "q" -> mc.options.keyDrop;
            case "forward", "w", "up" -> mc.options.keyUp;
            case "back", "s", "down" -> mc.options.keyDown;
            case "left", "a" -> mc.options.keyLeft;
            case "right", "d" -> mc.options.keyRight;
            case "swapoffhand", "f", "offhand" -> mc.options.keySwapOffhand;
            case "pickitem", "middleclick", "mmb" -> mc.options.keyPickItem;
            case "chat", "t" -> mc.options.keyChat;
            default -> null;
        };
    }
}
