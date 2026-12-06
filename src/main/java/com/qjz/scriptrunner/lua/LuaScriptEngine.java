package com.qjz.scriptrunner.lua;

import com.qjz.scriptrunner.ScriptRunnerMod;
import com.qjz.scriptrunner.client.ScreenActions;
import com.qjz.scriptrunner.core.ScriptAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaThread;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.JsePlatform;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Coroutine-backed Lua engine.
 *
 * <p>The script runs inside a {@link LuaThread}. Each action function stores one
 * {@link ScriptAction} in the pending slot and yields control back to the
 * runner; the runner executes it on the client thread, then resumes the
 * coroutine for the next step. {@code ask()} yields and waits for a player
 * answer typed into the on-screen input box; the answer is fed back as the
 * return value of {@code ask()}.</p>
 *
 * <p>Loops, conditions, variables and functions are plain Lua. Action building
 * only records parameters — no game state is mutated here; execution happens on
 * the runner's client-thread tick.</p>
 */
public final class LuaScriptEngine {

    /** What the runner should do after resuming the coroutine one step. */
    public enum Outcome {
        /** One action is waiting in {@link #pending}. */
        ACTION,
        /** Coroutine paused on {@code ask()}; waiting for player input. */
        ASK,
        /** Coroutine finished normally. */
        DONE,
        /** Lua error; see {@link #lastError}. */
        ERROR
    }

    private final Globals globals;
    private final LuaThread co;
    private final String scriptName;

    /** Single action handed to the runner, filled on the coroutine thread, read on the client thread. */
    private volatile ScriptAction pending;
    /** Question text waiting for an {@code ask()} answer. */
    private volatile String pendingAsk;
    private volatile boolean aborted;
    private volatile String lastError;

