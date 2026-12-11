package com.qjz.scriptrunner.core;

import com.qjz.scriptrunner.ScriptRunnerMod;
import com.qjz.scriptrunner.action.KeyBindings;
import com.qjz.scriptrunner.action.Sounds;
import com.qjz.scriptrunner.client.AgentInput;
import com.qjz.scriptrunner.client.AskScreen;
import com.qjz.scriptrunner.client.ScreenActions;
import com.qjz.scriptrunner.lua.LuaScriptEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Client-side state machine that walks the queued actions one per tick.
 * All methods run on the client thread (driven from {@code ClientTickEvent.Post}).
 */
public final class ScriptRunner {

    @Nullable
    private LuaScriptEngine engine;
    private boolean running;
    private boolean waitingInput;
    @Nullable
    private String pendingQuestion;
    private String scriptName = "";

    /** Ticks left for the action currently being held (WAIT / KEY_HOLD / LEFT_HOLD / MOVE / JUMP). */
    private int holdRemaining;
    @Nullable
    private ScriptAction heldAction;

    private final Set<KeyMapping> heldKeys = new HashSet<>();
    private final List<KeyMapping> oneShotRelease = new ArrayList<>();

    // ---- lifecycle ----

    public void start(String name, LuaScriptEngine engine) {
        abort(); // release anything still held
        this.scriptName = name;
        this.engine = engine;
        this.holdRemaining = 0;
        this.heldAction = null;
        this.waitingInput = false;
        this.pendingQuestion = null;
        this.running = true;
        ScriptRunnerMod.LOGGER.info("[ScriptRunner] started '{}'", name);
    }

    /** Stop the script and release every key/button still held down. */
    public void abort() {
        releaseAll();
        running = false;
        waitingInput = false;
        pendingQuestion = null;
        holdRemaining = 0;
        heldAction = null;
        oneShotRelease.clear();
        if (engine != null) {
            engine.abort();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof AskScreen) {
            mc.setScreen(null);
        }
        engine = null;
    }

    public boolean isRunning() {
        return running;
    }

    public String statusLine() {
        if (!running) return "idle";
        return "running '" + scriptName + "'"
                + (waitingInput ? "  (asking…)" : "")
                + (holdRemaining > 0 ? "  (holding " + holdRemaining + "t)" : "");
    }

    public String scriptName() { return scriptName; }

