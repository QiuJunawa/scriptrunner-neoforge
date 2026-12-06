package com.qjz.scriptrunner.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.qjz.scriptrunner.client.ScriptRunnerClient;
import net.minecraft.commands.CommandSourceStack;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;

/** Client-side commands: {@code /scriptrunner} and its alias {@code /sr}. */
public final class ScriptRunnerCommands {

    private ScriptRunnerCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal("scriptrunner")
                .then(literal("run")
                        .then(argument("file", word())
                                .executes(ctx -> {
                                    ScriptRunnerClient.INSTANCE.run(getString(ctx, "file"));
                                    return 1;
                                })))
                .then(literal("stop").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.stop();
                    return 1;
                }))
                .then(literal("status").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.status();
                    return 1;
                }))
                .then(literal("answer").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.openAnswerScreen();
                    return 1;
                }))
                .then(literal("list").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.listScripts();
                    return 1;
                }))
                .then(literal("help").executes(ctx -> {
                    help();
                    return 1;
                }));

        dispatcher.register(root);
        dispatcher.register(literal("sr")
                .then(literal("run")
                        .then(argument("file", word())
                                .executes(ctx -> {
                                    ScriptRunnerClient.INSTANCE.run(getString(ctx, "file"));
                                    return 1;
                                })))
                .then(literal("stop").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.stop();
                    return 1;
                }))
                .then(literal("status").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.status();
                    return 1;
                }))
                .then(literal("answer").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.openAnswerScreen();
                    return 1;
                }))
                .then(literal("list").executes(ctx -> {
                    ScriptRunnerClient.INSTANCE.listScripts();
                    return 1;
                }))
                .then(literal("help").executes(ctx -> {
                    help();
                    return 1;
                })));
    }

    private static void help() {
        String[] lines = {
                "/sr run <file>   load config/scriptrunner/<file>.lua and run it",
                "/sr stop         abort the running script and release held keys",
                "/sr status       show runner progress",
                "/sr list         list available scripts",
                "",
                "Lua actions: command(cmd) | chat(msg, sends to server) | info(..., local only) | ask(..., click [点此作答], returns answer) | sound(name, volume?, pitch?) | slot(0-8)",
                "look(yaw, pitch?) | rot(dYaw, dPitch?)",
                "lookBlock(x,y,z,face?) | lookBlockRel(dx,dy,dz,face?) | lookEntity(name?,type?)",
                "left() | right() | holdLeft(ticks) | key(name) | holdKey(name,ticks) | releaseKey(name)",
                "move(dir, seconds) | jump(seconds) | wait(ticks) | sleep(seconds) | stop()",
                "Queries: player() | findBlocks(radius, filter?) | findEntities(radius, filter?) | inventory() | log(...)",
                "GUI: guiSlot(n, button?) | guiHoverSlot(n) | guiButton(text, button?) | guiHoverButton(text)",
                "     guiMove(x,y) | guiClick(x,y,button?) | guiKey(name) | hasScreen() | guiSlots() | guiButtons()",
                "Loops/conditions/variables are plain Lua (for, while, if, local, functions).",
        };
        for (String line : lines) {
            ScriptRunnerClient.INSTANCE.print(line);
        }
    }
}
