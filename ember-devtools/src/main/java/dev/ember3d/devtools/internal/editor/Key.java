package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import java.util.Locale;

/**
 * A key with the modifiers it is pressed with (F3-118). Keys are taken by their place on a US keyboard, as Blender's
 * standard keys assume.
 *
 * @param code one of {@link Input.Keys}
 */
public record Key(boolean ctrl, boolean shift, boolean alt, int code) {

    public static Key of(int code) {
        return new Key(false, false, false, code);
    }

    public static Key ctrl(int code) {
        return new Key(true, false, false, code);
    }

    public static Key shift(int code) {
        return new Key(false, true, false, code);
    }

    public static Key alt(int code) {
        return new Key(false, false, true, code);
    }

    public static Key ctrlShift(int code) {
        return new Key(true, true, false, code);
    }

    /**
     * Reads what {@link #toString} writes, such as {@code Ctrl+Shift+Z}.
     *
     * @throws IllegalArgumentException when it names no key
     */
    public static Key parse(String text) {
        boolean ctrl = false;
        boolean shift = false;
        boolean alt = false;
        String rest = text.trim();
        while (true) {
            int plus = rest.indexOf('+');
            String word = plus <= 0 ? "" : rest.substring(0, plus).trim().toLowerCase(Locale.ROOT);
            if (word.equals("ctrl")) {
                ctrl = true;
            } else if (word.equals("shift")) {
                shift = true;
            } else if (word.equals("alt")) {
                alt = true;
            } else {
                break;
            }
            rest = rest.substring(plus + 1).trim();
        }
        for (int code = 0; code <= Input.Keys.MAX_KEYCODE; code++) {
            String name = name(code);
            if (name != null && name.equalsIgnoreCase(rest) && !isModifier(code)) {
                return new Key(ctrl, shift, alt, code);
            }
        }
        throw new IllegalArgumentException("\"" + text + "\" is no key");
    }

    /** Whether this key went down in this frame, with exactly these modifiers held. */
    public boolean justPressed() {
        return Gdx.input.isKeyJustPressed(code) && equals(withHeldModifiers(code));
    }

    /** The key that went down in this frame, for choosing one; null for none. */
    public static Key anyJustPressed() {
        for (int code = 1; code <= Input.Keys.MAX_KEYCODE; code++) {
            if (!isModifier(code) && name(code) != null && Gdx.input.isKeyJustPressed(code)) {
                return withHeldModifiers(code);
            }
        }
        return null;
    }

    private static Key withHeldModifiers(int code) {
        return new Key(held(Input.Keys.CONTROL_LEFT, Input.Keys.CONTROL_RIGHT),
                held(Input.Keys.SHIFT_LEFT, Input.Keys.SHIFT_RIGHT), held(Input.Keys.ALT_LEFT, Input.Keys.ALT_RIGHT),
                code);
    }

    private static boolean held(int left, int right) {
        return Gdx.input.isKeyPressed(left) || Gdx.input.isKeyPressed(right);
    }

    private static boolean isModifier(int code) {
        return code >= Input.Keys.ALT_LEFT && code <= Input.Keys.SHIFT_RIGHT
                || code == Input.Keys.CONTROL_LEFT || code == Input.Keys.CONTROL_RIGHT;
    }

    private static String name(int code) {
        return switch (code) {
            case Input.Keys.UNKNOWN -> null;
            case Input.Keys.FORWARD_DEL -> "Delete";
            case Input.Keys.DEL -> "Backspace";
            case Input.Keys.NUMPAD_DOT -> "Numpad .";
            default -> Input.Keys.toString(code);
        };
    }

    @Override
    public String toString() {
        return (ctrl ? "Ctrl+" : "") + (shift ? "Shift+" : "") + (alt ? "Alt+" : "") + name(code);
    }
}
