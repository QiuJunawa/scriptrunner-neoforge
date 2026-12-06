package com.qjz.scriptrunner.client;

import net.minecraft.client.Options;
import net.minecraft.client.player.KeyboardInput;

/**
 * Replaces the vanilla {@link KeyboardInput} so a script can "hold" movement
 * keys. The vanilla input recomputes from physical keys every tick, so the
 * input object itself must be swapped rather than toggling a {@code KeyMapping}.
 */
public final class AgentInput extends KeyboardInput {

    public static volatile boolean forward;
    public static volatile boolean back;
    public static volatile boolean left;
    public static volatile boolean right;
    public static volatile boolean jump;
    public static volatile boolean sneak;
    /** Whether the script owns the input; when false, physical keys apply. */
    public static volatile boolean active;

    public AgentInput(Options options) {
        super(options);
    }

    @Override
    public void tick(boolean slowDown, float partialTick) {
        super.tick(slowDown, partialTick);
        if (!active) {
            return;
        }
        // While owned, fully override physical keys so the player's hands do not
        // fight the script for movement control.
        this.up = forward;
        this.down = back;
        this.left = left;
        this.right = right;
        this.forwardImpulse = (forward ? 1.0F : 0.0F) - (back ? 1.0F : 0.0F);
        this.leftImpulse = (left ? 1.0F : 0.0F) - (right ? 1.0F : 0.0F);
        this.jumping = jump;
        this.shiftKeyDown = sneak;
    }

    public static void clearMovement() {
        forward = false;
        back = false;
        left = false;
        right = false;
    }
}
