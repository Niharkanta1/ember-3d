package dev.ember3d.devtools.internal.editor;

import java.util.List;

/** What the Greybox panel is set to (F3-170); the editor keeps it from one start to the next. */
public final class GreyboxSettings {

    /** Metres between the places that drawing snaps to; Ctrl goes free. */
    public final float[] grid = {0.25f};
    /** Of rooms and walls, in metres. */
    public final float[] height = {3f};
    public final float[] thickness = {0.2f};
    /** How high one of the stairs' steps is, at most. */
    public final float[] stepRise = {0.2f};
    public final int[] sides = {16};
    public boolean ceiling;
    /** Of what is drawn; empty takes the one that fits, such as {@code climb} for stairs. */
    public String material = "";
    /** Width and height of doors and windows, and how high a window begins. */
    public final float[] door = {1f, 2.1f};
    public final float[] window = {1.2f, 1.2f};
    public final float[] sill = {0.9f};
    /** What stands in new openings, or empty. */
    public String prefab = "";
    /** Walls that meet stay together when one of them is moved. */
    public boolean corners = true;
    /** The player's measures, for the lines round a shape that is pulled up; 0 draws none. */
    public final float[] stepsUp = {0.35f};
    public final float[] jumpsUp = {1f};

    /** Every number, for keeping them; the order is the file's. */
    public List<float[]> numbers() {
        return List.of(grid, height, thickness, stepRise, door, window, sill, stepsUp, jumpsUp);
    }
}
