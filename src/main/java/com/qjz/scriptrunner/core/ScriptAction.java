package com.qjz.scriptrunner.core;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * One queued client action. Built by the Lua engine and executed one per tick
 * by {@link ScriptRunner}. Immutable once built.
 *
 * <p>Field usage depends on {@link #type}; see each constant in {@link Type}.</p>
 */
public final class ScriptAction {

    public enum Type {
        /** Raw server command, no leading slash. {@link #text} holds the command. */
        COMMAND,
        /** Raw chat message. {@link #text} holds the message. */
        CHAT,
        /** Local-only chat message, never sent to the server. {@link #text} holds the message. */
        INFO,
        /** Local-only prompt: shows {@link #text} and plays the experience-orb pickup sound. */
        ASK,
        /** Play a local sound. {@link #text} is the sound name; {@link #volume}, {@link #pitch}. */
        SOUND,
        /** Select hotbar slot. {@link #slot} holds 0..8. */
        SLOT,
        /** Absolute look. {@link #yaw}, {@link #pitch} (pitch may be NaN = keep). */
        LOOK_ABSOLUTE,
        /** Relative look delta. {@link #yaw}, {@link #pitch} are deltas. */
        LOOK_RELATIVE,
        /** Turn toward a block. {@link #x}{@link #y}{@link #z}, optional {@link #face}. */
        LOOK_BLOCK,
        /** Turn toward an entity. {@link #entityName} / {@link #entityType} optional filters. */
        LOOK_ENTITY,
        /** Left click: attack crosshair target (entity → block → swing). */
        LEFT_CLICK,
        /** Left click held for {@link #ticks} ticks (breaking a block / held attack). */
        LEFT_HOLD,
        /** Right click: interact crosshair target. */
        RIGHT_CLICK,
        /** One-shot key press. {@link #keyName}. */
        KEY_PRESS,
        /** Hold a key down for {@link #ticks} ticks. {@link #keyName}. */
        KEY_HOLD,
        /** Release a held key immediately. {@link #keyName}. */
        KEY_RELEASE,
        /** Walk in {@link #text} direction for {@link #ticks} ticks. */
        MOVE,
        /** Hold jump for {@link #ticks} ticks. */
        JUMP,
        /** Wait {@link #ticks} ticks before continuing. */
        WAIT,
        /** Abort the whole script. */
        STOP,

        // ---- GUI / window-level actions ----
        /** Move the mouse over the nth container slot (top-left → bottom-right order). */
        GUI_HOVER_SLOT,
        /** Click the nth container slot; {@link #slot} order index, {@link #mouseButton}. */
        GUI_CLICK_SLOT,
        /** Move the mouse over the first button whose text contains {@link #text}. */
        GUI_HOVER_BUTTON,
        /** Click the first button whose text contains {@link #text}; {@link #mouseButton}. */
        GUI_CLICK_BUTTON,
        /** Move the mouse to GUI coordinate ({@link #x}, {@link #y}). */
        GUI_MOVE,
        /** Click GUI coordinate ({@link #x}, {@link #y}); {@link #mouseButton}. */
        GUI_CLICK_AT,
        /** Inject a keyboard press into the current screen; {@link #keyName}. */
        GUI_KEY
    }

    public final Type type;
    public final String text;
    public final int slot;
    public final int ticks;
    public final double x, y, z;
    public final boolean relX, relY, relZ;
    public final float yaw, pitch;
    public final float volume;
    @Nullable public final Direction face;
    @Nullable public final String entityName;
    @Nullable public final String entityType;
    public final String keyName;
    /** Mouse button: 0 = left, 1 = right; -1 = not applicable. */
    public final int mouseButton;

    private ScriptAction(Builder b) {
        this.type = b.type;
        this.text = b.text;
        this.slot = b.slot;
        this.ticks = b.ticks;
        this.x = b.x;
        this.y = b.y;
        this.z = b.z;
        this.relX = b.relX;
        this.relY = b.relY;
        this.relZ = b.relZ;
        this.yaw = b.yaw;
        this.pitch = b.pitch;
        this.volume = b.volume;
        this.face = b.face;
        this.entityName = b.entityName;
        this.entityType = b.entityType;
        this.keyName = b.keyName;
        this.mouseButton = b.mouseButton;
    }

    public static Builder builder(Type type) {
        return new Builder(type);
    }

    public static final class Builder {
        final Type type;
        String text = "";
        int slot = -1;
        int ticks = 0;
        double x, y, z;
        boolean relX, relY, relZ;
        float yaw = Float.NaN, pitch = Float.NaN;
        float volume = 1.0F;
        @Nullable Direction face;
        @Nullable String entityName;
        @Nullable String entityType;
        String keyName = "";
        int mouseButton = -1;

        private Builder(Type type) {
            this.type = type;
        }

        public Builder text(String v) { this.text = v; return this; }
        public Builder slot(int v) { this.slot = v; return this; }
        public Builder ticks(int v) { this.ticks = v; return this; }
        public Builder pos(double x, double y, double z, boolean rx, boolean ry, boolean rz) {
            this.x = x; this.y = y; this.z = z;
            this.relX = rx; this.relY = ry; this.relZ = rz;
            return this;
        }
        public Builder rotation(float yaw, float pitch) { this.yaw = yaw; this.pitch = pitch; return this; }
        public Builder volume(float v) { this.volume = v; return this; }
        public Builder face(@Nullable Direction v) { this.face = v; return this; }
        public Builder entityName(@Nullable String v) { this.entityName = v; return this; }
        public Builder entityType(@Nullable String v) { this.entityType = v; return this; }
        public Builder keyName(String v) { this.keyName = v; return this; }
        public Builder mouseButton(int v) { this.mouseButton = v; return this; }

        public ScriptAction build() {
            return new ScriptAction(this);
        }
    }

    @Override
    public String toString() {
        return type + (text.isEmpty() ? "" : " '" + text + "'");
    }
}
