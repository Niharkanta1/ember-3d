package dev.ember3d.shapes;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.collision.Collider;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.SolidParts;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A simple solid for levels, given by its measures or its faces (F3-170), to try a level's sizes before anything is
 * modelled. A map's objects have them under the key {@code "shape"}, and loading the map draws them and makes them
 * solid, so most games need no call. From code:
 *
 * <pre>{@code
 * LevelShape.box(4f, 1f, 2f).withMaterial("ember.greybox.cover").createModel(assets, "model.step");
 * world.add(step, new Model("model.step"));
 * }</pre>
 *
 * <p>Width, height and depth are metres along X, Y and Z, and the origin is in the middle of the base; those of a
 * {@link #mesh} are its corners' own. Ramps and stairs rise towards -Z, as those of tiles do. Never changes: every
 * change gives a new one. Two with the same content are equal. All of it is for loading, not for a frame.
 */
@PublicApi
public final class LevelShape {

    /** What a shape is made of. */
    @PublicApi
    public enum Kind { BOX, RAMP, STAIRS, CYLINDER, ARCH, PRISM, WALL, MESH }

    /**
     * A hole in a {@link #wall}, for a door or a window.
     *
     * @param x its middle, from the middle of the wall towards +X, in metres
     * @param y its lower side, above the wall's base
     * @param prefab what stands in it, or null; loading a map places it at the middle of the lower side
     */
    @PublicApi
    public record Opening(float x, float y, float width, float height, String prefab) {
    }

    /** The materials every project has, each a colour with lines at 1 m and fine ones at 0.25 m. */
    public static final List<String> GREYBOX = List.of("ember.greybox.floor", "ember.greybox.wall",
            "ember.greybox.cover", "ember.greybox.climb", "ember.greybox.danger", "ember.greybox.goal");
    /** Their colours, in the vertices: so all of them are one material and are drawn together. */
    private static final String[] COLOURS = {"8f949a", "b9bdc2", "6f8fb3", "d9b44a", "c4574e", "5fae6a"};
    /** The one material behind {@link #GREYBOX}. */
    private static final String GREY = "ember.greybox";
    private static final String STANDARD = "ember.greybox.wall";

    /** Metres: a shape may not be larger. */
    static final float LARGEST = 2000f;
    static final int MOST_FACES = 5000;
    /** Metres: the least measure, and the least wall between two openings. */
    static final float LEAST = 0.01f;
    /** Metres that a planar collider is lower than its shape, so that who stands on it does not touch it. */
    private static final float SKIN = 1e-3f;

    private final Kind kind;
    /** Width, height and depth, where the kind has them; else 0. */
    private final float width;
    private final float height;
    private final float depth;
    /** Of a cylinder; the thickness of an arch. */
    private final float round;
    /** Steps, sides or parts. */
    private final int count;
    private final List<Opening> openings;
    /** Of a prism: x, z pairs, counter-clockwise from above. */
    private final float[] outline;
    private final String[] materials;
    /** Of a mesh: which of the materials each face has; else null. */
    private final int[] of;
    /** Of single faces: moved along u and v in metres, turned in degrees, times as large. */
    private final Map<Integer, float[]> uv;
    private final ShapeFaces shape;

    private LevelShape(Kind kind, float width, float height, float depth, float round, int count,
            List<Opening> openings, float[] outline, String[] materials, int[] of, Map<Integer, float[]> uv,
            ShapeFaces shape) {
        this.kind = kind;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.round = round;
        this.count = count;
        this.openings = openings;
        this.outline = outline;
        this.materials = materials;
        this.of = of;
        this.uv = uv;
        this.shape = shape;
    }

    // ---- Making ----

    /** @throws IllegalArgumentException for a measure below 1 cm or above 2 km, as do the others */
    public static LevelShape box(float width, float height, float depth) {
        return sized(Kind.BOX, width, height, depth, 0f, 0, List.of());
    }

    /** A wedge that rises from its side at +Z to its whole height at -Z. */
    public static LevelShape ramp(float width, float height, float depth) {
        return sized(Kind.RAMP, width, height, depth, 0f, 0, List.of());
    }

    /** Solid stairs that rise towards -Z. @param steps 1 to 200, all of one height */
    public static LevelShape stairs(float width, float height, float depth, int steps) {
        return sized(Kind.STAIRS, width, height, depth, 0f, steps, List.of());
    }

    /** An upright one. @param sides 3 to 64 */
    public static LevelShape cylinder(float radius, float height, int sides) {
        return sized(Kind.CYLINDER, 2f * radius, height, 2f * radius, radius, sides, List.of());
    }

    /**
     * An archway that leads along Z: two legs and a half circle, or half an ellipse where it is low.
     *
     * @param thickness of the legs and the top, less than half the width and than the height
     * @param parts 2 to 64 along the half circle
     */
    public static LevelShape arch(float width, float height, float depth, float thickness, int parts) {
        return sized(Kind.ARCH, width, height, depth, thickness, parts, List.of());
    }

    /**
     * An outline pulled up. @param outline x, z pairs around it, at least 3, whose sides do not cross
     */
    public static LevelShape prism(float[] outline, float height) {
        check("height", height);
        float[] own = outline.clone();
        if (own.length < 6 || own.length % 2 != 0) {
            throw new IllegalArgumentException("the outline needs at least 3 corners, x and z of each");
        }
        for (float v : own) {
            if (!(Math.abs(v) <= LARGEST)) {
                throw new IllegalArgumentException("the outline reaches farther than " + (int) LARGEST + " m");
            }
        }
        if (own.length / 2 + 2 > MOST_FACES) {
            throw new IllegalArgumentException("more than " + MOST_FACES + " faces");
        }
        if (ShapeFaces.crosses(own)) {
            throw new IllegalArgumentException("the outline crosses itself");
        }
        float turning = ShapeFaces.turning(own);
        if (Math.abs(turning) < LEAST * LEAST) {
            throw new IllegalArgumentException("the outline has no area");
        }
        if (turning < 0f) {
            for (int i = 0, j = own.length - 2; i < j; i += 2, j -= 2) {
                float x = own[i];
                float z = own[i + 1];
                own[i] = own[j];
                own[i + 1] = own[j + 1];
                own[j] = x;
                own[j + 1] = z;
            }
        }
        return new LevelShape(Kind.PRISM, 0f, height, 0f, 0f, 0, List.of(), own, new String[] {STANDARD}, null,
                Map.of(), ShapeFaces.upright(own, height));
    }

    /**
     * A box along X with holes through it. @param openings within the wall and at least 1 cm apart; not all of it
     */
    public static LevelShape wall(float width, float height, float depth, List<Opening> openings) {
        return sized(Kind.WALL, width, height, depth, 0f, 0, List.copyOf(openings));
    }

    /**
     * Any faces. It may be open, as a floor of one face is.
     *
     * @param points x, y, z of the corners
     * @param faces the corners of each face, at least 3, counter-clockwise from outside, in one plane
     * @param materials the IDs of what the faces are made of
     * @param of which of the materials each face has; null for the first
     */
    public static LevelShape mesh(float[] points, int[][] faces, String[] materials, int[] of) {
        if (points.length % 3 != 0) {
            throw new IllegalArgumentException("points holds " + points.length + " numbers, not three for each");
        }
        for (float v : points) {
            if (!(Math.abs(v) <= LARGEST)) {
                throw new IllegalArgumentException("a point is farther out than " + (int) LARGEST + " m");
            }
        }
        if (faces.length == 0 || faces.length > MOST_FACES) {
            throw new IllegalArgumentException(faces.length + " faces; 1 to " + MOST_FACES + " can be");
        }
        if (materials.length == 0) {
            throw new IllegalArgumentException("materials is empty");
        }
        for (String material : materials) {
            Objects.requireNonNull(material, "material");
        }
        if (of != null && of.length != faces.length) {
            throw new IllegalArgumentException("of has " + of.length + " numbers for " + faces.length + " faces");
        }
        ShapeFaces shape = new ShapeFaces();
        shape.points.addAll(points);   // as given, also where two are at one place
        Vector3 normal = new Vector3();
        int corners = 0;
        for (int i = 0; i < faces.length; i++) {
            int[] face = faces[i].clone();
            for (int j = 0; j < face.length; j++) {
                if (face[j] < 0 || face[j] >= points.length / 3) {
                    throw new IllegalArgumentException("face " + i + " names point " + face[j] + " of "
                            + points.length / 3);
                }
                for (int k = 0; k < j; k++) {
                    if (face[k] == face[j]) {
                        throw new IllegalArgumentException("face " + i + " names point " + face[j] + " twice");
                    }
                }
            }
            if (face.length < 3 || ShapeFaces.normal(shape.points, face, normal).len() / 2f < ShapeFaces.LEAST_AREA) {
                throw new IllegalArgumentException("face " + i + " has no area");
            }
            if (of != null && (of[i] < 0 || of[i] >= materials.length)) {
                throw new IllegalArgumentException("face " + i + " has material " + of[i] + " of " + materials.length);
            }
            corners += face.length;
            shape.face(face);
        }
        if (corners > 65_535) {
            throw new IllegalArgumentException("the faces have " + corners + " corners, more than 65,535");
        }
        return new LevelShape(Kind.MESH, 0f, 0f, 0f, 0f, 0, List.of(), null, materials.clone(),
                of == null ? new int[faces.length] : of.clone(), Map.of(), shape);
    }

    private static LevelShape sized(Kind kind, float width, float height, float depth, float round, int count,
            List<Opening> openings) {
        if (kind == Kind.CYLINDER) {
            check("radius", round);
        } else {
            check("width", width);
            check("depth", depth);
        }
        check("height", height);
        float hx = width / 2f;
        float hz = depth / 2f;
        ShapeFaces shape = switch (kind) {
            case RAMP -> ShapeFaces.along(new float[] {hz, 0f, -hz, 0f, -hz, height}, hx);
            case STAIRS -> {
                between("steps", count, 1, 200);
                yield stairFaces(hx, height, hz, count);
            }
            case CYLINDER -> {
                between("sides", count, 3, 64);
                float[] ring = new float[count * 2];
                for (int i = 0; i < count; i++) {   // a side, not a corner, looks towards -Z
                    double a = Math.PI * 2 * (i + 0.5) / count;
                    ring[i * 2] = (float) (-StrictMath.sin(a) * round);
                    ring[i * 2 + 1] = (float) (-StrictMath.cos(a) * round);
                }
                yield ShapeFaces.upright(ring, height);
            }
            case ARCH -> {
                between("parts", count, 2, 64);
                check("thickness", round);
                if (round > hx - LEAST / 2f || round > height - LEAST) {
                    throw new IllegalArgumentException("thickness " + number(round)
                            + " leaves no way through; less than half the width and than the height");
                }
                yield archFaces(hx, height, hz, round, count);
            }
            case WALL -> {
                openings(width, height, openings);
                WallCells cells = new WallCells(width, height, depth, openings);
                if (cells.isEmpty()) {
                    throw new IllegalArgumentException("the openings leave nothing of the wall");
                }
                yield cells.faces();
            }
            default -> ShapeFaces.upright(new float[] {-hx, -hz, -hx, hz, hx, hz, hx, -hz}, height);
        };
        if (shape.faces.size() > MOST_FACES) {
            throw new IllegalArgumentException(shape.faces.size() + " faces; at most " + MOST_FACES + " can be");
        }
        return new LevelShape(kind, width, height, depth, round, count, openings, null, new String[] {STANDARD},
                null, Map.of(), shape);
    }

    private static ShapeFaces stairFaces(float hx, float height, float hz, int steps) {
        float[] side = new float[(steps * 2 + 2) * 2];
        int n = 0;
        side[n++] = -hz;
        side[n++] = height;
        for (int i = steps; i > 0; i--) {   // down the steps, from the back
            float z = hz - 2f * hz * (i - 1) / steps;
            side[n++] = z;
            side[n++] = height * i / steps;
            side[n++] = z;
            side[n++] = height * (i - 1) / steps;
        }
        side[n++] = -hz;
        side[n] = 0f;
        return ShapeFaces.along(side, hx);
    }

    private static ShapeFaces archFaces(float hx, float height, float hz, float thickness, int parts) {
        float[] side = new float[archCorners(hx, height, parts) * 4];
        int n = archSide(hx, height, parts, side, 0, false);
        archSide(hx - thickness, height - thickness, parts, side, n, true);
        ShapeFaces out = ShapeFaces.along(side, hz);
        for (int i = 0; i < out.points.size; i += 3) {   // a quarter turn about Y: along Z, not X
            float x = out.points.get(i);
            out.points.set(i, out.points.get(i + 2));
            out.points.set(i + 2, -x);
        }
        return out;
    }

    /** With legs, the half circle's ends stand on them. */
    private static int archCorners(float hx, float height, int parts) {
        return parts + 1 + (height > hx + LEAST ? 2 : 0);
    }

    /** From one foot over the top to the other. Where the outer line has legs, the inner one has them too. */
    private static int archSide(float hx, float height, int parts, float[] out, int at, boolean back) {
        boolean legs = height > hx + LEAST;   // both lines are smaller by the same, so they agree
        float rise = legs ? hx : height;
        int corners = parts + 1 + (legs ? 2 : 0);
        for (int i = 0; i < corners; i++) {
            int k = back ? corners - 1 - i : i;
            float x;
            float y;
            if (legs && (k == 0 || k == corners - 1)) {
                x = k == 0 ? -hx : hx;
                y = 0f;
            } else {
                double a = Math.PI * (k - (legs ? 1 : 0)) / parts;
                x = (float) (-StrictMath.cos(a) * hx);
                y = (float) (StrictMath.sin(a) * rise) + height - rise;
                if (a == 0 || k == corners - 1 - (legs ? 1 : 0)) {
                    y = height - rise;
                }
            }
            out[at++] = x;
            out[at++] = y;
        }
        return at;
    }

    private static void openings(float width, float height, List<Opening> openings) {
        for (int i = 0; i < openings.size(); i++) {
            Opening o = openings.get(i);
            String name = "opening " + (i + 1);
            check(name + ": width", o.width);
            check(name + ": height", o.height);
            if (!(Math.abs(o.x) + o.width / 2f <= width / 2f + 5e-4f) || !(o.y >= -5e-4f)
                    || !(o.y + o.height <= height + 5e-4f)) {
                throw new IllegalArgumentException(name + " is not within the wall of " + number(width) + " x "
                        + number(height) + " m");
            }
            for (int j = 0; j < i; j++) {
                Opening p = openings.get(j);
                if (Math.abs(o.x - p.x) < (o.width + p.width) / 2f + LEAST - 1e-4f
                        && o.y < p.y + p.height + LEAST - 1e-4f && p.y < o.y + o.height + LEAST - 1e-4f) {
                    throw new IllegalArgumentException(name + " is less than 1 cm from opening " + (j + 1));
                }
            }
        }
    }

    private static void check(String name, float value) {
        if (!(value >= LEAST - 1e-6f && value <= LARGEST)) {
            throw new IllegalArgumentException(name + " must be " + LEAST + " to " + (int) LARGEST + " m (was "
                    + number(value) + ")");
        }
    }

    private static void between(String name, int value, int least, int most) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(name + " must be " + least + " to " + most + " (was " + value + ")");
        }
    }

    // ---- Asking ----

    public Kind kind() {
        return kind;
    }

    /** The openings of a wall; empty for the others. */
    public List<Opening> openings() {
        return openings;
    }

    /** The material IDs of its faces, without those no face has. */
    public List<String> materials() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < shape.faces.size(); i++) {
            if (!out.contains(material(i))) {
                out.add(material(i));
            }
        }
        return out;
    }

    /** How many faces it has; their numbers begin at 0 and stay the same while the measures' counts do. */
    public int faces() {
        return shape.faces.size();
    }

    private String material(int face) {
        return materials[of == null ? 0 : of[face]];
    }

    /** The same shape, all of this material: one of {@link #GREYBOX} or a {@code material} asset. */
    public LevelShape withMaterial(String material) {
        Objects.requireNonNull(material, "material");
        return new LevelShape(kind, width, height, depth, round, count, openings, outline, new String[] {material},
                of == null ? null : new int[of.length], uv, shape);
    }

    /**
     * The same with the texture coordinates of a face moved, turned and scaled; without it they are metres from the
     * shape's sides.
     *
     * @param u metres along the face, and {@code v} up it
     * @param size how many times as large a picture is on it, above 0
     */
    public LevelShape withTexture(int face, float u, float v, float degrees, float size) {
        if (face < 0 || face >= faces()) {
            throw new IllegalArgumentException("face " + face + " of " + faces());
        }
        if (!(size > 0f) || !Float.isFinite(u + v + degrees + size)) {
            throw new IllegalArgumentException("the size of a texture must be above 0, and its numbers finite");
        }
        Map<Integer, float[]> next = new TreeMap<>(uv);
        if (u == 0f && v == 0f && degrees == 0f && size == 1f) {
            next.remove(face);
        } else {
            next.put(face, new float[] {u, v, degrees, size});
        }
        return new LevelShape(kind, width, height, depth, round, count, openings, outline, materials, of, next, shape);
    }

    /** The box round it. */
    public BoundingBox bounds(BoundingBox out) {
        out.inf();
        Vector3 v = new Vector3();
        for (int[] face : shape.faces) {
            for (int corner : face) {
                out.ext(point(corner, v));
            }
        }
        return out;
    }

    private Vector3 point(int corner, Vector3 out) {
        return out.set(shape.points.get(corner * 3), shape.points.get(corner * 3 + 1), shape.points.get(corner * 3 + 2));
    }

    // ---- Drawing ----

    /**
     * Makes the model under this ID, as {@link Assets#createModel(String, List)} does; the caller unloads it. Give the
     * {@code Model} component no material: the faces have theirs.
     */
    public void createModel(Assets assets, String id) {
        assets.createModel(id, meshes());
    }

    /** A mesh for each material, with flat faces. The {@link #GREYBOX} ones are one, with colours in the corners. */
    List<MeshData> meshes() {
        Map<String, IntArray> byMaterial = new LinkedHashMap<>();
        for (int i = 0; i < shape.faces.size(); i++) {
            String material = GREYBOX.contains(material(i)) ? GREY : material(i);
            byMaterial.computeIfAbsent(material, m -> new IntArray()).add(i);
        }
        Vector3 from = bounds(new BoundingBox()).min;
        List<MeshData> out = new ArrayList<>();
        for (Map.Entry<String, IntArray> each : byMaterial.entrySet()) {
            MeshData mesh = mesh(each.getValue(), from);
            mesh.material = each.getKey();
            out.add(mesh);
        }
        return out;
    }

    private MeshData mesh(IntArray faces, Vector3 from) {
        int corners = 0;
        int triangles = 0;
        for (int i = 0; i < faces.size; i++) {
            corners += shape.faces.get(faces.get(i)).length;
            triangles += shape.faces.get(faces.get(i)).length - 2;
        }
        MeshData out = new MeshData(corners, triangles * 3, true);
        IntArray cut = new IntArray();
        Vector3 n = new Vector3();
        Vector3 u = new Vector3();
        Vector3 v = new Vector3();
        Vector3 p = new Vector3();
        int vertex = 0;
        int index = 0;
        for (int i = 0; i < faces.size; i++) {
            int number = faces.get(i);
            int[] face = shape.faces.get(number);
            ShapeFaces.normal(shape.points, face, n).nor();
            across(n, u);
            v.set(n).crs(u);
            float[] own = uv.get(number);
            Color colour = colour(material(number));
            cut.clear();
            ShapeFaces.triangles(shape.points, face, cut);
            for (int j = 0; j < cut.size; j++) {
                out.indices[index++] = (short) (vertex + cut.get(j));
            }
            for (int corner : face) {
                point(corner, p);
                out.positions[vertex * 3] = p.x;
                out.positions[vertex * 3 + 1] = p.y;
                out.positions[vertex * 3 + 2] = p.z;
                out.normals[vertex * 3] = n.x;
                out.normals[vertex * 3 + 1] = n.y;
                out.normals[vertex * 3 + 2] = n.z;
                out.colours[vertex * 4] = colour.r;
                out.colours[vertex * 4 + 1] = colour.g;
                out.colours[vertex * 4 + 2] = colour.b;
                out.colours[vertex * 4 + 3] = 1f;
                p.sub(from);
                float s = p.dot(u);
                float t = -p.dot(v);   // pictures have their first row above
                if (own != null) {
                    float cos = MathUtils.cosDeg(own[2]);
                    float sin = MathUtils.sinDeg(own[2]);
                    float turned = (s * cos - t * sin) / own[3] - own[0];
                    t = (s * sin + t * cos) / own[3] + own[1];
                    s = turned;
                }
                out.uvs[vertex * 2] = s;
                out.uvs[vertex * 2 + 1] = t;
                vertex++;
            }
        }
        out.indexCount = index;   // corners in one line give no triangle
        return out;
    }

    /** Level along the face; along X where it lies flat. */
    private static void across(Vector3 normal, Vector3 out) {
        out.set(Vector3.Y).crs(normal);
        if (out.len2() < 1e-6f) {
            out.set(Vector3.X);
        } else {
            out.nor();
        }
    }

    private static Color colour(String material) {
        int i = GREYBOX.indexOf(material);
        if (i < 0) {
            return Color.WHITE;
        }
        Color c = Color.valueOf(COLOURS[i]);   // corners are in linear light
        c.r = linear(c.r);
        c.g = linear(c.g);
        c.b = linear(c.b);
        return c;
    }

    private static float linear(float c) {
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055) / 1.055, 2.4);
    }

    // ---- Being solid ----

    /** What is solid of it, in its own space: boxes for boxes, walls and stairs, triangles for the others. */
    public SolidParts solids() {
        float[] none = new float[0];
        switch (kind) {
            case BOX -> {
                return new SolidParts(new float[] {0f, height / 2f, 0f, width / 2f, height / 2f, depth / 2f}, none,
                        new int[0]);
            }
            case WALL -> {
                return new SolidParts(new WallCells(width, height, depth, openings).boxes(), none, new int[0]);
            }
            case STAIRS -> {
                float[] boxes = new float[count * 6];
                float deep = depth / count;
                for (int i = 0; i < count; i++) {   // each as high as it stands, so none is thin
                    float half = height * (i + 1) / count / 2f;
                    System.arraycopy(new float[] {0f, half, depth / 2f - deep * (i + 0.5f), width / 2f, half,
                        deep / 2f}, 0, boxes, i * 6, 6);
                }
                return new SolidParts(boxes, none, new int[0]);
            }
            default -> {
                IntArray indices = new IntArray();
                IntArray cut = new IntArray();
                for (int[] face : shape.faces) {
                    cut.clear();
                    ShapeFaces.triangles(shape.points, face, cut);
                    for (int i = 0; i < cut.size; i++) {
                        indices.add(face[cut.get(i)]);
                    }
                }
                return new SolidParts(none, shape.points.toArray(), indices.toArray());
            }
        }
    }

    /**
     * What it is on the plane of X and Z, for planar collision: one collider for most, several for walls with openings,
     * arches and outlines that are not convex. The first is for the shape's own entity.
     *
     * @param scaleY the entity's scale upwards, which colliders do not take on by themselves
     */
    public List<Collider> colliders(float scaleY) {
        List<Collider> out = new ArrayList<>();
        switch (kind) {
            case CYLINDER -> {
                Collider c = new Collider();
                c.radius = round;
                out.add(between(c, 0f, height, scaleY));
            }
            case WALL -> {
                float[] b = solids().boxes();
                for (int i = 0; i < b.length; i += 6) {
                    out.add(between(flat(b[i] - b[i + 3], b[i] + b[i + 3], -depth / 2f, depth / 2f),
                            b[i + 1] - b[i + 4], b[i + 1] + b[i + 4], scaleY));
                }
            }
            case ARCH -> arched(out, scaleY);
            case PRISM, MESH -> {
                BoundingBox box = bounds(new BoundingBox());
                float[] line = kind == Kind.PRISM ? outline : hull();
                if (line.length < 6) {   // an upright sheet
                    out.add(between(flat(box.min.x, Math.max(box.max.x, box.min.x + LEAST), box.min.z,
                            Math.max(box.max.z, box.min.z + LEAST)), box.min.y, box.max.y, scaleY));
                } else if (convex(line)) {
                    out.add(between(polygon(line), box.min.y, box.max.y, scaleY));
                } else {
                    int[] all = new int[line.length / 2];
                    FloatArray points = new FloatArray();
                    for (int i = 0; i < all.length; i++) {
                        all[i] = i;
                        points.add(line[i * 2], 0f, line[i * 2 + 1]);
                    }
                    IntArray cut = new IntArray();
                    ShapeFaces.triangles(points, all, cut);
                    for (int[] piece : pieces(line, cut)) {
                        float[] corners = corners(line, piece);
                        if (Math.abs(ShapeFaces.turning(corners)) > 2f * ShapeFaces.LEAST_AREA) {
                            out.add(between(polygon(corners), box.min.y, box.max.y, scaleY));
                        }
                    }
                }
            }
            default -> out.add(between(flat(-width / 2f, width / 2f, -depth / 2f, depth / 2f), 0f, height, scaleY));
        }
        return out;
    }

    /** Two legs and what lies on them, as low as the way is halfway to its sides. */
    private void arched(List<Collider> out, float scaleY) {
        float half = width / 2f;
        float inner = half - round;
        float rise = height > half + LEAST ? inner : height - round;   // as archSide has it
        float low = height - round - rise + rise * 0.866f;
        out.add(between(flat(-half, -inner, -depth / 2f, depth / 2f), 0f, height, scaleY));
        out.add(between(flat(inner, half, -depth / 2f, depth / 2f), 0f, height, scaleY));
        out.add(between(flat(-inner, inner, -depth / 2f, depth / 2f), low, height, scaleY));
    }

    /** Triangles of an outline put together as long as the pieces stay convex. */
    private static List<int[]> pieces(float[] line, IntArray cut) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < cut.size; i += 3) {
            out.add(new int[] {cut.get(i), cut.get(i + 1), cut.get(i + 2)});
        }
        for (int i = 0; i < out.size(); i++) {
            for (int j = i + 1; j < out.size(); j++) {
                int[] both = joined(line, out.get(i), out.get(j));
                if (both != null) {
                    out.set(i, both);
                    out.remove(j);
                    j = i;   // the larger piece may take one that was tried before
                }
            }
        }
        return out;
    }

    /** Both as one when they share a side and are convex together; else null. */
    private static int[] joined(float[] line, int[] a, int[] b) {
        for (int i = 0; i < a.length; i++) {
            for (int j = 0; j < b.length; j++) {
                if (a[i] != b[(j + 1) % b.length] || a[(i + 1) % a.length] != b[j]) {
                    continue;
                }
                int[] both = new int[a.length + b.length - 2];
                int n = 0;
                for (int k = 1; k < a.length; k++) {
                    both[n++] = a[(i + k) % a.length];
                }
                for (int k = 1; k < b.length; k++) {
                    both[n++] = b[(j + k) % b.length];
                }
                return convex(corners(line, both)) ? both : null;
            }
        }
        return null;
    }

    private static float[] corners(float[] line, int[] which) {
        float[] out = new float[which.length * 2];
        for (int i = 0; i < which.length; i++) {
            out[i * 2] = line[which[i] * 2];
            out[i * 2 + 1] = line[which[i] * 2 + 1];
        }
        return out;
    }

    private static Collider flat(float minX, float maxX, float minZ, float maxZ) {
        Collider c = new Collider();
        c.shape = Collider.Shape.BOX;
        c.halfX = (maxX - minX) / 2f;
        c.halfZ = (maxZ - minZ) / 2f;
        c.offsetX = (minX + maxX) / 2f;
        c.offsetZ = (minZ + maxZ) / 2f;
        return c;
    }

    private static Collider polygon(float[] points) {
        Collider c = new Collider();
        c.shape = Collider.Shape.POLYGON;
        c.points = points.clone();
        return c;
    }

    private static Collider between(Collider c, float low, float high, float scaleY) {
        c.minY = low * scaleY + SKIN;
        c.maxY = Math.max(c.minY, high * scaleY - SKIN);
        return c;
    }

    private static boolean convex(float[] line) {
        int n = line.length;
        for (int i = 0; i < n; i += 2) {
            float ax = line[(i + 2) % n] - line[i];
            float az = line[(i + 3) % n] - line[i + 1];
            float bx = line[(i + 4) % n] - line[(i + 2) % n];
            float bz = line[(i + 5) % n] - line[(i + 3) % n];
            if (az * bx - ax * bz < -1e-5f) {
                return false;
            }
        }
        return true;
    }

    /** The convex line round all corners seen from above, counter-clockwise; fewer than 3 for an upright sheet. */
    private float[] hull() {
        List<float[]> all = new ArrayList<>();
        for (int i = 0; i < shape.points.size; i += 3) {
            all.add(new float[] {shape.points.get(i), shape.points.get(i + 2)});
        }
        all.sort((a, b) -> a[0] != b[0] ? Float.compare(a[0], b[0]) : Float.compare(b[1], a[1]));
        List<float[]> line = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            int first = line.size();
            for (int i = 0; i < all.size(); i++) {
                float[] p = all.get(side == 0 ? i : all.size() - 1 - i);
                while (line.size() >= first + 2 && !left(line.get(line.size() - 2), line.get(line.size() - 1), p)) {
                    line.remove(line.size() - 1);
                }
                line.add(p);
            }
            line.remove(line.size() - 1);   // the other side begins there
        }
        FloatArray out = new FloatArray();
        for (float[] p : line) {
            out.add(p[0], p[1]);
        }
        return out.toArray();
    }

    private static boolean left(float[] a, float[] b, float[] c) {
        return ((double) b[1] - a[1]) * ((double) c[0] - b[0]) - ((double) b[0] - a[0]) * ((double) c[1] - b[1]) > 1e-7;
    }

    // ---- Files ----

    private static final Map<String, List<String>> KEYS = Map.of(
            "box", List.of("size"), "ramp", List.of("size"), "stairs", List.of("size", "steps"),
            "cylinder", List.of("radius", "height", "sides"), "arch", List.of("size", "thickness", "parts"),
            "prism", List.of("outline", "height"), "wall", List.of("size", "openings"),
            "mesh", List.of("points", "faces", "materials", "of"));

    /**
     * Reads what a map's object has under {@code "shape"}.
     *
     * @param where the map and the object, for messages
     * @return null with the reason in {@code problems} when it is no shape
     */
    public static LevelShape read(JsonValue json, String where, List<String> problems) {
        String at = where + ", shape: ";
        JsonValue name = json.isObject() ? json.get("kind") : null;
        if (name == null || !name.isString() || !KEYS.containsKey(name.asString())) {
            problems.add(at + "\"kind\" must be one of " + String.join(", ", new java.util.TreeSet<>(KEYS.keySet()))
                    + (name == null ? "" : " (was " + name.toJson(JsonWriter.OutputType.json) + ")"));
            return null;
        }
        String kind = name.asString();
        List<String> known = KEYS.get(kind);
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!known.contains(v.name) && !v.name.equals("kind") && !v.name.equals("uv")
                    && !(v.name.equals("material") && !kind.equals("mesh"))) {
                problems.add(at + "unknown key \"" + v.name + "\" (a " + kind + " has: " + String.join(", ", known)
                        + (kind.equals("mesh") ? "" : ", material") + ", uv)");
            }
        }
        try {
            LevelShape out = made(kind, json);
            JsonValue material = json.get("material");
            if (material != null && !kind.equals("mesh")) {
                if (!material.isString() || material.asString().isBlank()) {
                    throw new IllegalArgumentException("\"material\" must be text");
                }
                out = out.withMaterial(material.asString());
            }
            JsonValue uv = json.get("uv");
            for (JsonValue v = uv == null ? null : uv.child; v != null; v = v.next) {
                float[] n = numbers(v, "uv", 4);
                if (v.name == null || !v.name.matches("[0-9]{1,5}")) {
                    throw new IllegalArgumentException("\"uv\" must have the numbers of faces, "
                            + "{ \"3\": [0.5, 0, 90, 1] }");
                }
                out = out.withTexture(Integer.parseInt(v.name), n[0], n[1], n[2], n[3]);
            }
            return out;
        } catch (IllegalArgumentException e) {
            problems.add(at + e.getMessage());
            return null;
        }
    }

    private static LevelShape made(String kind, JsonValue json) {
        if (kind.equals("mesh")) {
            float[] points = numbers(json.get("points"), "points", -1);
            JsonValue list = json.get("faces");
            if (list == null || !list.isArray()) {
                throw new IllegalArgumentException("\"faces\" must be a list of lists of corners");
            }
            List<int[]> faces = new ArrayList<>();
            for (JsonValue f = list.child; f != null; f = f.next) {
                faces.add(whole(f, "faces"));
            }
            List<String> materials = new ArrayList<>();
            JsonValue names = json.get("materials");
            for (JsonValue m = names == null ? null : names.child; m != null; m = m.next) {
                if (!m.isString() || m.asString().isBlank()) {
                    throw new IllegalArgumentException("\"materials\" must be a list of texts");
                }
                materials.add(m.asString());
            }
            if (materials.isEmpty()) {
                materials.add(STANDARD);
            }
            return mesh(points, faces.toArray(new int[0][]), materials.toArray(new String[0]),
                    json.has("of") ? whole(json.get("of"), "of") : null);
        }
        if (kind.equals("prism")) {
            return prism(numbers(json.get("outline"), "outline", -1), number(json, "height"));
        }
        if (kind.equals("cylinder")) {
            return cylinder(number(json, "radius"), number(json, "height"), count(json, "sides", 16));
        }
        float[] size = numbers(json.get("size"), "size", 3);
        return switch (kind) {
            case "ramp" -> ramp(size[0], size[1], size[2]);
            case "stairs" -> stairs(size[0], size[1], size[2],
                    count(json, "steps", Math.max(1, Math.min(200, Math.round(size[1] / 0.2f)))));
            case "arch" -> arch(size[0], size[1], size[2], number(json, "thickness"), count(json, "parts", 8));
            case "wall" -> wall(size[0], size[1], size[2], openings(json.get("openings")));
            default -> box(size[0], size[1], size[2]);
        };
    }

    private static List<Opening> openings(JsonValue json) {
        List<Opening> out = new ArrayList<>();
        if (json != null && !json.isArray()) {
            throw new IllegalArgumentException("\"openings\" must be a list");
        }
        for (JsonValue v = json == null ? null : json.child; v != null; v = v.next) {
            String name = "opening " + (out.size() + 1) + ": ";
            if (!v.isObject()) {
                throw new IllegalArgumentException(name + "must be { \"at\": [x, y], \"size\": [width, height] }");
            }
            for (JsonValue k = v.child; k != null; k = k.next) {
                if (!k.name.equals("at") && !k.name.equals("size") && !k.name.equals("prefab")) {
                    throw new IllegalArgumentException(name + "unknown key \"" + k.name + "\" (known: at, size, prefab)");
                }
            }
            float[] at = numbers(v.get("at"), name + "at", 2);
            float[] size = numbers(v.get("size"), name + "size", 2);
            JsonValue prefab = v.get("prefab");
            if (prefab != null && (!prefab.isString() || prefab.asString().isBlank())) {
                throw new IllegalArgumentException(name + "\"prefab\" must be text");
            }
            out.add(new Opening(at[0], at[1], size[0], size[1], prefab == null ? null : prefab.asString()));
        }
        return out;
    }

    private static float number(JsonValue json, String key) {
        JsonValue v = json.get(key);
        if (v == null || !v.isNumber()) {
            throw new IllegalArgumentException("\"" + key + "\" is required (a number)");
        }
        return v.asFloat();
    }

    private static int count(JsonValue json, String key, int fallback) {
        JsonValue v = json.get(key);
        if (v != null && !v.isLong()) {
            throw new IllegalArgumentException("\"" + key + "\" must be a whole number");
        }
        return v == null ? fallback : v.asInt();
    }

    /** @param size how many there must be, or -1 for any */
    private static float[] numbers(JsonValue v, String key, int size) {
        boolean good = v != null && v.isArray() && (size < 0 || v.size == size);
        for (JsonValue n = good ? v.child : null; n != null; n = n.next) {
            good &= n.isNumber();
        }
        if (!good) {
            throw new IllegalArgumentException("\"" + key + "\" must be a list of " + (size < 0 ? "" : size + " ")
                    + "numbers");
        }
        return v.asFloatArray();
    }

    private static int[] whole(JsonValue v, String key) {
        boolean good = v.isArray();
        for (JsonValue n = good ? v.child : null; n != null; n = n.next) {
            good &= n.isLong();
        }
        if (!good) {
            throw new IllegalArgumentException("\"" + key + "\" must have lists of whole numbers");
        }
        return v.asIntArray();
    }

    /** The same faces as a {@link #mesh}, whose corners can be moved one by one; its measures are gone. */
    public LevelShape toMesh() {
        return kind == Kind.MESH ? this : new LevelShape(Kind.MESH, 0f, 0f, 0f, 0f, 0, List.of(), null,
                materials.clone(), new int[shape.faces.size()], uv, shape);
    }

    /** What {@link #read} reads, for tools that write maps; a new value each time. */
    public JsonValue write() {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("kind", new JsonValue(kind.name().toLowerCase(Locale.ROOT)));
        switch (kind) {
            case CYLINDER -> {
                out.addChild("radius", value(round));
                out.addChild("height", value(height));
                out.addChild("sides", new JsonValue((long) count));
            }
            case PRISM -> {
                out.addChild("outline", list(outline));
                out.addChild("height", value(height));
            }
            case MESH -> {
                out.addChild("points", list(shape.points.toArray()));
                JsonValue faces = new JsonValue(JsonValue.ValueType.array);
                shape.faces.forEach(face -> faces.addChild(list(face)));
                out.addChild("faces", faces);
                JsonValue names = new JsonValue(JsonValue.ValueType.array);
                for (String material : materials) {
                    names.addChild(new JsonValue(material));
                }
                out.addChild("materials", names);
                if (materials.length > 1) {
                    out.addChild("of", list(of));
                }
            }
            default -> {
                out.addChild("size", list(width, height, depth));
                if (kind == Kind.STAIRS) {
                    out.addChild("steps", new JsonValue((long) count));
                } else if (kind == Kind.ARCH) {
                    out.addChild("thickness", value(round));
                    out.addChild("parts", new JsonValue((long) count));
                }
            }
        }
        if (kind != Kind.MESH) {
            out.addChild("material", new JsonValue(materials[0]));
        }
        if (!openings.isEmpty()) {
            JsonValue holes = new JsonValue(JsonValue.ValueType.array);
            for (Opening o : openings) {
                JsonValue hole = new JsonValue(JsonValue.ValueType.object);
                hole.addChild("at", list(o.x, o.y));
                hole.addChild("size", list(o.width, o.height));
                if (o.prefab != null) {
                    hole.addChild("prefab", new JsonValue(o.prefab));
                }
                holes.addChild(hole);
            }
            out.addChild("openings", holes);
        }
        if (!uv.isEmpty()) {
            JsonValue all = new JsonValue(JsonValue.ValueType.object);
            uv.forEach((face, n) -> all.addChild(String.valueOf(face), list(n)));
            out.addChild("uv", all);
        }
        return out;
    }

    /** As short as the number can be: 0.2, not 0.20000000298. */
    private static JsonValue value(float v) {
        return new JsonValue(Double.parseDouble(Float.toString(v)));
    }

    private static JsonValue list(float... values) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float v : values) {
            out.addChild(value(v));
        }
        return out;
    }

    private static JsonValue list(int[] values) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (int v : values) {
            out.addChild(new JsonValue((long) v));
        }
        return out;
    }

    private static String number(float v) {
        return v == Math.rint(v) && Math.abs(v) < 1e6f ? String.valueOf((long) v) : String.valueOf(v);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LevelShape s && s.kind == kind && s.width == width && s.height == height
                && s.depth == depth && s.round == round && s.count == count && s.openings.equals(openings)
                && Arrays.equals(s.outline, outline) && Arrays.equals(s.materials, materials)
                && Arrays.equals(s.of, of) && sameTextures(s) && sameFaces(s);
    }

    private boolean sameTextures(LevelShape s) {
        if (!s.uv.keySet().equals(uv.keySet())) {
            return false;
        }
        for (Map.Entry<Integer, float[]> each : uv.entrySet()) {
            if (!Arrays.equals(each.getValue(), s.uv.get(each.getKey()))) {
                return false;
            }
        }
        return true;
    }

    /** The measures of the others say what their faces are. */
    private boolean sameFaces(LevelShape s) {
        if (kind != Kind.MESH) {
            return true;
        }
        boolean same = s.shape.points.equals(shape.points) && s.shape.faces.size() == shape.faces.size();
        for (int i = 0; same && i < shape.faces.size(); i++) {
            same = Arrays.equals(s.shape.faces.get(i), shape.faces.get(i));
        }
        return same;
    }

    @Override
    public int hashCode() {
        int out = Objects.hash(kind, width, height, depth, round, count, openings, uv.keySet());
        out = out * 31 + Arrays.hashCode(outline);
        out = out * 31 + Arrays.hashCode(materials);
        return out * 31 + (kind == Kind.MESH ? shape.points.hashCode() : 0);
    }

    /** Its kind and size, for lists and messages: {@code wall 12 x 3 x 0.2 m}. */
    @Override
    public String toString() {
        BoundingBox box = bounds(new BoundingBox());
        return kind.name().toLowerCase(Locale.ROOT) + " " + rounded(box.getWidth()) + " x " + rounded(box.getHeight())
                + " x " + rounded(box.getDepth()) + " m";
    }

    private static String rounded(float v) {
        return number(Math.round(v * 100f) / 100f);
    }
}
