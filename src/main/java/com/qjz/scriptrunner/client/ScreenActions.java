package com.qjz.scriptrunner.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Helpers for driving an open {@link Screen} from a script: list slots/buttons,
 * resolve their GUI coordinates, move the mouse, click and inject key presses.
 *
 * <p>All coordinates are GUI (scaled) coordinates, the same space {@link Slot#x},
 * {@link Slot#y} and widget bounds live in. Methods are no-ops / return null when
 * no matching screen or widget is present.</p>
 */
public final class ScreenActions {

    private ScreenActions() {}

    // ---- slots ----

    /** Container slots sorted top-left → bottom-right (by row, then column). */
    public static List<Slot> orderedSlots(Screen screen) {
        List<Slot> out = new ArrayList<>();
        if (screen instanceof AbstractContainerScreen<?> acs) {
            AbstractContainerMenu menu = acs.getMenu();
            if (menu != null) {
                out.addAll(menu.slots);
            }
        }
        out.sort(Comparator.comparingInt((Slot s) -> s.y).thenComparingInt(s -> s.x));
        return out;
    }

    /** Slot at the given top-left → bottom-right order index (0-based). */
    public static Slot slotAt(Screen screen, int index) {
        List<Slot> slots = orderedSlots(screen);
        return index >= 0 && index < slots.size() ? slots.get(index) : null;
    }

    public static boolean isContainer(Screen screen) {
        return screen instanceof AbstractContainerScreen<?>;
    }

    // ---- buttons ----

    /** First visible button whose message contains the given text (case-insensitive). */
    public static Button buttonByText(Screen screen, String text) {
        if (screen == null || text == null) return null;
        String needle = text.toLowerCase(Locale.ROOT).trim();
        for (GuiEventListener listener : screen.children()) {
            if (listener instanceof Button button) {
                String label = button.getMessage().getString().toLowerCase(Locale.ROOT);
                if (needle.isEmpty() || label.contains(needle)) {
                    return button;
                }
            }
        }
        return null;
    }

    public static List<Button> buttons(Screen screen) {
        List<Button> out = new ArrayList<>();
        if (screen != null) {
            for (GuiEventListener listener : screen.children()) {
                if (listener instanceof Button button) {
                    out.add(button);
                }
            }
        }
        return out;
    }

    // ---- mouse ----

    /** Move the mouse over a slot and fire {@code mouseMoved} so it highlights. */
    public static void hoverSlot(Screen screen, Slot slot) {
        if (screen == null || slot == null) return;
        screen.mouseMoved(slot.x + 8.0, slot.y + 8.0);
    }

    /** Click a slot (0 = left, 1 = right) through the screen's click routing. */
    public static void clickSlot(Screen screen, Slot slot, int button) {
        if (screen == null || slot == null) return;
        double cx = slot.x + 8.0;
        double cy = slot.y + 8.0;
        screen.mouseMoved(cx, cy);
        screen.mouseClicked(cx, cy, button);
    }

    /** Move the mouse over a button so it highlights. */
    public static void hoverButton(Screen screen, Button button) {
        if (screen == null || button == null) return;
        screen.mouseMoved(button.getX() + button.getWidth() / 2.0,
                button.getY() + button.getHeight() / 2.0);
    }

    /** Click a button at its bounding-box center. */
    public static void clickButton(Screen screen, Button button, int buttonIndex) {
        if (screen == null || button == null) return;
        double cx = button.getX() + button.getWidth() / 2.0;
        double cy = button.getY() + button.getHeight() / 2.0;
        screen.mouseMoved(cx, cy);
        screen.mouseClicked(cx, cy, buttonIndex);
    }

    public static void moveMouse(Screen screen, double x, double y) {
        if (screen != null) screen.mouseMoved(x, y);
    }

    public static void clickAt(Screen screen, double x, double y, int button) {
        if (screen == null) return;
        screen.mouseMoved(x, y);
        screen.mouseClicked(x, y, button);
    }

    // ---- keyboard ----

    /** Inject a key press into the current screen. Name → GLFW key code. */
    public static boolean keyPressed(Screen screen, String name) {
        if (screen == null || name == null) return false;
        int code = glfwCode(name);
        if (code == GLFW.GLFW_KEY_UNKNOWN) return false;
        return screen.keyPressed(code, 0, 0);
    }

    /** Map a script key name onto a GLFW key code; {@link GLFW#GLFW_KEY_UNKNOWN} if unknown. */
    public static int glfwCode(String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        return switch (n) {
            case "esc", "escape" -> GLFW.GLFW_KEY_ESCAPE;
            case "enter", "return", "confirm" -> GLFW.GLFW_KEY_ENTER;
            case "tab" -> GLFW.GLFW_KEY_TAB;
            case "space", "spacebar", "jump" -> GLFW.GLFW_KEY_SPACE;
            case "backspace" -> GLFW.GLFW_KEY_BACKSPACE;
            case "shift", "sneak" -> GLFW.GLFW_KEY_LEFT_SHIFT;
            case "ctrl", "control" -> GLFW.GLFW_KEY_LEFT_CONTROL;
            case "alt" -> GLFW.GLFW_KEY_LEFT_ALT;
            case "left" -> GLFW.GLFW_KEY_LEFT;
            case "right" -> GLFW.GLFW_KEY_RIGHT;
            case "up" -> GLFW.GLFW_KEY_UP;
            case "down" -> GLFW.GLFW_KEY_DOWN;
            case "a" -> GLFW.GLFW_KEY_A;
            case "b" -> GLFW.GLFW_KEY_B;
            case "c" -> GLFW.GLFW_KEY_C;
            case "d" -> GLFW.GLFW_KEY_D;
            case "e" -> GLFW.GLFW_KEY_E;
            case "f" -> GLFW.GLFW_KEY_F;
            case "g" -> GLFW.GLFW_KEY_G;
            case "h" -> GLFW.GLFW_KEY_H;
            case "i" -> GLFW.GLFW_KEY_I;
            case "j" -> GLFW.GLFW_KEY_J;
            case "k" -> GLFW.GLFW_KEY_K;
            case "l" -> GLFW.GLFW_KEY_L;
            case "m" -> GLFW.GLFW_KEY_M;
            case "n" -> GLFW.GLFW_KEY_N;
            case "o" -> GLFW.GLFW_KEY_O;
            case "p" -> GLFW.GLFW_KEY_P;
            case "q" -> GLFW.GLFW_KEY_Q;
            case "r" -> GLFW.GLFW_KEY_R;
            case "s" -> GLFW.GLFW_KEY_S;
            case "t" -> GLFW.GLFW_KEY_T;
            case "u" -> GLFW.GLFW_KEY_U;
            case "v" -> GLFW.GLFW_KEY_V;
            case "w" -> GLFW.GLFW_KEY_W;
            case "x" -> GLFW.GLFW_KEY_X;
            case "y" -> GLFW.GLFW_KEY_Y;
            case "z" -> GLFW.GLFW_KEY_Z;
            case "0" -> GLFW.GLFW_KEY_0;
            case "1" -> GLFW.GLFW_KEY_1;
            case "2" -> GLFW.GLFW_KEY_2;
            case "3" -> GLFW.GLFW_KEY_3;
            case "4" -> GLFW.GLFW_KEY_4;
            case "5" -> GLFW.GLFW_KEY_5;
            case "6" -> GLFW.GLFW_KEY_6;
            case "7" -> GLFW.GLFW_KEY_7;
            case "8" -> GLFW.GLFW_KEY_8;
            case "9" -> GLFW.GLFW_KEY_9;
            default -> {
                // Single raw character: use its upper-case code point.
                if (n.length() == 1) {
                    yield Character.toUpperCase(n.charAt(0));
                }
                yield GLFW.GLFW_KEY_UNKNOWN;
            }
        };
    }
}
