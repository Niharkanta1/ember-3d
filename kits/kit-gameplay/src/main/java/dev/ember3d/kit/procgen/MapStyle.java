package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ui.Ui;

/**
 * How {@link MinimapWidget} looks (F3-042): sizes in UI units (use {@link Ui#dp}) and colours, which tint the skin's
 * {@code white} drawable.
 */
@PublicApi
public record MapStyle(float cornerSize, int cornerCells, float fullCellSize, float minCellSize, float maxCellSize,
        float line, Color background, Color room, Color cleared, Color outline, Color door, Color locked, Color exit,
        Color player, Color safe, Color boss, Color treasure, Color special, Color key) {

    public MapStyle {
        if (!(cornerSize > 0f) || cornerCells < 1) {
            throw new IllegalArgumentException("the corner map needs a size and at least one cell");
        }
        if (!(minCellSize > 0f && minCellSize <= fullCellSize && fullCellSize <= maxCellSize)) {
            throw new IllegalArgumentException("cell sizes must be 0 < min <= full <= max (were " + minCellSize
                    + ", " + fullCellSize + ", " + maxCellSize + ")");
        }
    }

    /** A 120 dp corner map, 9 cells across; the full map at 16 dp a cell, zoom 6 to 48 dp. */
    public static MapStyle defaults(Ui ui) {
        return defaults(ui.dp(1f));
    }

    /** The defaults for a given size of one dp in UI units (tests, tools). */
    public static MapStyle defaults(float dp) {
        return new MapStyle(120f * dp, 9, 16f * dp, 6f * dp, 48f * dp, 1.5f * dp,
                new Color(0.05f, 0.06f, 0.08f, 0.75f),
                new Color(0.42f, 0.36f, 0.30f, 1f),
                new Color(0.62f, 0.58f, 0.50f, 1f),
                new Color(0.55f, 0.55f, 0.60f, 0.8f),
                new Color(0.85f, 0.80f, 0.65f, 1f),
                new Color(0.90f, 0.20f, 0.15f, 1f),
                new Color(0.35f, 0.75f, 0.95f, 1f),
                new Color(1f, 1f, 1f, 1f),
                new Color(0.30f, 0.85f, 0.45f, 1f),
                new Color(0.90f, 0.20f, 0.15f, 1f),
                new Color(0.95f, 0.78f, 0.20f, 1f),
                new Color(0.70f, 0.45f, 0.95f, 1f),
                new Color(1f, 0.90f, 0.30f, 1f));
    }
}
