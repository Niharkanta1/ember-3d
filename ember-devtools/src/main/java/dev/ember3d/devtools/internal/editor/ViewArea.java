package dev.ember3d.devtools.internal.editor;

import imgui.ImDrawList;
import imgui.ImGui;
import imgui.extension.imguizmo.ImGuizmo;

/**
 * Where the game's picture is in the window, and whether the mouse and keys are meant for it (F3-102). This one is the
 * whole window with the panels over it, as in a game's dev build; the editor program has its own for its Game panel.
 */
public class ViewArea {

    public float x() {
        return 0f;
    }

    public float y() {
        return 0f;
    }

    public float width() {
        return ImGui.getIO().getDisplaySizeX();
    }

    public float height() {
        return ImGui.getIO().getDisplaySizeY();
    }

    /** From the top of the picture to the editor's toolbar. */
    public float toolbarOffset() {
        return 30f;   // below the menu bar
    }

    /** Whether the mouse is on a panel and not on the picture. */
    public boolean pointerTaken() {
        return ImGui.getIO().getWantCaptureMouse();
    }

    /** Before the handles are drawn: says into what. */
    public void beginHandles() {
        ImGuizmo.setDrawList(ImGui.getBackgroundDrawList());
    }

    /** What {@link #beginHandles} draws into. */
    public ImDrawList drawList() {
        return ImGui.getBackgroundDrawList();
    }

    public void endHandles() {
    }
}
