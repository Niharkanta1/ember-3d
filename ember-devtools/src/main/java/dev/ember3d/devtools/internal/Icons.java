package dev.ember3d.devtools.internal;

import java.util.List;

/**
 * The editor's icons (F3-171): letters of the icon font that Windows has. Where there is none, they are empty and the
 * words beside them say it alone. Codes are those both of Windows 10 and 11.
 */
public enum Icons {

    SAVE(0xE74E), UNDO(0xE7A7), REDO(0xE7A6), MOVE(0xE7C2), ROTATE(0xE7AD), SCALE(0xE740), WORLD(0xE774), SNAP(0xE718),
    GRID(0xE80A), SHAPES(0xE799), PLAY(0xE768), STOP(0xE71A), PHONE(0xE8EA), LOCK(0xE72E), HIDDEN(0xED1A),
    SEARCH(0xE721), THEME(0xE790), FOLDER(0xE8B7), ADD(0xE710), MODEL(0xF158), PREFAB(0xEA86), LIGHT(0xE706),
    CAMERA(0xE714), GROUP(0xE81E), GAME(0xE7FC), MARKER(0xE707), SHAPE(0xECAA), SOUND(0xE767), EFFECT(0xE945),
    TERRAIN(0xE913), TILES(0xF246), DELETE(0xE74D), EXPORT(0xEDE1), DEMO(0xE8FD), CHECK(0xE73E);

    private static boolean shown;

    private final char code;

    Icons(int code) {
        this.code = (char) code;
    }

    /** Whether the letters of the panels have these. */
    public static void show(boolean on) {
        shown = on;
    }

    public static boolean isShown() {
        return shown;
    }

    public char code() {
        return code;
    }

    /** The icon and the text, or the text alone. */
    public String before(String text) {
        return shown ? code + "  " + text : text;
    }

    /** The icon, or a text in its place. */
    public String or(String text) {
        return shown ? String.valueOf(code) : text;
    }

    /** Which letters a font has to have. */
    public static short[] ranges() {
        List<Icons> all = List.of(values());
        short[] out = new short[all.size() * 2 + 1];
        for (int i = 0; i < all.size(); i++) {
            out[i * 2] = (short) all.get(i).code;
            out[i * 2 + 1] = (short) all.get(i).code;
        }
        return out;
    }
}
