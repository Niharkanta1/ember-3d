package dev.ember3d.devtools.internal;

import dev.ember3d.app.EmberGame;
import dev.ember3d.app.GameProject;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.editor.KeptFile;
import dev.ember3d.devtools.internal.editor.ViewArea;
import dev.ember3d.input.InputCapture;
import imgui.ImGui;
import imgui.extension.imguizmo.ImGuizmo;

/**
 * The dev tools and the map and prefab editor inside another program's ImGui frame (F3-102): the editor program shows
 * the game in a panel and these panels around it. Every call is made with the game's own {@code Gdx.graphics} and
 * {@code Gdx.input}.
 */
public final class EmbeddedTools {

    private static final Log LOG = Log.get("devtools");

    /** The panel with the game's picture; the program sets the fields each frame, in ImGui's coordinates. */
    public static final class PanelView extends ViewArea {
        private final String window;
        public float x;
        public float y;
        public float width = 1f;
        public float height = 1f;
        /** The mouse is on the picture, with nothing over it. */
        public boolean hovered;
        /** The panel was clicked last: keys go to the game. */
        public boolean focused;

        /** @param window the ImGui name of the panel */
        public PanelView(String window) {
            this.window = window;
        }

        @Override
        public float x() {
            return x;
        }

        @Override
        public float y() {
            return y;
        }

        @Override
        public float width() {
            return width;
        }

        @Override
        public float height() {
            return height;
        }

        @Override
        public float toolbarOffset() {
            return 6f;
        }

        @Override
        public boolean pointerTaken() {
            return !hovered;
        }

        @Override
        public boolean keyboardTaken() {
            return ImGui.getIO().getWantTextInput();
        }

        @Override
        public void beginHandles() {
            ImGui.begin(window);   // again in this frame: draws into the panel, so that others cover the handles
            ImGuizmo.setDrawList(ImGui.getWindowDrawList());
        }

        @Override
        public void endHandles() {
            ImGui.end();
        }
    }

    private final DevState state;
    private final Panels panels;
    private int reopenFrames;

    /** @param game a game that has been created */
    public EmbeddedTools(EmberGame game, GameProject project, PanelView view) {
        state = new DevState(game.context(), project, view);
        panels = new Panels(state);
        game.context().input().setCapture(new InputCapture() {
            @Override
            public boolean capturesKeyboard() {
                return !view.focused || ImGui.getIO().getWantTextInput();
            }

            @Override
            public boolean capturesPointer() {
                return !view.hovered;
            }
        });
        state.listen();
    }

    /** After each frame of the game, for the Frame panel: milliseconds. */
    public void frame(float whole, float engine) {
        state.frames.add(whole, engine);
        if (reopenFrames > 0 && state.editor.canOpen()) {
            reopenFrames = 0;
            state.editor.tryOpen();
        } else if (reopenFrames > 0 && --reopenFrames == 0) {
            LOG.warn("The game shows no scene the editor could open over; press F2 to try again");
        }
    }

    /** Draws every open panel, between {@code ImGui.newFrame} and {@code ImGui.render}. */
    public void draw() {
        panels.draw();
    }

    /** Opens the map and prefab editor over the game, or returns to the game. */
    public void toggleEditor() {
        if (state.editor.isOpen()) {
            state.editor.requestClose();
        } else {
            state.editor.tryOpen();
        }
    }

    /** Whether the map and prefab editor is open. */
    public boolean editing() {
        return state.editor.isOpen();
    }

    /** For the scripted checks: opens a map in the open editor and changes one thing in it. */
    public void openForCheck(String map) {
        state.editor.openForCheck(map);
    }

    /** For the scripted checks: takes the last change back and plays the map. */
    public void playForCheck() {
        state.editor.playForCheck();
    }

    /** The open map or prefab, for {@link #restore} after a reload or to save it. */
    public KeptFile keep() {
        return state.editor.keep();
    }

    /** Goes on with what was open before the game was loaded again. */
    public void restore(KeptFile kept) {
        state.editor.restore(kept);
        reopenFrames = kept.editing() ? 600 : 0;
    }

    /** Before the game is disposed. */
    public void dispose() {
        state.stopListening();
    }
}
