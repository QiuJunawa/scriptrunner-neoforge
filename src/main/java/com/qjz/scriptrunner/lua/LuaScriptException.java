package com.qjz.scriptrunner.lua;

/** Thrown when a Lua script fails to load or run. */
public class LuaScriptException extends Exception {

    public LuaScriptException(String message) {
        super(message);
    }

    public LuaScriptException(String message, Throwable cause) {
        super(message, cause);
    }
}
