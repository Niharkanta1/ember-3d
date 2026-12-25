package dev.ember3d.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import dev.ember3d.devtools.internal.Icons;
import imgui.ImFont;
import imgui.ImFontAtlas;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiStyle;
import imgui.gl3.ImGuiImplGl3;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.lwjgl.glfw.GLFW;

/** The editor's colours, letters and sizes (F3-118, F3-171). */
final class Look {

    /** The height of the letters at 100%, in pixels: those of the system, and those of ImGui. */
    private static final float SYSTEM = 16f;
    private static final float BUILT_IN = 13f;
    private static final float TITLE = 1.7f;

    /** Letters that the system has; they are read from there and never copied into the editor. */
    private static final List<String> LETTERS = List.of("Windows/Fonts/segoeui.ttf",
            "/System/Library/Fonts/SFNS.ttf", "/System/Library/Fonts/Helvetica.ttc",
            "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf", "/usr/share/fonts/noto/NotoSans-Regular.ttf",
            "/usr/share/fonts/truetype/ubuntu/Ubuntu-R.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/TTF/DejaVuSans.ttf");
    /** Of Windows 11, and of Windows 10. */
    private static final List<String> ICONS = List.of("Windows/Fonts/SegoeIcons.ttf", "Windows/Fonts/segmdl2.ttf");

    private final ImGuiImplGl3 gl3;
    private String applied = "";
    private int firstPixels;   // ImGui counts sizes from the first font
    private ImFont title;
    private Theme theme = Theme.ALL.get(0);

    Look(ImGuiImplGl3 gl3) {
        this.gl3 = gl3;
    }

    Theme theme() {
        return theme;
    }

    /** Sizes and colours everything for the display and the user's settings; to be called between ImGui's frames. */
    void follow(int percent, String themeId, boolean systemLetters) {
        if (Gdx.graphics.getWidth() <= 0) {
            return;
        }
        float[] x = new float[1];
        float[] y = new float[1];
        GLFW.glfwGetWindowContentScale(((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle(), x, y);
        // Where a window is measured in points and not in pixels (macOS), the system makes them larger already.
        float points = Gdx.graphics.getWidth() / (float) Math.max(1, Gdx.graphics.getBackBufferWidth());
        float scale = Math.max(0.5f, x[0] * points) * percent / 100f;
        String wanted = scale + " " + systemLetters;
        if (!wanted.equals(applied)) {
            applied = wanted;
            sizes(scale);
            letters(scale, systemLetters);
            theme = null;
        }
        if (theme == null || !theme.id().equals(themeId)) {
            theme = Theme.of(themeId);
            theme.apply();
            ImGui.getStyle().setFrameBorderSize(theme.light() || theme.id().equals("contrast") ? 1f : 0f);
        }
    }

    /** Larger letters until {@link #endTitle}. */
    void beginTitle() {
        if (title != null) {
            ImGui.pushFont(title, firstPixels * TITLE);
        }
    }

    void endTitle() {
        if (title != null) {
            ImGui.popFont();
        }
    }

    /** The first of these files that this computer has, or null. */
    static Path found(List<String> files, String systemDrive) {
        for (String file : files) {
            Path path = file.startsWith("/") ? Path.of(file) : Path.of(systemDrive + "/").resolve(file);
            if (Files.isReadable(path)) {
                return path;
            }
        }
        return null;
    }

    /**
     * Draws the letters anew at exactly this height. The renderer does not do so itself: it would stretch those of the
     * first size, which blurs them.
     */
    private void letters(float scale, boolean system) {
        String drive = System.getenv().getOrDefault("SystemDrive", "C:");
        Path file = system ? found(LETTERS, drive) : null;
        Path icons = file == null ? null : found(ICONS, drive);
        int pixels = Math.round((file == null ? BUILT_IN : SYSTEM) * scale);
        boolean first = firstPixels == 0;
        if (first) {
            firstPixels = pixels;
        }
        ImFontAtlas atlas = ImGui.getIO().getFonts();
        atlas.clear();
        if (file == null) {
            ImFontConfig config = new ImFontConfig();
            config.setSizePixels(pixels);
            atlas.addFontDefaultVector(config);
            config.destroy();
            title = null;
        } else {
            atlas.addFontFromFileTTF(file.toString(), pixels);
            if (icons != null) {
                ImFontConfig config = new ImFontConfig();
                config.setMergeMode(true);
                config.setGlyphOffset(0f, pixels * 0.19f);   // they stand on the line, not in its middle
                atlas.addFontFromFileTTF(icons.toString(), pixels * 0.94f, config, Icons.ranges());
                config.destroy();
            }
            title = atlas.addFontFromFileTTF(file.toString(), pixels * TITLE);
        }
        Icons.show(icons != null);
        ImGui.getStyle().setFontScaleMain(pixels / (float) firstPixels);
        if (!first) {   // the first is made with the renderer's other things
            gl3.destroyFontsTexture();
            gl3.createFontsTexture();
        }
    }

    private static void sizes(float s) {
        ImGuiStyle style = ImGui.getStyle();
        style.setWindowPadding(10f * s, 8f * s);
        style.setFramePadding(8f * s, 3f * s);
        style.setCellPadding(6f * s, 3f * s);
        style.setItemSpacing(8f * s, 5f * s);
        style.setItemInnerSpacing(6f * s, 4f * s);
        style.setIndentSpacing(18f * s);
        style.setScrollbarSize(12f * s);
        style.setGrabMinSize(12f * s);
        style.setWindowRounding(6f * s);
        style.setChildRounding(4f * s);
        style.setFrameRounding(4f * s);
        style.setPopupRounding(6f * s);
        style.setGrabRounding(4f * s);
        style.setScrollbarRounding(6f * s);
        style.setTabRounding(4f * s);
        style.setWindowBorderSize(1f);
        style.setPopupBorderSize(1f);
        style.setDockingSeparatorSize(3f * s);
        style.setSeparatorTextPadding(12f * s, 4f * s);
        style.setSeparatorTextBorderSize(1f * s);
        style.setWindowMinSize(32f * s, 32f * s);
    }
}
