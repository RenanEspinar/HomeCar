package me.aap.fermata.addon.web.input;

import static android.view.KeyEvent.*;

/** Java 11 adapter of HomeCar RC4's BMW/Mercedes mappings. */
final class InputPolicy {
    enum Command { NEXT, PREVIOUS, LEFT, RIGHT, UP, DOWN, CONFIRM, BACK, PASS }
    static Command key(String profile, int code, boolean shift) {
        if ("LEGACY".equals(profile)) return Command.PASS;
        switch (code) {
            case KEYCODE_TAB: return shift ? Command.PREVIOUS : Command.NEXT;
            case KEYCODE_NAVIGATE_NEXT: return Command.NEXT;
            case KEYCODE_NAVIGATE_PREVIOUS: return Command.PREVIOUS;
            case KEYCODE_DPAD_CENTER:
            case KEYCODE_ENTER:
            case KEYCODE_NUMPAD_ENTER:
            case KEYCODE_SPACE: return Command.CONFIRM;
            case KEYCODE_BACK: return Command.BACK;
            case KEYCODE_DPAD_UP: return "MERCEDES".equals(profile) ? Command.PREVIOUS : Command.UP;
            case KEYCODE_DPAD_DOWN: return "MERCEDES".equals(profile) ? Command.NEXT : Command.DOWN;
            case KEYCODE_DPAD_LEFT: return Command.LEFT;
            case KEYCODE_DPAD_RIGHT: return Command.RIGHT;
            default: return Command.PASS;
        }
    }
}
