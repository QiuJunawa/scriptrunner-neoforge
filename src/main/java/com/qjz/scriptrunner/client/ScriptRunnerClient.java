package com.qjz.scriptrunner.client;

import com.qjz.scriptrunner.ScriptRunnerMod;
import com.qjz.scriptrunner.command.JsonArgs;
import com.qjz.scriptrunner.core.ScriptAction;
import com.qjz.scriptrunner.core.ScriptRunner;
import com.qjz.scriptrunner.lua.LuaScriptEngine;
import com.qjz.scriptrunner.lua.LuaScriptException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Client-side facade: owns the {@link ScriptRunner}, resolves Lua scripts
 * under {@code config/scriptrunner/}, and reports back to the player chat.
 */
public final class ScriptRunnerClient {

    public static final ScriptRunnerClient INSTANCE = new ScriptRunnerClient();

    private final ScriptRunner runner = new ScriptRunner();
    private Path scriptDir;

    private ScriptRunnerClient() {}

    public void tick() {
        runner.tick();
    }

    public ScriptRunner runner() {
        return runner;
    }

    private Path scriptDir() {
        if (scriptDir == null) {
            scriptDir = Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("scriptrunner");
        }
        return scriptDir;
    }

    /** Load and start a Lua script by file name. Absolute paths are accepted directly. */
    public void run(String fileName) {
        ensureDir();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            reply("You must be in a world to run a script.", ChatFormatting.RED);
            return;
        }

        Path path = resolveScript(fileName);
        if (path == null || !Files.isRegularFile(path)) {
            reply("Script not found: " + fileName, ChatFormatting.RED);
            return;
        }

        String source;
        try {
            source = Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            reply("Failed to read script: " + e.getMessage(), ChatFormatting.RED);
            ScriptRunnerMod.LOGGER.error("[ScriptRunner] read failed", e);
            return;
        }

        LuaScriptEngine engine;
        try {
            engine = new LuaScriptEngine(source, path.getFileName().toString());
        } catch (LuaScriptException e) {
            reply("Lua error: " + e.getMessage(), ChatFormatting.RED);
            ScriptRunnerMod.LOGGER.error("[ScriptRunner] lua failed", e);
            return;
        }

