package com.qjz.scriptrunner;

import com.qjz.scriptrunner.client.ScriptRunnerClient;
import com.qjz.scriptrunner.command.ScriptRunnerCommands;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/**
 * Script Runner — runs a Lua script that drives the Minecraft client: execute
 * commands, look at a block / entity, attack / interact, switch hotbar slots,
 * hold keys, move, wait. Loops, conditions and variables are plain Lua.
 *
 * <p>Client-only mod. The script runs in a Lua coroutine; actions are executed
 * tick-by-tick on the client thread, and {@code ask()} blocks for input.</p>
 */
@Mod(ScriptRunnerMod.MOD_ID)
@EventBusSubscriber(modid = ScriptRunnerMod.MOD_ID)
public class ScriptRunnerMod {

    public static final String MOD_ID = "scriptrunner";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ScriptRunnerMod(IEventBus modBus, ModContainer container) {
        // Client-only utility; nothing to register on the mod bus.
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        ScriptRunnerCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ScriptRunnerClient.INSTANCE.tick();
    }
}
