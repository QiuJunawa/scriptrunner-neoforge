package com.qjz.scriptrunner.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * Modal input box shown while a script's {@code ask()} is blocked. The answer
 * is handed back to the runner on Enter; Escape cancels with an empty string.
 * Always runs on the client thread.
 */
public final class AskScreen extends Screen {

    private final String question;
    private final Consumer<String> onDone;
    private EditBox input;
    private boolean finished;

    public AskScreen(String question, Consumer<String> onDone) {
        super(Component.literal("ScriptRunner 询问"));
        this.question = question == null ? "" : question;
        this.onDone = onDone;
    }

    @Override
    protected void init() {
        int width = Math.min(320, this.width - 40);
        int x = (this.width - width) / 2;
        int y = this.height / 2 - 10;

        this.input = new EditBox(this.font, x, y, width, 20, Component.literal("answer"));
        this.input.setMaxLength(256);
        this.input.setHint(Component.literal("输入后回车确认，Esc 取消"));
        this.addRenderableWidget(this.input);
        this.setInitialFocus(this.input);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int width = Math.min(320, this.width - 40);
        int x = (this.width - width) / 2;
        String q = this.question.isEmpty() ? "你有一个待回答的空问题" : this.question;
        g.drawString(this.font, q, x, this.height / 2 - 30, 0xFFFFFFFF, true);
        g.drawString(this.font, "回车确认 · Esc 取消", x, this.height / 2 + 24, 0xFF9E9E9E, false);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            finish(this.input == null ? "" : this.input.getValue().strip());
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            finish("");
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void finish(String answer) {
        if (finished) return;
        finished = true;
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
        onDone.accept(answer);
    }

    @Override
    public void onClose() {
        finish("");
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