    /** Execute one action outside a running Lua script, on the current client thread. */
    public void runOnce(ScriptAction action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            throw new IllegalStateException("No client world is loaded.");
        }
        if (running) {
            throw new IllegalStateException("A script is already running; stop it before using execute.");
        }
        execute(action, mc);
        if (isHoldAction(action)) {
            beginHold(action);
            running = true;
        }
    }

    // ---- per-tick driver ----

    public void tick() {
        if (!running || engine == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            ScriptRunnerMod.LOGGER.warn("[ScriptRunner] no player/level, aborting");
            abort();
            return;
        }

        installAgentInput(mc);

        // One-shot keys are released on the following tick.
        for (KeyMapping k : oneShotRelease) k.setDown(false);
        oneShotRelease.clear();

        if (waitingInput) return;

        if (holdRemaining > 0) {
            holdRemaining--;
            if (heldAction != null && heldAction.type == ScriptAction.Type.LEFT_HOLD) {
                continueLeftHold(mc);
            }
            if (holdRemaining == 0) endHeldAction(mc);
            return;
        }

        LuaScriptEngine.Outcome outcome;
        try {
            outcome = engine.resumeNext();
        } catch (RuntimeException e) {
            ScriptRunnerMod.LOGGER.error("[ScriptRunner] coroutine failed", e);
            abort();
            return;
        }

        switch (outcome) {
            case DONE -> finish();
            case ERROR -> {
                ScriptRunnerMod.LOGGER.error("[ScriptRunner] lua error: {}", engine.lastError());
                abort();
            }
            case ASK -> {
                pendingQuestion = engine.takeAsk();
                postAskMessage(mc);
                waitingInput = true;
                if (mc.player != null) {
                    mc.player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0F, 1.0F);
                }
            }
            case ACTION -> {
                ScriptAction action = engine.pollAction();
                if (action == null) {
                    finish();
                    return;
                }
                try {
                    execute(action, mc);
                } catch (Exception e) {
                    ScriptRunnerMod.LOGGER.error("[ScriptRunner] action failed: {}", action, e);
                    abort();
                    return;
                }
                if (isHoldAction(action)) beginHold(action);
            }
        }
    }

    private boolean isHoldAction(ScriptAction action) {
        return switch (action.type) {
            case WAIT, KEY_HOLD, LEFT_HOLD, MOVE, JUMP -> true;
            default -> false;
        };
    }

    /** Post the ask prompt as a local chat message with a clickable {@code [点此作答]} link. */
    private void postAskMessage(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        String raw = pendingQuestion == null ? "" : pendingQuestion;
        String body = raw.isEmpty() ? "你有一个待回答的空问题" : raw;
        Component link = Component.literal("[点此作答]")
                .setStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/sr answer"))
                        .withColor(ChatFormatting.AQUA));
        player.displayClientMessage(Component.literal(body + " ").append(link), false);
    }

    /** Open the input box for the pending ask; invoked from the clickable chat link. */
    public void openAnswerScreen() {
        if (!waitingInput || engine == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.setScreen(new AskScreen(pendingQuestion == null ? "" : pendingQuestion, this::onAnswered));
    }

    private void onAnswered(String answer) {
        waitingInput = false;
        pendingQuestion = null;
        if (engine == null) return;
        LuaScriptEngine.Outcome o = engine.resumeWithAnswer(answer);
        if (o == LuaScriptEngine.Outcome.ASK) {
            pendingQuestion = engine.takeAsk();
            postAskMessage(Minecraft.getInstance());
            waitingInput = true;
        }
    }

    private void beginHold(ScriptAction action) {
        holdRemaining = Math.max(1, action.ticks);
        heldAction = action;
    }

    private void finish() {
        releaseAll();
        running = false;
        waitingInput = false;
        ScriptRunnerMod.LOGGER.info("[ScriptRunner] finished '{}'", scriptName);
    }

    private void endHeldAction(Minecraft mc) {
        if (heldAction != null) {
            switch (heldAction.type) {
                case KEY_HOLD -> releaseKey(heldAction.keyName);
                case LEFT_HOLD -> mc.gameMode.stopDestroyBlock();
                case MOVE -> stopMovement();
                case JUMP -> AgentInput.jump = false;
                default -> { }
            }
        }
        heldAction = null;
        holdRemaining = 0;
        restoreVanillaInputIfIdle(mc);
    }

    private void releaseAll() {
        for (KeyMapping k : heldKeys) k.setDown(false);
        heldKeys.clear();
        AgentInput.clearMovement();
        AgentInput.jump = false;
        AgentInput.sneak = false;
        AgentInput.active = false;
        if (Minecraft.getInstance().gameMode != null) {
            Minecraft.getInstance().gameMode.stopDestroyBlock();
        }
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && p.input instanceof AgentInput) {
            p.input = new KeyboardInput(Minecraft.getInstance().options);
        }
    }

    // ---- action execution ----

    private void execute(ScriptAction a, Minecraft mc) {
        LocalPlayer player = mc.player;
        switch (a.type) {
            case COMMAND -> {
                ClientPacketListener conn = mc.getConnection();
                if (conn != null) conn.sendCommand(a.text);
            }
            case CHAT -> {
                ClientPacketListener conn = mc.getConnection();
                if (conn != null) conn.sendChat(a.text);
            }
            case INFO -> player.displayClientMessage(Component.literal(a.text), false);
            case SOUND -> playSound(mc, a);
            case ASK -> {
                String body = a.text.isEmpty() ? "提示" : a.text;
                player.displayClientMessage(Component.literal("[?] ").append(Component.literal(body)), false);
                player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0F, 1.0F);
            }
            case SLOT -> selectSlot(mc, a.slot);
            case LOOK_ABSOLUTE -> {
                if (!Float.isNaN(a.yaw)) player.setYRot(a.yaw);
                if (!Float.isNaN(a.pitch)) player.setXRot(Mth.clamp(a.pitch, -90F, 90F));
            }
            case LOOK_RELATIVE -> {
                player.setYRot(player.getYRot() + a.yaw);
                player.setXRot(Mth.clamp(player.getXRot() + a.pitch, -90F, 90F));
            }
            case LOOK_BLOCK -> lookAtBlock(mc, player, a);
            case LOOK_ENTITY -> lookAtEntity(mc, player, a);
            case LEFT_CLICK -> leftClick(mc, player);
            case RIGHT_CLICK -> rightClick(mc, player);
            case KEY_PRESS -> pressKeyOnce(a.keyName);
            case KEY_RELEASE -> releaseKey(a.keyName);
            case GUI_HOVER_SLOT -> ScreenActions.hoverSlot(mc.screen, ScreenActions.slotAt(mc.screen, a.slot));
            case GUI_CLICK_SLOT -> ScreenActions.clickSlot(mc.screen, ScreenActions.slotAt(mc.screen, a.slot), a.mouseButton);
            case GUI_HOVER_BUTTON -> ScreenActions.hoverButton(mc.screen, ScreenActions.buttonByText(mc.screen, a.text));
            case GUI_CLICK_BUTTON -> ScreenActions.clickButton(mc.screen, ScreenActions.buttonByText(mc.screen, a.text), a.mouseButton);
            case GUI_MOVE -> ScreenActions.moveMouse(mc.screen, a.x, a.y);
            case GUI_CLICK_AT -> ScreenActions.clickAt(mc.screen, a.x, a.y, a.mouseButton);
            case GUI_KEY -> ScreenActions.keyPressed(mc.screen, a.keyName);
            case STOP -> abort();
            default -> ScriptRunnerMod.LOGGER.warn("[ScriptRunner] unhandled action {}", a.type);
        }
    }

    private void playSound(Minecraft mc, ScriptAction a) {
        SoundEvent sound = Sounds.resolve(a.text);
        if (sound == null) {
            ScriptRunnerMod.LOGGER.warn("[ScriptRunner] unknown sound '{}'", a.text);
            return;
        }
        float pitch = Float.isNaN(a.pitch) ? 1.0F : a.pitch;
        float volume = Math.max(0.0F, a.volume);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, volume, pitch));
    }

    private void selectSlot(Minecraft mc, int slot) {
        int clamped = Mth.clamp(slot, 0, 8);
        mc.player.getInventory().selected = clamped;
        ClientPacketListener conn = mc.getConnection();
        if (conn != null) conn.send(new ServerboundSetCarriedItemPacket(clamped));
    }

    private void lookAtBlock(Minecraft mc, Player player, ScriptAction a) {
        BlockPos base = player.blockPosition();
        double tx = a.relX ? base.getX() + a.x : a.x;
        double ty = a.relY ? base.getY() + a.y : a.y;
        double tz = a.relZ ? base.getZ() + a.z : a.z;

        Vec3 target = new Vec3(tx + 0.5, ty + 0.5, tz + 0.5);
        if (a.face != null) {
            target = target.add(a.face.getStepX() * 0.5, a.face.getStepY() * 0.5, a.face.getStepZ() * 0.5);
        }
        applyLook(player, target);
    }

    private void lookAtEntity(Minecraft mc, Player player, ScriptAction a) {
        Entity target = findEntity(mc, player, a.entityName, a.entityType);
        if (target == null) {
            ScriptRunnerMod.LOGGER.warn("[ScriptRunner] no matching entity");
            return;
        }
        applyLook(player, target.getEyePosition());
    }

    @Nullable
    private Entity findEntity(Minecraft mc, Player player, @Nullable String namePrefix, @Nullable String typeId) {
        ClientLevel level = mc.level;
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : level.entitiesForRendering()) {
            if (e == player || e.isSpectator()) continue;
            if (namePrefix != null) {
                String dn = e.getDisplayName() == null ? "" : e.getDisplayName().getString();
                if (!dn.toLowerCase().contains(namePrefix.toLowerCase())) continue;
            }
            if (typeId != null) {
                ResourceLocation rl = EntityType.getKey(e.getType());
                String id = rl.toString();
                String path = rl.getNamespace().equals("minecraft") ? rl.getPath() : id;
                if (!path.equalsIgnoreCase(typeId) && !id.equalsIgnoreCase(typeId)) continue;
            }
            double d = e.distanceToSqr(player);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    private void applyLook(Player player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dx, dz) * 180.0 / Math.PI);
        float pitch = (float) -(Mth.atan2(dy, horiz) * 180.0 / Math.PI);
        player.setYRot(yaw);
        player.setXRot(Mth.clamp(pitch, -90F, 90F));
        player.setYHeadRot(yaw);
    }

    // ---- movement ----

    private void beginMove(ScriptAction action) {
        AgentInput.clearMovement();
        switch (action.text.toLowerCase(java.util.Locale.ROOT)) {
            case "forward" -> AgentInput.forward = true;
            case "back" -> AgentInput.back = true;
            case "left" -> AgentInput.left = true;
            case "right" -> AgentInput.right = true;
            default -> ScriptRunnerMod.LOGGER.warn("[ScriptRunner] unknown move direction '{}'", action.text);
        }
        AgentInput.active = true;
    }

    private void beginJump(ScriptAction action) {
        AgentInput.jump = true;
        AgentInput.active = true;
    }

    private void stopMovement() {
        AgentInput.clearMovement();
        if (!AgentInput.jump && !AgentInput.sneak) {
            AgentInput.active = false;
        }
    }

    private void installAgentInput(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (AgentInput.active && !(p.input instanceof AgentInput)) {
            p.input = new AgentInput(mc.options);
        } else if (!AgentInput.active && p.input instanceof AgentInput) {
            p.input = new KeyboardInput(mc.options);
        }
    }

    private void restoreVanillaInputIfIdle(Minecraft mc) {
        if (!AgentInput.active) {
            LocalPlayer p = mc.player;
            if (p != null && p.input instanceof AgentInput) {
                p.input = new KeyboardInput(mc.options);
            }
        }
    }

    // ---- mouse actions ----

    private HitResult crosshair(Player player) {
        double reach = player.blockInteractionRange();
        return player.pick(reach, 1.0F, false);
    }

    private void leftClick(Minecraft mc, LocalPlayer player) {
        if (mc.screen != null) {
            double[] p = guiMouse(mc);
            mc.screen.mouseClicked(p[0], p[1], 0);
            return;
        }
        HitResult hit = crosshair(player);
        if (hit instanceof EntityHitResult entityHit) {
            mc.gameMode.attack(player, entityHit.getEntity());
        } else if (hit instanceof BlockHitResult blockHit) {
            mc.gameMode.destroyBlock(blockHit.getBlockPos());
        }
        player.swing(InteractionHand.MAIN_HAND);
    }

    private void rightClick(Minecraft mc, LocalPlayer player) {
        if (mc.screen != null) {
            double[] p = guiMouse(mc);
            mc.screen.mouseClicked(p[0], p[1], 1);
            return;
        }
        HitResult hit = crosshair(player);
        InteractionHand hand = InteractionHand.MAIN_HAND;
        if (hit instanceof EntityHitResult entityHit) {
            mc.gameMode.interact(player, entityHit.getEntity(), hand);
        } else if (hit instanceof BlockHitResult blockHit) {
            mc.gameMode.useItemOn(player, hand, blockHit);
        } else {
            mc.gameMode.useItem(player, hand);
        }
    }

    /** Current mouse position in GUI (scaled) coordinates. */
    private double[] guiMouse(Minecraft mc) {
        double scale = mc.getWindow().getGuiScale();
        return new double[]{ mc.mouseHandler.xpos() / scale, mc.mouseHandler.ypos() / scale };
    }

    private void beginLeftHold(Minecraft mc, ScriptAction action) {
        HitResult hit = crosshair(mc.player);
        if (hit instanceof BlockHitResult blockHit) {
            mc.gameMode.destroyBlock(blockHit.getBlockPos());
        }
    }

    private void continueLeftHold(Minecraft mc) {
        HitResult hit = crosshair(mc.player);
        if (hit instanceof BlockHitResult blockHit) {
            mc.gameMode.continueDestroyBlock(blockHit.getBlockPos(), blockHit.getDirection());
        }
    }

    // ---- keys ----

    private void pressKeyOnce(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            // A focused screen does not read movement KeyMappings; inject the key directly.
            ScreenActions.keyPressed(mc.screen, name);
            return;
        }
        KeyMapping mapping = KeyBindings.resolve(name);
        if (mapping == null) {
            ScriptRunnerMod.LOGGER.warn("[ScriptRunner] unknown key '{}'", name);
            return;
        }
        mapping.setDown(true);
        oneShotRelease.add(mapping);
    }

    private void beginKeyHold(ScriptAction action) {
        KeyMapping mapping = KeyBindings.resolve(action.keyName);
        if (mapping == null) {
            ScriptRunnerMod.LOGGER.warn("[ScriptRunner] unknown key '{}'", action.keyName);
            return;
        }
        mapping.setDown(true);
        heldKeys.add(mapping);
    }

    private void releaseKey(String name) {
        KeyMapping mapping = KeyBindings.resolve(name);
        if (mapping == null) return;
        mapping.setDown(false);
        heldKeys.remove(mapping);
    }
}
