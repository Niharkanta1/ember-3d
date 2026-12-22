package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import imgui.ImFontAtlas;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiStyle;
import imgui.flag.ImGuiCol;
import imgui.gl3.ImGuiImplGl3;
import org.lwjgl.glfw.GLFW;

/** The editor's colours and sizes (F3-118). */
final class Look {

    /** The height of the letters at 100%, in pixels. */
    private static final float LETTERS = 13f;

    private final ImGuiImplGl3 gl3;
    private float applied;
    private int firstPixels;   // ImGui counts sizes from the first font

    Look(ImGuiImplGl3 gl3) {
        this.gl3 = gl3;
    }

    /** Sizes everything for the display and the user's setting; to be called between ImGui's frames. */
    void follow(int percent) {
        float[] x = new float[1];
        float[] y = new float[1];
        GLFW.glfwGetWindowContentScale(((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle(), x, y);
        // Where a window is measured in points and not in pixels (macOS), the system makes them larger already.
        float points = Gdx.graphics.getWidth() / (float) Math.max(1, Gdx.graphics.getBackBufferWidth());
        float scale = Math.max(0.5f, x[0] * points) * percent / 100f;
        if (Gdx.graphics.getWidth() > 0 && scale != applied) {
            applied = scale;
            apply(scale);
            letters(Math.round(LETTERS * scale));
        }
    }

    /**
     * Draws the letters anew at exactly this height. The renderer does not do so itself: it would stretch those of the
     * first size, which blurs them.
     */
    private void letters(int pixels) {
        boolean first = firstPixels == 0;
        if (first) {
            firstPixels = pixels;
        }
        ImFontAtlas atlas = ImGui.getIO().getFonts();
        atlas.clear();
        ImFontConfig config = new ImFontConfig();
        config.setSizePixels(pixels);
        atlas.addFontDefaultVector(config);
        config.destroy();
        ImGui.getStyle().setFontScaleMain(pixels / (float) firstPixels);
        if (!first) {   // the first is made with the renderer's other things
            gl3.destroyFontsTexture();
            gl3.createFontsTexture();
        }
    }

    private static void apply(float s) {
        ImGui.styleColorsDark();
        ImGuiStyle style = ImGui.getStyle();
        style.setWindowPadding(8f * s, 8f * s);
        style.setFramePadding(6f * s, 3f * s);
        style.setCellPadding(4f * s, 2f * s);
        style.setItemSpacing(8f * s, 4f * s);
        style.setItemInnerSpacing(4f * s, 4f * s);
        style.setIndentSpacing(18f * s);
        style.setScrollbarSize(13f * s);
        style.setGrabMinSize(12f * s);
        style.setWindowRounding(3f * s);
        style.setFrameRounding(3f * s);
        style.setPopupRounding(3f * s);
        style.setTabRounding(3f * s);
        style.setDockingSeparatorSize(2f * s);
        style.setSeparatorTextPadding(16f * s, 3f * s);
        style.setWindowMinSize(32f * s, 32f * s);
        style.setColor(ImGuiCol.WindowBg, 0.13f, 0.135f, 0.145f, 1f);
        style.setColor(ImGuiCol.PopupBg, 0.11f, 0.115f, 0.125f, 0.98f);
        style.setColor(ImGuiCol.MenuBarBg, 0.10f, 0.105f, 0.115f, 1f);
        style.setColor(ImGuiCol.TitleBg, 0.09f, 0.095f, 0.10f, 1f);
        style.setColor(ImGuiCol.TitleBgActive, 0.12f, 0.125f, 0.135f, 1f);
        style.setColor(ImGuiCol.FrameBg, 0.20f, 0.21f, 0.225f, 1f);
        style.setColor(ImGuiCol.FrameBgHovered, 0.26f, 0.275f, 0.30f, 1f);
        style.setColor(ImGuiCol.Button, 0.23f, 0.245f, 0.265f, 1f);
        style.setColor(ImGuiCol.TextDisabled, 0.62f, 0.64f, 0.67f, 1f);
    }
}