        runner.start(fileName, engine);
        reply("Running '" + fileName + "'.", ChatFormatting.GREEN);
    }

    /** Execute one action by name with JSON arguments, outside a running Lua script. */
    public void execute(String actionName, Map<String, Object> args) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            reply("You must be in a world to execute an action.", ChatFormatting.RED);
            return;
        }
        try {
            ScriptAction action = createAction(actionName, args == null ? Map.of() : args);
            runner.runOnce(action);
            reply("Executed '" + actionName + "'.", ChatFormatting.GREEN);
        } catch (RuntimeException e) {
            reply("Execute failed: " + e.getMessage(), ChatFormatting.RED);
            ScriptRunnerMod.LOGGER.error("[ScriptRunner] execute failed: {}", actionName, e);
        }
    }

    private ScriptAction createAction(String actionName, Map<String, Object> args) {
        String name = actionName == null ? "" : actionName.toLowerCase(Locale.ROOT);
        ScriptAction.Builder builder = switch (name) {
            case "chat" -> ScriptAction.builder(ScriptAction.Type.CHAT)
                    .text(JsonArgs.asString(args.get("message"), ""));
            case "command" -> {
                String command = JsonArgs.asString(args.get("command"), "").trim();
                if (command.startsWith("/")) command = command.substring(1);
                yield ScriptAction.builder(ScriptAction.Type.COMMAND).text(command);
            }
            case "info" -> ScriptAction.builder(ScriptAction.Type.INFO)
                    .text(JsonArgs.asString(args.get("message"), ""));
            case "sound" -> ScriptAction.builder(ScriptAction.Type.SOUND)
                    .text(JsonArgs.asString(args.get("name"), ""))
                    .volume((float) JsonArgs.asDouble(args.get("volume"), 1.0));
            case "slot" -> ScriptAction.builder(ScriptAction.Type.SLOT)
                    .slot(JsonArgs.asInt(args.get("slot"), 0));
            case "look" -> ScriptAction.builder(ScriptAction.Type.LOOK_ABSOLUTE)
                    .rotation((float) JsonArgs.asDouble(args.get("yaw"), Float.NaN),
                            (float) JsonArgs.asDouble(args.get("pitch"), Float.NaN));
            case "rot" -> ScriptAction.builder(ScriptAction.Type.LOOK_RELATIVE)
                    .rotation((float) JsonArgs.asDouble(args.get("yaw"), 0),
                            (float) JsonArgs.asDouble(args.get("pitch"), 0));
            case "left" -> ScriptAction.builder(ScriptAction.Type.LEFT_CLICK);
            case "right" -> ScriptAction.builder(ScriptAction.Type.RIGHT_CLICK);
            case "holdLeft" -> ScriptAction.builder(ScriptAction.Type.LEFT_HOLD)
                    .ticks(Math.max(1, JsonArgs.asInt(args.get("ticks"), 20)));
            case "key" -> ScriptAction.builder(ScriptAction.Type.KEY_PRESS)
                    .keyName(JsonArgs.asString(args.get("key"), ""));
            case "holdKey" -> ScriptAction.builder(ScriptAction.Type.KEY_HOLD)
                    .keyName(JsonArgs.asString(args.get("key"), ""))
                    .ticks(Math.max(1, JsonArgs.asInt(args.get("ticks"), 20)));
            case "releaseKey" -> ScriptAction.builder(ScriptAction.Type.KEY_RELEASE)
                    .keyName(JsonArgs.asString(args.get("key"), ""));
            case "move" -> ScriptAction.builder(ScriptAction.Type.MOVE)
                    .text(JsonArgs.asString(args.get("direction"), "forward"))
                    .ticks(secondsToTicks(JsonArgs.asDouble(args.get("seconds"), 0.25)));
            case "jump" -> ScriptAction.builder(ScriptAction.Type.JUMP)
                    .ticks(secondsToTicks(JsonArgs.asDouble(args.get("seconds"), 0.5)));
            case "wait" -> ScriptAction.builder(ScriptAction.Type.WAIT)
                    .ticks(Math.max(0, JsonArgs.asInt(args.get("ticks"), 1)));
            default -> throw new IllegalArgumentException("Unknown execute action: " + actionName);
        };
        return builder.build();
    }

    private static int secondsToTicks(double seconds) {
        return (int) Math.max(1, Math.min(200, Math.round(seconds * 20.0)));
    }

    public void stop() {
        if (runner.isRunning()) {
            runner.abort();
            reply("Script stopped.", ChatFormatting.YELLOW);
        } else {
            reply("No script is running.", ChatFormatting.GRAY);
        }
    }

    public void status() {
        reply(runner.statusLine(), ChatFormatting.AQUA);
    }

    /** Open the input box for the pending {@code ask()}; bound to the clickable chat link. */
    public void openAnswerScreen() {
        runner.openAnswerScreen();
    }

    /** Print an arbitrary informational line to chat (used by /sr help). */
    public void print(String message) {
        reply(message, ChatFormatting.GRAY);
    }

    public void listScripts() {
        ensureDir();
        Path dir = scriptDir();
        if (!Files.isDirectory(dir)) {
            reply("Script directory does not exist yet: " + dir, ChatFormatting.GRAY);
            return;
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".lua"))
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .forEach(names::add);
        } catch (IOException e) {
            reply("Failed to list scripts: " + e.getMessage(), ChatFormatting.RED);
            return;
        }
        if (names.isEmpty()) {
            reply("No .lua scripts in " + dir, ChatFormatting.GRAY);
        } else {
            reply("Scripts: " + String.join(", ", names), ChatFormatting.AQUA);
        }
    }

    private Path resolveScript(String fileName) {
        Path candidate = Path.of(fileName);
        if (candidate.isAbsolute()) return candidate;
        // Also accept paths that climb out of the config dir deliberately.
        Path inDir = scriptDir().resolve(fileName).normalize();
        if (Files.exists(inDir)) return inDir;
        // Fall back to a path relative to the game directory.
        Path inGameDir = Minecraft.getInstance().gameDirectory.toPath().resolve(fileName).normalize();
        return Files.exists(inGameDir) ? inGameDir : inDir;
    }

    /** Make sure the script directory exists before reading/listing. */
    private void ensureDir() {
        try {
            Files.createDirectories(scriptDir());
        } catch (IOException e) {
            ScriptRunnerMod.LOGGER.error("[ScriptRunner] cannot create script dir", e);
        }
    }

    private void reply(String message, ChatFormatting color) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[ScriptRunner] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(message).withStyle(color)));
        } else {
            ScriptRunnerMod.LOGGER.info("[ScriptRunner] {}", message);
        }
    }
}
