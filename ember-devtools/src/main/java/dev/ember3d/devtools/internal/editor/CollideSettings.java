package dev.ember3d.devtools.internal.editor;

/** How things are placed by what they touch (F3-169), as the user left it; the editor program keeps it. */
public final class CollideSettings {

    public static final float LEAST = 0f;
    public static final float MOST = 2f;

    /** Things stop at others in place of going into them. */
    public boolean on;
    /** Things turn their back to the wall they are put against. */
    public boolean turnToWall;
    /** Shows what stands in something else. */
    public boolean overlaps;
    /** So near to another thing, in metres, they snap to it. */
    public final float[] distance = {0.25f};

    public void distance(float metres) {
        distance[0] = Math.max(LEAST, Math.min(MOST, metres));
    }
}
