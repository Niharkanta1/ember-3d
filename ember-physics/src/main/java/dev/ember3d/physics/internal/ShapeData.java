package dev.ember3d.physics.internal;

/** The numbers of a shape, checked and with the entity's scale applied (F3-060). */
public final class ShapeData {

    /** The kinds of shapes, as the public component names them. */
    public enum Kind { BOX, SPHERE, CAPSULE, HULL, HULLS, MESH, HEIGHT_FIELD, CYLINDER, BOXES }

    public final Kind kind;
    /**
     * Box: half sizes. Sphere: the radius in {@code a}. Capsule and cylinder: radius {@code a}, whole height {@code b}.
     * Height field: metres between samples along X in {@code a} and Z in {@code c}, the scale of heights in {@code b}.
     */
    public float a;
    public float b;
    public float c;
    /** The centre of the shape in the body's space. */
    public float offsetX;
    public float offsetY;
    public float offsetZ;
    /** Boxes: centre x, y, z and half sizes x, y, z each. */
    public float[] boxes;
    /** Hull: points. Mesh, and boxes with triangles: the triangles' corners. x, y, z each. */
    public float[] points;
    /** Hulls: the points of each, and the node it is from. */
    public float[][] parts;
    public String[] partNames;
    /** Height field: the heights, {@link #samples} squared, row by row, x fastest. */
    public float[] heights;
    /** Height field: samples per side. */
    public int samples;
    /** Mesh, and boxes with triangles: three point numbers per triangle. */
    public int[] indices;
    /** Equal keys give equal shapes, which are shared; null for a shape of one body. */
    public Object key;

    public ShapeData(Kind kind) {
        this.kind = kind;
    }
}
