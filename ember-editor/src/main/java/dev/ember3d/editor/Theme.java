package dev.ember3d.editor;

import dev.ember3d.devtools.internal.Tones;
import imgui.ImGui;
import imgui.ImGuiStyle;
import imgui.flag.ImGuiCol;
import java.util.List;

/**
 * A set of colours for the whole editor (F3-171). Few are said; the many that ImGui has are made from them.
 *
 * @param back behind and between the panels
 * @param panel the ground of a panel
 * @param raised menus and what opens over the panels
 * @param field what is typed into
 * @param button what is clicked
 * @param line borders and separators
 * @param accent what is chosen or switched on
 * @param onAccent words on it
 */
record Theme(String id, String name, boolean light, int back, int panel, int raised, int field, int button, int line,
        int text, int muted, int accent, int onAccent) {

    static final List<Theme> ALL = List.of(
            new Theme("ember", "Ember", false, 0x141416, 0x1F2023, 0x27282C, 0x141518, 0x303238, 0x34363C, 0xE4E5E8,
                    0x9A9DA5, 0xE8713A, 0xFFFFFF),
            new Theme("graphite", "Graphite", false, 0x181818, 0x252526, 0x2D2D30, 0x1A1A1B, 0x37373B, 0x3C3C40, 0xDCDCDC,
                    0x9B9B9B, 0x2F7FD6, 0xFFFFFF),
            new Theme("midnight", "Midnight", false, 0x0D1020, 0x161A2E, 0x1F2440, 0x0E1122, 0x2A3052, 0x2C3355, 0xDDE2F5,
                    0x8F97BA, 0x7C6CF0, 0xFFFFFF),
            new Theme("forest", "Forest", false, 0x101614, 0x1A2320, 0x222E2A, 0x101715, 0x2C3B36, 0x30403A, 0xDDE8E3,
                    0x90A39B, 0x2F9E6E, 0xFFFFFF),
            new Theme("daylight", "Daylight", true, 0xCDD1D8, 0xF4F5F7, 0xFFFFFF, 0xFFFFFF, 0xDDE1E8, 0xBFC5CF, 0x1D2129,
                    0x626B78, 0x2F6FDB, 0xFFFFFF),
            new Theme("contrast", "High contrast", false, 0x000000, 0x000000, 0x0C0C0C, 0x141414, 0x262626, 0x8A8A8A,
                    0xFFFFFF, 0xD0D0D0, 0xFFD400, 0x000000));

    /** The theme of an ID; the first one for one that is not known. */
    static Theme of(String id) {
        return ALL.stream().filter(t -> t.id.equals(id)).findFirst().orElse(ALL.get(0));
    }

    /** Two colours together. @param part 0 for the first, 1 for the second */
    static int mix(int a, int b, float part) {
        int out = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = a >> shift & 255;
            int to = b >> shift & 255;
            out |= Math.round(from + (to - from) * part) << shift;
        }
        return out;
    }

    /** How well words of one colour are read on another, as WCAG has it: 1 to 21. */
    static double contrast(int a, int b) {
        double x = brightness(a);
        double y = brightness(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double brightness(int rgb) {
        double[] part = new double[3];
        for (int i = 0; i < 3; i++) {
            double c = (rgb >> 16 - 8 * i & 255) / 255.0;
            part[i] = c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * part[0] + 0.7152 * part[1] + 0.0722 * part[2];
    }

    /** What is chosen in a list: the accent, quiet enough that the words on it keep their colour. */
    int chosen() {
        return mix(panel, accent, light ? 0.24f : 0.38f);
    }

    int hovered() {
        return mix(button, text, 0.12f);
    }

    void apply() {
        if (light) {
            ImGui.styleColorsLight();
        } else {
            ImGui.styleColorsDark();
        }
        set(ImGuiCol.Text, text);
        set(ImGuiCol.TextDisabled, muted);
        set(ImGuiCol.TextLink, light ? accent : mix(accent, text, 0.35f));
        set(ImGuiCol.TextSelectedBg, accent, 0.40f);
        set(ImGuiCol.InputTextCursor, text);
        set(ImGuiCol.WindowBg, panel);
        set(ImGuiCol.ChildBg, panel, 0f);
        set(ImGuiCol.PopupBg, raised, 0.99f);
        set(ImGuiCol.Border, line);
        set(ImGuiCol.BorderShadow, 0, 0f);
        set(ImGuiCol.FrameBg, field);
        set(ImGuiCol.FrameBgHovered, mix(field, text, 0.08f));
        set(ImGuiCol.FrameBgActive, mix(field, accent, 0.25f));
        set(ImGuiCol.TitleBg, back);
        set(ImGuiCol.TitleBgActive, back);
        set(ImGuiCol.TitleBgCollapsed, back);
        set(ImGuiCol.MenuBarBg, back);
        set(ImGuiCol.DockingEmptyBg, back);
        set(ImGuiCol.DockingPreview, accent, 0.45f);
        set(ImGuiCol.ScrollbarBg, panel, 0f);
        set(ImGuiCol.ScrollbarGrab, mix(panel, text, 0.22f));
        set(ImGuiCol.ScrollbarGrabHovered, mix(panel, text, 0.36f));
        set(ImGuiCol.ScrollbarGrabActive, accent);
        set(ImGuiCol.CheckMark, accent);
        set(ImGuiCol.SliderGrab, accent);
        set(ImGuiCol.SliderGrabActive, mix(accent, text, 0.25f));
        set(ImGuiCol.Button, button);
        set(ImGuiCol.ButtonHovered, hovered());
        set(ImGuiCol.ButtonActive, chosen());
        set(ImGuiCol.Header, chosen());
        set(ImGuiCol.HeaderHovered, mix(panel, text, 0.10f));
        set(ImGuiCol.HeaderActive, mix(panel, accent, light ? 0.34f : 0.55f));
        set(ImGuiCol.Separator, line);
        set(ImGuiCol.SeparatorHovered, accent, 0.7f);
        set(ImGuiCol.SeparatorActive, accent);
        set(ImGuiCol.ResizeGrip, line, 0.6f);
        set(ImGuiCol.ResizeGripHovered, accent, 0.7f);
        set(ImGuiCol.ResizeGripActive, accent);
        set(ImGuiCol.Tab, back);
        set(ImGuiCol.TabHovered, mix(panel, text, 0.12f));
        set(ImGuiCol.TabSelected, panel);
        set(ImGuiCol.TabSelectedOverline, accent);
        set(ImGuiCol.TabDimmed, back);
        set(ImGuiCol.TabDimmedSelected, panel);
        set(ImGuiCol.TabDimmedSelectedOverline, line);
        set(ImGuiCol.PlotLines, mix(accent, text, 0.2f));
        set(ImGuiCol.PlotLinesHovered, text);
        set(ImGuiCol.PlotHistogram, accent);
        set(ImGuiCol.PlotHistogramHovered, mix(accent, text, 0.3f));
        set(ImGuiCol.TableHeaderBg, raised);
        set(ImGuiCol.TableBorderStrong, line);
        set(ImGuiCol.TableBorderLight, line, 0.6f);
        set(ImGuiCol.TableRowBgAlt, text, 0.03f);
        set(ImGuiCol.TreeLines, line);
        set(ImGuiCol.DragDropTarget, accent);
        set(ImGuiCol.UnsavedMarker, accent);
        set(ImGuiCol.NavCursor, accent);
        set(ImGuiCol.ModalWindowDimBg, 0, 0.45f);
        Tones.ground(light);
    }

    private static void set(int what, int rgb) {
        set(what, rgb, 1f);
    }

    private static void set(int what, int rgb, float alpha) {
        ImGuiStyle style = ImGui.getStyle();
        style.setColor(what, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    /** As ImGui's drawing wants it. */
    static int packed(int rgb) {
        return ImGui.getColorU32((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1f);
    }
}
