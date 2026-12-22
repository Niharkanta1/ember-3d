package dev.ember3d.editor;

import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Commands;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiSelectableFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The search for commands, assets and objects by name (F3-118, ED-007). */
final class SearchBox {

    private static final String POPUP = "Search##everything";
    private static final int SHOWN = 14;

    /** One line of the result. @param run null when it cannot be chosen now */
    record Entry(String text, String what, Runnable run) {
    }

    private final ImString text = new ImString(80);
    private boolean asked;
    private int at;

    void open() {
        asked = true;
    }

    /** For the scripted checks: what was typed. */
    String text() {
        return text.get();
    }

    /** Draws it while it is open. Returns what was chosen, to be done after this frame's panels, or null. */
    Runnable draw(Commands commands, Supplier<List<String>> assets, Supplier<List<String>> objects,
            Consumer<String> openAsset, Consumer<String> selectObject) {
        if (asked) {
            text.set("");
            at = 0;
            ImGui.openPopup(POPUP);
        }
        float em = ImGui.getFontSize();
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() / 2f, ImGui.getIO().getDisplaySizeY() * 0.2f,
                ImGuiCond.Always, 0.5f, 0f);
        ImGui.setNextWindowSize(42f * em, 0f);
        if (!ImGui.beginPopup(POPUP, ImGuiWindowFlags.NoMove)) {
            asked = false;
            return null;
        }
        if (asked) {
            asked = false;
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(-1f);
        if (ImGui.inputTextWithHint("##text", "command, asset or object", text)) {
            at = 0;
        }
        List<Entry> found = find(text.get(), commands, assets.get(), objects.get(), openAsset, selectObject);
        if (ImGui.isKeyPressed(ImGuiKey.DownArrow)) {
            at++;
        }
        if (ImGui.isKeyPressed(ImGuiKey.UpArrow)) {
            at--;
        }
        at = Math.max(0, Math.min(at, Math.min(SHOWN, found.size()) - 1));
        Runnable chosen = null;
        for (int i = 0; i < Math.min(SHOWN, found.size()); i++) {
            Entry entry = found.get(i);
            ImGui.beginDisabled(entry.run() == null);
            if (ImGui.selectable(entry.text() + "##" + i, i == at, ImGuiSelectableFlags.None)) {
                chosen = entry.run();
            }
            ImGui.endDisabled();
            ImGui.sameLine(28f * em);
            ImGui.textDisabled(entry.what());
        }
        if (found.isEmpty()) {
            ImGui.textDisabled("Nothing has this in its name");
        } else if (found.size() > SHOWN) {
            ImGui.textDisabled(found.size() - SHOWN + " more");
        }
        if (!found.isEmpty() && (ImGui.isKeyPressed(ImGuiKey.Enter, false)
                || ImGui.isKeyPressed(ImGuiKey.KeypadEnter, false))) {
            chosen = found.get(at).run();
        }
        if (chosen != null || ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
        return chosen;
    }

    /** What has the text in its name: commands, then objects of the open map, then assets. */
    static List<Entry> find(String text, Commands commands, List<String> assets, List<String> objects,
            Consumer<String> openAsset, Consumer<String> selectObject) {
        List<Entry> out = new ArrayList<>();
        for (Command c : commands.search(text)) {
            String key = commands.keyText(c);
            out.add(new Entry(c.name(), c.menu() + (key.isEmpty() ? "" : "   " + key),
                    c.allowed().getAsBoolean() ? c.run() : null));
        }
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return out;
        }
        for (String object : objects) {
            if (object.toLowerCase(Locale.ROOT).contains(wanted)) {
                out.add(new Entry(object, "object", () -> selectObject.accept(object)));
            }
        }
        for (String asset : assets) {
            if (asset.toLowerCase(Locale.ROOT).contains(wanted)) {
                out.add(new Entry(asset, "asset", () -> openAsset.accept(asset)));
            }
        }
        return out;
    }
}
