package dev.ember3d.editor;

import com.badlogic.gdx.Input;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Commands;
import dev.ember3d.devtools.internal.editor.Key;
import imgui.ImGui;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImString;
import java.util.List;
import java.util.stream.Collectors;

/** Every command with its keys, which can be changed (F3-118, ED-008). */
final class KeysPanel {

    private final Commands commands;
    private final KeysFile file;
    private final ImString filter = new ImString(64);
    private String choosing;   // the command that gets the next key
    private int waited;
    private String problem;

    KeysPanel(Commands commands, KeysFile file) {
        this.commands = commands;
        this.file = file;
    }

    /** Whether the next key is for this panel, not a command's. */
    boolean isChoosing() {
        return choosing != null;
    }

    /** Before the panel is drawn, or in its place when it is closed. */
    void follow(boolean open) {
        if (choosing == null) {
            return;
        }
        if (!open) {
            choosing = null;
            return;
        }
        Key key = waited++ == 0 ? null : Key.anyJustPressed();
        if (key != null) {
            String id = choosing;
            choosing = null;
            if (key.code() != Input.Keys.ESCAPE) {
                change(id, List.of(key));
            }
        }
    }

    private void change(String id, List<Key> keys) {
        problem = commands.change(id, keys);
        if (problem == null) {
            file.write(commands);
        }
    }

    void draw() {
        ImGui.setNextItemWidth(18f * ImGui.getFontSize());
        ImGui.inputTextWithHint("##keysFilter", "filter", filter);
        ImGui.sameLine();
        if (choosing != null) {
            ImGui.text("Press the new key for \"" + commands.find(choosing).name() + "\"; Escape leaves it");
        } else if (problem != null) {
            Tones.PROBLEM.text(problem);
        } else {
            ImGui.textDisabled("Click a key to change it");
        }
        int flags = ImGuiTableFlags.RowBg | ImGuiTableFlags.ScrollY | ImGuiTableFlags.Resizable;
        if (!ImGui.beginTable("keys", 4, flags)) {
            return;
        }
        ImGui.tableSetupColumn("Command");
        ImGui.tableSetupColumn("Keys");
        ImGui.tableSetupColumn("Works");
        ImGui.tableSetupColumn("");
        ImGui.tableSetupScrollFreeze(0, 1);
        ImGui.tableHeadersRow();
        for (Command c : commands.search(filter.get())) {
            ImGui.pushID(c.id());
            ImGui.tableNextRow();
            ImGui.tableNextColumn();
            ImGui.text(c.menu() + " > " + c.name());
            ImGui.tableNextColumn();
            List<Key> keys = commands.keys(c);
            String text = keys.isEmpty() ? "-" : keys.stream().map(Key::toString).collect(Collectors.joining(", "));
            if (ImGui.button((c.id().equals(choosing) ? "..." : text) + "###key")) {
                choosing = c.id();
                waited = 0;
                problem = null;
            }
            ImGui.tableNextColumn();
            ImGui.textDisabled(switch (c.context()) {
                case EVERYWHERE -> "everywhere";
                case TYPING -> "also while typing";
                case PANELS -> "unless typing";
                case SCENE -> "mouse over the scene";
                case TILES -> "mouse over the scene, painting tiles";
                case TERRAIN -> "mouse over the scene, sculpting terrain";
                case SHAPE -> "mouse over the scene, editing a greybox shape";
            });
            ImGui.tableNextColumn();
            if (!keys.isEmpty() && ImGui.smallButton("None")) {
                change(c.id(), List.of());
            }
            if (commands.isChanged(c)) {
                ImGui.sameLine();
                if (ImGui.smallButton("Standard")) {
                    change(c.id(), null);
                }
            }
            ImGui.popID();
        }
        ImGui.endTable();
    }
}
