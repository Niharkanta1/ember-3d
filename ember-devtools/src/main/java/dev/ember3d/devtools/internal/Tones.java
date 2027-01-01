package dev.ember3d.devtools.internal;

import imgui.ImGui;
import imgui.flag.ImGuiCol;

/** The colours of words that mean something, readable on the dark or light ground there is (F3-171). */
public enum Tones {

    PROBLEM(1f, 0.45f, 0.42f, 0.76f, 0.12f, 0.10f),
    WARNING(1f, 0.78f, 0.32f, 0.60f, 0.38f, 0f),
    GOOD(0.45f, 0.88f, 0.55f, 0.08f, 0.47f, 0.18f),
    NOTE(0.45f, 0.75f, 1f, 0.05f, 0.38f, 0.72f);

    private static boolean light;

    private final float[] onDark;
    private final float[] onLight;

    Tones(float r, float g, float b, float r2, float g2, float b2) {
        onDark = new float[] {r, g, b};
        onLight = new float[] {r2, g2, b2};
    }

    /** Whether the panels are light. */
    public static void ground(boolean isLight) {
        light = isLight;
    }

    private float[] now() {
        return light ? onLight : onDark;
    }

    public void text(String text) {
        float[] c = now();
        ImGui.textColored(c[0], c[1], c[2], 1f, text);
    }

    /** For the texts that follow, until {@link ImGui#popStyleColor()}. */
    public void push() {
        float[] c = now();
        ImGui.pushStyleColor(ImGuiCol.Text, c[0], c[1], c[2], 1f);
    }

    public int color() {
        float[] c = now();
        return ImGui.getColorU32(c[0], c[1], c[2], 1f);
    }
}
