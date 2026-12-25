package dev.ember3d.editor;

import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.editor.Command;
import dev.ember3d.devtools.internal.editor.Commands;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiSliderFlags;
import imgui.flag.ImGuiWindowFlags;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** The panel with the played game (F3-108): its buttons, the line that says which scene runs, and the picture. */
final class GamePanel {

    private static final List<String> BUTTONS = List.of("game.play", "game.restart", "game.pause", "game.step");
    private static final String MAPS = "maps of the game";

    private final PlaySession play;
    private final Commands commands;
    private final Consumer<Runnable> run;
    private final Consumer<String> edit;
    private final Consumer<Command> tooltip;
    private final Consumer<String> problem;
    private final float[] speed = new float[1];

    /**
     * @param run runs what a button stands for
     * @param edit opens a map in a tab
     * @param problem draws why no game runs, with links to the code
     */
    GamePanel(PlaySession play, Commands commands, Consumer<Runnable> run, Consumer<String> edit,
            Consumer<Command> tooltip, Consumer<String> problem) {
        this.play = play;
        this.commands = commands;
        this.run = run;
        this.edit = edit;
        this.tooltip = tooltip;
        this.problem = problem;
    }

    /** @param frame the colour of the frame round the picture, or 0 for none */
    void draw(int frame) {
        EmbeddedTools.PanelView view = play.view;
        ImGui.begin(view.window, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
        buttons();
        if (play.isRunning()) {
            sceneLine();
        }
        ImVec2 at = ImGui.getCursorScreenPos();
        ImVec2 room = ImGui.getContentRegionAvail();
        view.x = at.x;
        view.y = at.y;
        view.width = Math.max(1f, room.x);
        view.height = Math.max(1f, room.y);
        view.focused = ImGui.isWindowFocused();
        view.hovered = false;
        GameHost game = play.game();
        if (game == null) {
            problem.accept(play.error() == null ? "" : play.error());
        } else {
            if (play.picture() != null) {
                ImGui.image(play.picture().getTextureObjectHandle(), play.picture().getWidth(),
                        play.picture().getHeight(), 0, 1, 1, 0);
                view.hovered = ImGui.isItemHovered() || game.holdsCursor();
                if (ImGui.isItemHovered() && (ImGui.isMouseClicked(1) || ImGui.isMouseClicked(2))) {
                    ImGui.setWindowFocus();   // ImGui itself does so for the left button only
                }
                frame(view, frame);
            }
            game.left = (int) at.x;
            game.top = (int) at.y;
            if (room.x >= 16f && room.y >= 16f) {
                play.size((int) room.x, (int) room.y);
            }
        }
        ImGui.end();
    }

    static void frame(EmbeddedTools.PanelView view, int colour) {
        if (colour != 0) {
            ImGui.getWindowDrawList().addRect(view.x, view.y, view.x + view.width, view.y + view.height, colour, 0f, 0,
                    2f);
        }
    }

    private void buttons() {
        for (String id : BUTTONS) {
            if (id.equals("game.restart") && !play.isRunning()) {
                continue;   // "Play again" is the same
            }
            Command c = commands.find(id);
            boolean on = c.checked() != null && c.checked().getAsBoolean();
            if (on) {
                ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.HeaderActive));
            }
            ImGui.beginDisabled(!c.allowed().getAsBoolean());
            if (ImGui.button((id.equals("game.play") ? play.isRunning() ? "Stop" : "Play again" : c.name()) + "##"
                    + id)) {
                run.accept(id.equals("game.play") && !play.isRunning() ? commands.find("game.restart").run() : c.run());
            }
            ImGui.endDisabled();
            if (on) {
                ImGui.popStyleColor();
            }
            tooltip.accept(c);
            ImGui.sameLine();
        }
        if (!play.isRunning()) {
            if (ImGui.button("Close")) {
                run.accept(play::stop);
            }
            return;
        }
        speed[0] = play.speed();
        ImGui.setNextItemWidth(Math.max(60f, Math.min(9f * ImGui.getFontSize(), ImGui.getContentRegionAvailX())));
        if (ImGui.sliderFloat("##speed", speed, PlaySession.LEAST_SPEED, PlaySession.MOST_SPEED, "%.2f x",
                ImGuiSliderFlags.Logarithmic)) {
            play.speed(speed[0]);
        }
        if (ImGui.isItemClicked(1)) {
            play.speed(1f);
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("How fast the game's time runs. Right click: as normal");
        }
    }

    /** Which scene runs, over which others, and the maps they were made from. */
    private void sceneLine() {
        Set<String> maps = new LinkedHashSet<>();
        play.scenes().forEach(s -> maps.addAll(s.maps()));
        ImGui.beginDisabled(maps.isEmpty());
        if (ImGui.smallButton("Edit this map")) {
            if (maps.size() == 1) {
                edit.accept(maps.iterator().next());
            } else {
                ImGui.openPopup(MAPS);
            }
        }
        ImGui.endDisabled();
        if (ImGui.beginPopup(MAPS)) {
            for (String map : maps) {
                if (ImGui.menuItem(map)) {
                    edit.accept(map);
                }
            }
            ImGui.endPopup();
        }
        ImGui.sameLine();
        ImGui.text(line(play.scenes()));
    }

    static String line(List<EmbeddedTools.PlayedScene> scenes) {
        return scenes.stream().map(EmbeddedTools.PlayedScene::toString).collect(Collectors.joining(" < "));
    }
}
