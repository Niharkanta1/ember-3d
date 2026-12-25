package dev.ember3d.editor;

import dev.ember3d.core.LogLevel;
import imgui.ImGui;
import imgui.ImGuiListClipper;
import imgui.callback.ImListClipperCallback;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** The engine's log, with what its lines name to be clicked (F3-118, ED-006). */
final class LogPanel {

    private static final LogLevel[] LEVELS = {LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO, LogLevel.DEBUG};
    private static final String[] NAMES = {"Errors", "Warnings", "Info", "All"};

    private final LogLines lines;
    private final ImString filter = new ImString(80);
    private LogLevel least = LogLevel.INFO;
    private List<LogLines.Line> shown = List.of();
    private String shownFor;
    private boolean atEnd = true;   // stays at the last line as lines come

    LogPanel(LogLines lines) {
        this.lines = lines;
    }

    /** @param clicked gets the link that was clicked */
    void draw(LogLinks.Names names, Consumer<LogLinks.Link> clicked) {
        for (int i = 0; i < LEVELS.length; i++) {
            if (i > 0) {
                ImGui.sameLine();
            }
            if (ImGui.radioButton(NAMES[i], least == LEVELS[i])) {
                least = LEVELS[i];
            }
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(16f * ImGui.getFontSize());
        ImGui.inputTextWithHint("##logFilter", "filter", filter);
        ImGui.sameLine();
        if (ImGui.button("Copy")) {
            ImGui.setClipboardText(shown.stream().map(LogLines.Line::text).collect(Collectors.joining("\n")));
        }
        ImGui.sameLine();
        if (ImGui.button("Clear")) {
            lines.clear();
        }
        String wanted = lines.revision() + " " + least + " " + filter.get();
        if (!wanted.equals(shownFor)) {
            shownFor = wanted;
            shown = lines.filtered(least, filter.get());
        }
        if (ImGui.beginChild("lines", 0f, 0f, 0, ImGuiWindowFlags.HorizontalScrollbar)) {
            if (ImGui.isWindowHovered(ImGuiHoveredFlags.AllowWhenBlockedByActiveItem)
                    && (ImGui.getIO().getMouseWheel() != 0f || ImGui.isMouseDown(0))) {
                atEnd = ImGui.getScrollY() >= ImGui.getScrollMaxY() - 1f;   // scrolled by the user
            }
            ImGuiListClipper.forEach(shown.size(), new ImListClipperCallback() {
                @Override
                public void accept(int i) {
                    line(shown.get(i), i, names, clicked);
                }
            });
            if (atEnd) {
                ImGui.setScrollHereY(1f);
            }
        }
        ImGui.endChild();
    }

    private static void line(LogLines.Line line, int index, LogLinks.Names names, Consumer<LogLinks.Link> clicked) {
        switch (line.level()) {
            case ERROR -> ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
            case WARN -> ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.8f, 0.35f, 1f);
            case DEBUG -> ImGui.pushStyleColor(ImGuiCol.Text, 0.62f, 0.64f, 0.67f, 1f);
            default -> ImGui.pushStyleColor(ImGuiCol.Text, 0.88f, 0.89f, 0.9f, 1f);
        }
        linked(line.text(), index, names, clicked);
        ImGui.popStyleColor();
    }

    /** One line of text, with what it names to be clicked. {@code index} tells it from the other lines. */
    static void linked(String line, int index, LogLinks.Names names, Consumer<LogLinks.Link> clicked) {
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0f, ImGui.getStyle().getItemSpacingY());
        ImGui.pushID(index);
        int from = 0;
        boolean first = true;
        for (LogLinks.Link link : LogLinks.find(line, names)) {
            if (link.from() > from) {
                if (!first) {
                    ImGui.sameLine();
                }
                ImGui.textUnformatted(line.substring(from, link.from()));
                first = false;
            }
            if (!first) {
                ImGui.sameLine();
            }
            if (ImGui.textLink(line.substring(link.from(), link.to()) + "##" + link.from())) {
                clicked.accept(link);
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(link.file() != null ? "Opens " + link.file() + (link.line() > 0 ? ":" + link.line() : "")
                        : link.object() != null ? "Opens " + link.asset() + " and selects " + link.object()
                        : "Opens " + link.asset());
            }
            first = false;
            from = link.to();
        }
        if (from < line.length() || first) {
            if (!first) {
                ImGui.sameLine();
            }
            ImGui.textUnformatted(line.substring(from));
        }
        ImGui.popID();
        ImGui.popStyleVar();
    }
}