    public LuaScriptEngine(String source, String name) throws LuaScriptException {
        this.scriptName = name;
        this.globals = JsePlatform.standardGlobals();
        registerAll();
        try {
            LuaValue chunk = globals.load(source, name);
            this.co = new LuaThread(globals, chunk);
        } catch (RuntimeException e) {
            throw new LuaScriptException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    // ---- runner-facing driver ----

    /** Resume the coroutine one step (start it, or continue after an action/answer). */
    public Outcome resumeNext() {
        if (aborted) return Outcome.DONE;
        Varargs r = co.resume(LuaValue.NIL);
        return classify(r);
    }

    /** Resume a paused {@code ask()} with the player's typed answer. */
    public Outcome resumeWithAnswer(String answer) {
        if (aborted) return Outcome.DONE;
        Varargs r = co.resume(LuaValue.valueOf(answer == null ? "" : answer));
        return classify(r);
    }

    public ScriptAction pollAction() {
        ScriptAction a = pending;
        pending = null;
        return a;
    }

    public String takeAsk() {
        String q = pendingAsk;
        pendingAsk = null;
        return q;
    }

    public String lastError() {
        return lastError;
    }

    public String scriptName() {
        return scriptName;
    }

    public void abort() {
        aborted = true;
    }

    public boolean isAborted() {
        return aborted;
    }

    private Outcome classify(Varargs r) {
        LuaValue ok = r.arg(1);
        if (!ok.toboolean()) {
            lastError = r.arg(2).tojstring();
            return Outcome.ERROR;
        }
        LuaValue tag = r.arg(2);
        if (tag.isnil()) return Outcome.DONE;
        String t = tag.tojstring();
        if ("ask".equals(t)) return Outcome.ASK;
        return Outcome.ACTION;
    }

    // ---- action queueing (coroutine yields after storing the action) ----

    private void queueAction(ScriptAction action) {
        pending = action;
        globals.yield(LuaValue.valueOf("action"));
    }

    private void registerAll() {
        register("command", args -> {
            String cmd = optStr(args, 1, "").trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            if (!cmd.isEmpty()) queueAction(ScriptAction.builder(ScriptAction.Type.COMMAND).text(cmd).build());
            return LuaValue.NIL;
        });
        register("chat", args -> {
            String msg = optStr(args, 1, "");
            if (!msg.isEmpty()) queueAction(ScriptAction.builder(ScriptAction.Type.CHAT).text(msg).build());
            return LuaValue.NIL;
        });
        register("info", args -> {
            String msg = joinArgs(args);
            if (!msg.isEmpty()) queueAction(ScriptAction.builder(ScriptAction.Type.INFO).text(msg).build());
            return LuaValue.NIL;
        });
        register("ask", args -> {
            pendingAsk = joinArgs(args);
            Varargs ret = globals.yield(LuaValue.valueOf("ask"));
            LuaValue ans = ret.arg(1);
            return ans.isnil() ? LuaValue.NIL : ans;
        });
        register("sound", args -> {
            String name = optStr(args, 1, "");
            float volume = (float) optNum(args, 2, 1.0);
            float pitch = (float) optNum(args, 3, 1.0);
            if (!name.isEmpty()) {
                queueAction(ScriptAction.builder(ScriptAction.Type.SOUND)
                        .text(name).volume(volume).rotation(Float.NaN, pitch).build());
            }
            return LuaValue.NIL;
        });
        register("slot", args -> {
            int slot = optInt(args, 1, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.SLOT).slot(slot).build());
            return LuaValue.NIL;
        });
        register("look", args -> {
            float yaw = (float) optNum(args, 1, Float.NaN);
            float pitch = (float) optNum(args, 2, Float.NaN);
            queueAction(ScriptAction.builder(ScriptAction.Type.LOOK_ABSOLUTE).rotation(yaw, pitch).build());
            return LuaValue.NIL;
        });
        register("rot", args -> {
            float dYaw = (float) optNum(args, 1, 0);
            float dPitch = (float) optNum(args, 2, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.LOOK_RELATIVE).rotation(dYaw, dPitch).build());
            return LuaValue.NIL;
        });
        register("lookBlock", args -> {
            double x = optNum(args, 1, 0), y = optNum(args, 2, 0), z = optNum(args, 3, 0);
            Direction face = faceOf(args, 4);
            queueAction(ScriptAction.builder(ScriptAction.Type.LOOK_BLOCK)
                    .pos(x, y, z, false, false, false).face(face).build());
            return LuaValue.NIL;
        });
        register("lookBlockRel", args -> {
            double x = optNum(args, 1, 0), y = optNum(args, 2, 0), z = optNum(args, 3, 0);
            Direction face = faceOf(args, 4);
            queueAction(ScriptAction.builder(ScriptAction.Type.LOOK_BLOCK)
                    .pos(x, y, z, true, true, true).face(face).build());
            return LuaValue.NIL;
        });
        register("lookEntity", args -> {
            String entityName = args.arg(1).isnil() ? null : optStr(args, 1, null);
            String entityType = args.arg(2).isnil() ? null : optStr(args, 2, null);
            queueAction(ScriptAction.builder(ScriptAction.Type.LOOK_ENTITY)
                    .entityName(entityName).entityType(entityType).build());
            return LuaValue.NIL;
        });
        register("left", args -> {
            queueAction(ScriptAction.builder(ScriptAction.Type.LEFT_CLICK).build());
            return LuaValue.NIL;
        });
        register("right", args -> {
            queueAction(ScriptAction.builder(ScriptAction.Type.RIGHT_CLICK).build());
            return LuaValue.NIL;
        });
        register("holdLeft", args -> {
            int ticks = Math.max(1, optInt(args, 1, 20));
            queueAction(ScriptAction.builder(ScriptAction.Type.LEFT_HOLD).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("key", args -> {
            String keyName = optStr(args, 1, "");
            queueAction(ScriptAction.builder(ScriptAction.Type.KEY_PRESS).keyName(keyName).build());
            return LuaValue.NIL;
        });
        register("holdKey", args -> {
            String keyName = optStr(args, 1, "");
            int ticks = Math.max(1, optInt(args, 2, 20));
            queueAction(ScriptAction.builder(ScriptAction.Type.KEY_HOLD).keyName(keyName).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("releaseKey", args -> {
            String keyName = optStr(args, 1, "");
            queueAction(ScriptAction.builder(ScriptAction.Type.KEY_RELEASE).keyName(keyName).build());
            return LuaValue.NIL;
        });
        register("move", args -> {
            String dir = optStr(args, 1, "forward").toLowerCase(Locale.ROOT);
            int ticks = secondsToTicks(optNum(args, 2, 0.25));
            queueAction(ScriptAction.builder(ScriptAction.Type.MOVE).text(dir).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("jump", args -> {
            int ticks = secondsToTicks(optNum(args, 1, 0.5));
            queueAction(ScriptAction.builder(ScriptAction.Type.JUMP).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("wait", args -> {
            int ticks = Math.max(0, optInt(args, 1, 1));
            queueAction(ScriptAction.builder(ScriptAction.Type.WAIT).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("sleep", args -> {
            int ticks = Math.max(1, secondsToTicks(optNum(args, 1, 0.25)));
            queueAction(ScriptAction.builder(ScriptAction.Type.WAIT).ticks(ticks).build());
            return LuaValue.NIL;
        });
        register("stop", args -> {
            queueAction(ScriptAction.builder(ScriptAction.Type.STOP).build());
            return LuaValue.NIL;
        });

        // ---- GUI / window-level actions ----
        register("guiSlot", args -> {
            int index = optInt(args, 1, 1) - 1;
            int button = optInt(args, 2, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_CLICK_SLOT).slot(index).mouseButton(button).build());
            return LuaValue.NIL;
        });
        register("guiHoverSlot", args -> {
            int index = optInt(args, 1, 1) - 1;
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_HOVER_SLOT).slot(index).build());
            return LuaValue.NIL;
        });
        register("guiButton", args -> {
            String text = optStr(args, 1, "");
            int button = optInt(args, 2, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_CLICK_BUTTON).text(text).mouseButton(button).build());
            return LuaValue.NIL;
        });
        register("guiHoverButton", args -> {
            String text = optStr(args, 1, "");
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_HOVER_BUTTON).text(text).build());
            return LuaValue.NIL;
        });
        register("guiMove", args -> {
            double x = optNum(args, 1, 0), y = optNum(args, 2, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_MOVE).pos(x, y, 0, false, false, false).build());
            return LuaValue.NIL;
        });
        register("guiClick", args -> {
            double x = optNum(args, 1, 0), y = optNum(args, 2, 0);
            int button = optInt(args, 3, 0);
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_CLICK_AT).pos(x, y, 0, false, false, false).mouseButton(button).build());
            return LuaValue.NIL;
        });
        register("guiKey", args -> {
            String keyName = optStr(args, 1, "");
            queueAction(ScriptAction.builder(ScriptAction.Type.GUI_KEY).keyName(keyName).build());
            return LuaValue.NIL;
        });

        // ---- read-only query API (state at the moment the query runs) ----
        register("player", args -> playerTable());
        register("findBlocks", args -> {
            int radius = (int) optNum(args, 1, 6);
            String filter = args.arg(2).isnil() ? null : optStr(args, 2, null);
            return blocksTable(radius, filter);
        });
        register("findEntities", args -> {
            int radius = (int) optNum(args, 1, 8);
            String filter = args.arg(2).isnil() ? null : optStr(args, 2, null);
            return entitiesTable(radius, filter);
        });
        register("inventory", args -> inventoryTable());
        register("log", args -> {
            ScriptRunnerMod.LOGGER.info("[ScriptRunner/lua] {}", joinArgs(args));
            return LuaValue.NIL;
        });
        register("hasScreen", args -> LuaValue.valueOf(Minecraft.getInstance().screen != null));
        register("screenTitle", args -> screenTitle());
        register("guiSlots", args -> guiSlotsTable());
        register("guiButtons", args -> guiButtonsTable());
    }

    // ---- helpers ----

    private interface Fn {
        Varargs invoke(Varargs args);
    }

    private void register(String name, Fn fn) {
        globals.set(name, new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return fn.invoke(args);
            }
        });
    }

    /** Join all arguments with a space; numbers and strings both render via {@code tojstring}. */
    private static String joinArgs(Varargs args) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= args.narg(); i++) {
            if (i > 1) sb.append(' ');
            sb.append(args.arg(i).tojstring());
        }
        return sb.toString();
    }

    private static String optStr(Varargs args, int i, String def) {
        LuaValue v = args.arg(i);
        return v.isnil() ? def : v.tojstring();
    }

    private static int optInt(Varargs args, int i, int def) {
        LuaValue v = args.arg(i);
        return v.isnil() ? def : v.toint();
    }

    private static double optNum(Varargs args, int i, double def) {
        LuaValue v = args.arg(i);
        return v.isnil() ? def : v.todouble();
    }

    private static Direction faceOf(Varargs args, int i) {
        LuaValue v = args.arg(i);
        if (v.isnil()) return null;
        try {
            return Direction.valueOf(v.tojstring().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int secondsToTicks(double seconds) {
        return (int) Math.max(1, Math.min(200, Math.round(seconds * 20.0)));
    }

    private LuaTable playerTable() {
        LuaTable t = new LuaTable();
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return t;
        t.set("x", p.getX());
        t.set("y", p.getY());
        t.set("z", p.getZ());
        t.set("yaw", p.getYRot());
        t.set("pitch", p.getXRot());
        t.set("health", p.getHealth());
        t.set("maxHealth", p.getMaxHealth());
        t.set("food", p.getFoodData().getFoodLevel());
        t.set("level", p.experienceLevel);
        t.set("slot", p.getInventory().selected);
        return t;
    }

    private LuaTable blocksTable(int radius, String filter) {
        LuaTable out = new LuaTable();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return out;
        int r = Math.max(1, Math.min(12, radius));
        String f = filter == null ? "" : filter.toLowerCase(Locale.ROOT).trim();
        BlockPos center = p.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (!mc.level.isLoaded(pos)) continue;
            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir()) continue;
            String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            String name = state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
            if (!f.isEmpty() && !key.contains(f) && !name.contains(f)) continue;
            found.add(pos.immutable());
        }
        found.sort(Comparator.comparingDouble(center::distSqr));
        int n = 0;
        for (BlockPos pos : found) {
            if (n >= 20) break;
            BlockState state = mc.level.getBlockState(pos);
            LuaTable row = new LuaTable();
            row.set("x", pos.getX());
            row.set("y", pos.getY());
            row.set("z", pos.getZ());
            row.set("name", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            row.set("dist", Math.sqrt(center.distSqr(pos)));
            out.set(++n, row);
        }
        return out;
    }

    private LuaTable entitiesTable(int radius, String filter) {
        LuaTable out = new LuaTable();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return out;
        int r = Math.max(1, Math.min(16, radius));
        String f = filter == null ? "" : filter.toLowerCase(Locale.ROOT).trim();
        List<Entity> entities = new ArrayList<>(mc.level.getEntities(p,
                new AABB(p.blockPosition()).inflate(r), e -> e != p && e.isAlive()));
        entities.removeIf(e -> {
            if (f.isEmpty()) return false;
            String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().toLowerCase(Locale.ROOT);
            String name = e.getName().getString().toLowerCase(Locale.ROOT);
            return !type.contains(f) && !name.contains(f);
        });
        entities.sort(Comparator.comparingDouble(p::distanceToSqr));
        int n = 0;
        for (Entity e : entities) {
            if (n >= 20) break;
            LuaTable row = new LuaTable();
            row.set("name", e.getName().getString());
            row.set("type", BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
            Vec3 pos = e.position();
            row.set("x", pos.x);
            row.set("y", pos.y);
            row.set("z", pos.z);
            row.set("dist", Math.sqrt(p.distanceToSqr(e)));
            out.set(++n, row);
        }
        return out;
    }

    private LuaTable guiSlotsTable() {
        LuaTable out = new LuaTable();
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null) return out;
        List<Slot> slots = ScreenActions.orderedSlots(screen);
        int n = 0;
        for (Slot slot : slots) {
            LuaTable row = new LuaTable();
            row.set("index", slot.index);
            row.set("x", slot.x);
            row.set("y", slot.y);
            ItemStack stack = slot.getItem();
            row.set("name", stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            row.set("count", stack.getCount());
            out.set(++n, row);
        }
        return out;
    }

    private LuaTable guiButtonsTable() {
        LuaTable out = new LuaTable();
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null) return out;
        int n = 0;
        for (Button button : ScreenActions.buttons(screen)) {
            LuaTable row = new LuaTable();
            row.set("text", button.getMessage().getString());
            row.set("x", button.getX());
            row.set("y", button.getY());
            row.set("w", button.getWidth());
            row.set("h", button.getHeight());
            out.set(++n, row);
        }
        return out;
    }

    private LuaValue screenTitle() {
        Screen screen = Minecraft.getInstance().screen;
        return LuaValue.valueOf(screen == null ? "" : screen.getTitle().getString());
    }

    private LuaTable inventoryTable() {
        LuaTable out = new LuaTable();
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return out;
        Inventory inv = p.getInventory();
        int size = Math.min(36, inv.getContainerSize());
        for (int i = 0; i < size; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            LuaTable row = new LuaTable();
            row.set("name", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            row.set("count", stack.getCount());
            out.set(i, row);
        }
        return out;
    }
}
