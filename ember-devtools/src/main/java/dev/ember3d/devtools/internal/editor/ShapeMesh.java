package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.EarClippingTriangulator;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ShortArray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The corners and faces of a greybox shape that is edited freely (F3-170). Never changes: every operation gives a new
 * one, or throws {@link IllegalArgumentException} with the reason when it would leave a broken mesh. An edge is named by
 * {@link #edge}. Knows nothing of ImGui, GL or files.
 */
final class ShapeMesh {

    /** Square metres: a smaller face is none. */
    private static final float LEAST_AREA = 1e-6f;
    /** Metres that a corner may lie outside its face's plane. */
    private static final float FLAT = 2e-3f;
    static final int MOST_FACES = 5000;

    /** A new mesh, and what is selected in it. */
    record Result(ShapeMesh mesh, Set<Integer> corners, Set<Integer> faces) {
    }

    final Vector3[] points;
    /** Counter-clockwise from outside. */
    final int[][] faces;
    final String[] materials;
    /** Which of the materials each face has. */
    final int[] of;

    private ShapeMesh(List<Vector3> points, List<int[]> faces, String[] materials, List<Integer> of) {
        this.points = points.toArray(new Vector3[0]);
        this.faces = faces.toArray(new int[0][]);
        this.materials = materials;
        this.of = of.stream().mapToInt(i -> i).toArray();
    }

    /** @param json of the kind {@code mesh} */
    static ShapeMesh read(JsonValue json) {
        float[] p = json.get("points").asFloatArray();
        List<Vector3> points = new ArrayList<>();
        for (int i = 0; i + 2 < p.length; i += 3) {
            points.add(new Vector3(p[i], p[i + 1], p[i + 2]));
        }
        List<int[]> faces = new ArrayList<>();
        for (JsonValue f = json.get("faces").child; f != null; f = f.next) {
            faces.add(f.asIntArray());
        }
        JsonValue names = json.get("materials");
        JsonValue which = json.get("of");
        List<Integer> of = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            of.add(which == null ? 0 : which.getInt(i));
        }
        return new ShapeMesh(points, faces, names == null || names.size == 0 ? new String[] {"ember.greybox.wall"}
                : names.asStringArray(), of);
    }

    JsonValue write() {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("kind", new JsonValue("mesh"));
        JsonValue all = new JsonValue(JsonValue.ValueType.array);
        for (Vector3 p : points) {
            for (float v : new float[] {p.x, p.y, p.z}) {
                all.addChild(new JsonValue(Double.parseDouble(Float.toString(v))));
            }
        }
        out.addChild("points", all);
        JsonValue lists = new JsonValue(JsonValue.ValueType.array);
        for (int[] face : faces) {
            lists.addChild(list(face));
        }
        out.addChild("faces", lists);
        JsonValue names = new JsonValue(JsonValue.ValueType.array);
        for (String material : materials) {
            names.addChild(new JsonValue(material));
        }
        out.addChild("materials", names);
        if (materials.length > 1) {
            out.addChild("of", list(of));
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

    // ---- What there is ----

    /** An edge by its two corners, in either order. */
    static long edge(int a, int b) {
        return (long) Math.min(a, b) << 32 | Math.max(a, b);
    }

    static int first(long edge) {
        return (int) (edge >> 32);
    }

    static int second(long edge) {
        return (int) edge;
    }

    /** The faces at each edge. */
    Map<Long, List<Integer>> edges() {
        Map<Long, List<Integer>> out = new LinkedHashMap<>();
        for (int f = 0; f < faces.length; f++) {
            int[] face = faces[f];
            for (int i = 0; i < face.length; i++) {
                out.computeIfAbsent(edge(face[i], face[(i + 1) % face.length]), e -> new ArrayList<>(2)).add(f);
            }
        }
        return out;
    }

    /** Whether some edge has a face on one side only; it is solid all the same, by its triangles. */
    boolean isOpen() {
        return edges().values().stream().anyMatch(at -> at.size() == 1);
    }

    /** The direction a face looks; its length is twice its area. */
    Vector3 normal(int face) {
        return normal(points, faces[face]);
    }

    private static Vector3 normal(Vector3[] points, int[] face) {
        Vector3 out = new Vector3();
        Vector3 from = points[face[0]];
        for (int i = 1; i + 1 < face.length; i++) {
            out.add(new Vector3(points[face[i]]).sub(from).crs(new Vector3(points[face[i + 1]]).sub(from)));
        }
        return out;
    }

    Vector3 middle(Collection<Integer> corners) {
        Vector3 out = new Vector3();
        corners.forEach(c -> out.add(points[c]));
        return corners.isEmpty() ? out : out.scl(1f / corners.size());
    }

    Set<Integer> cornersOf(Collection<Integer> chosen) {
        Set<Integer> out = new LinkedHashSet<>();
        for (int f : chosen) {
            for (int c : faces[f]) {
                out.add(c);
            }
        }
        return out;
    }

    /** The triangles of a face, three corners each. */
    int[] triangles(int face) {
        return triangles(points, faces[face]);
    }

    private static int[] triangles(Vector3[] points, int[] face) {
        if (face.length == 3) {
            return face;
        }
        Vector3 n = normal(points, face);
        float ax = Math.abs(n.x);
        float ay = Math.abs(n.y);
        float az = Math.abs(n.z);
        float[] flat = new float[face.length * 2];
        boolean turned = (ax >= ay && ax >= az ? n.x : ay >= az ? n.y : n.z) < 0f;
        for (int i = 0; i < face.length; i++) {
            Vector3 p = points[face[i]];
            float u = ax >= ay && ax >= az ? p.y : ay >= az ? p.z : p.x;
            float v = ax >= ay && ax >= az ? p.z : ay >= az ? p.x : p.y;
            flat[i * 2] = turned ? v : u;
            flat[i * 2 + 1] = turned ? u : v;
        }
        ShortArray cut = new EarClippingTriangulator().computeTriangles(flat);
        int[] out = new int[cut.size];
        for (int i = 0; i + 2 < cut.size; i += 3) {
            int a = cut.get(i);
            int b = cut.get(i + 1);
            int c = cut.get(i + 2);
            float area = (flat[b * 2] - flat[a * 2]) * (flat[c * 2 + 1] - flat[a * 2 + 1])
                    - (flat[c * 2] - flat[a * 2]) * (flat[b * 2 + 1] - flat[a * 2 + 1]);
            out[i] = face[a];
            out[i + 1] = face[area >= 0f ? b : c];
            out[i + 2] = face[area >= 0f ? c : b];
        }
        return out;
    }

    // ---- Making a new one ----

    /** Collects a new mesh; what is not used any more is left out at the end. */
    private final class Next {
        final List<Vector3> corners = new ArrayList<>();
        final List<int[]> made = new ArrayList<>();
        final List<Integer> with = new ArrayList<>();
        final Set<Integer> chosenCorners = new LinkedHashSet<>();
        final Set<Integer> chosenFaces = new LinkedHashSet<>();
        String[] names = materials;

        Next() {
            for (Vector3 p : points) {
                corners.add(new Vector3(p));
            }
            for (int f = 0; f < faces.length; f++) {
                made.add(faces[f].clone());
                with.add(of[f]);
            }
        }

        int corner(Vector3 at) {
            corners.add(new Vector3(at));
            return corners.size() - 1;
        }

        void face(int material, int... face) {
            made.add(face);
            with.add(material);
        }

        /** @throws IllegalArgumentException when it is broken */
        Result done() {
            List<int[]> faces = new ArrayList<>();
            List<Integer> with = new ArrayList<>();
            Set<Integer> chosen = new LinkedHashSet<>();
            for (Vector3 p : corners) {
                p.set(MapDocument.rounded(p.x), MapDocument.rounded(p.y), MapDocument.rounded(p.z));
            }
            Vector3[] all = corners.toArray(new Vector3[0]);
            for (int f = 0; f < made.size(); f++) {
                int[] face = made.get(f);
                if (face == null) {
                    continue;
                }
                List<int[]> parts = isFlat(all, face) ? List.of(face) : split(triangles(all, face));
                for (int[] part : parts) {
                    if (normal(all, part).len() / 2f < LEAST_AREA) {
                        throw new IllegalArgumentException("A face would have no area");
                    }
                    if (chosenFaces.contains(f)) {
                        chosen.add(faces.size());
                    }
                    faces.add(part);
                    with.add(this.with.get(f));
                }
            }
            if (faces.isEmpty()) {
                throw new IllegalArgumentException("Nothing would be left; delete the object instead");
            }
            if (faces.size() > MOST_FACES) {
                throw new IllegalArgumentException("More than " + MOST_FACES + " faces");
            }
            int[] number = new int[all.length];
            Arrays.fill(number, -1);
            List<Vector3> used = new ArrayList<>();
            for (int[] face : faces) {
                for (int i = 0; i < face.length; i++) {
                    if (number[face[i]] < 0) {
                        number[face[i]] = -2;
                    }
                }
            }
            for (int i = 0; i < all.length; i++) {
                if (number[i] == -2) {
                    number[i] = used.size();
                    used.add(all[i]);
                }
            }
            List<int[]> numbered = new ArrayList<>();
            for (int[] face : faces) {
                numbered.add(Arrays.stream(face).map(c -> number[c]).toArray());
            }
            Set<Integer> corners = new LinkedHashSet<>();
            chosenCorners.stream().filter(c -> number[c] >= 0).forEach(c -> corners.add(number[c]));
            ShapeMesh out = new ShapeMesh(used, numbered, names, with);
            for (Map.Entry<Long, List<Integer>> each : out.edges().entrySet()) {
                if (each.getValue().size() > 2) {
                    throw new IllegalArgumentException("Three faces would meet at one edge");
                }
            }
            return new Result(out, corners, chosen);
        }
    }

    private static List<int[]> split(int[] triangles) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 2 < triangles.length; i += 3) {
            out.add(new int[] {triangles[i], triangles[i + 1], triangles[i + 2]});
        }
        return out;
    }

    private static boolean isFlat(Vector3[] points, int[] face) {
        if (face.length == 3) {
            return true;
        }
        Vector3 n = normal(points, face).nor();
        if (n.isZero()) {
            return true;   // found out to have no area
        }
        Vector3 middle = new Vector3();
        for (int c : face) {
            middle.add(points[c]);
        }
        float at = middle.scl(1f / face.length).dot(n);
        for (int c : face) {
            if (Math.abs(points[c].dot(n) - at) > FLAT) {
                return false;
            }
        }
        return true;
    }

    // ---- Operations ----

    /** With some corners elsewhere; faces that are not flat any more fall into triangles. */
    Result moved(Map<Integer, Vector3> to, Set<Integer> chosenFaces) {
        Next next = new Next();
        to.forEach((c, at) -> next.corners.get(c).set(at));
        next.chosenCorners.addAll(to.keySet());
        next.chosenFaces.addAll(chosenFaces);
        return next.done();
    }

    /**
     * Pulls faces out: they get corners of their own, and walls grow at their rim. They move by {@code by}.
     */
    Result extruded(Set<Integer> chosen, Vector3 by) {
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("Choose faces first");
        }
        if (by.len() < 1e-3f) {
            throw new IllegalArgumentException("Pull it farther");
        }
        Next next = new Next();
        Map<Integer, Integer> copy = new HashMap<>();
        Set<Integer> inside = cornersOf(chosen);
        Set<Integer> rim = new HashSet<>();
        List<int[]> walls = new ArrayList<>();
        for (int f : chosen) {
            int[] face = faces[f];
            for (int i = 0; i < face.length; i++) {
                int a = face[i];
                int b = face[(i + 1) % face.length];
                boolean shared = false;
                for (int other : chosen) {
                    shared |= other != f && has(faces[other], b, a);
                }
                if (!shared) {
                    walls.add(new int[] {a, b, f});
                    rim.add(a);
                    rim.add(b);
                }
            }
        }
        for (int c : inside) {
            // a corner within the faces moves on; also one of the rim that nothing else holds, but for its walls
            copy.put(c, rim.contains(c) ? next.corner(points[c]) : c);
            next.corners.get(copy.get(c)).add(by);
        }
        for (int f : chosen) {
            next.made.set(f, Arrays.stream(faces[f]).map(copy::get).toArray());
            next.chosenFaces.add(f);
        }
        for (int[] wall : walls) {
            next.face(of[wall[2]], wall[0], wall[1], copy.get(wall[1]), copy.get(wall[0]));
        }
        next.chosenCorners.addAll(copy.values());
        return next.done();
    }

    private static boolean has(int[] face, int a, int b) {
        for (int i = 0; i < face.length; i++) {
            if (face[i] == a && face[(i + 1) % face.length] == b) {
                return true;
            }
        }
        return false;
    }

    /** The mean direction of faces, of length 1; up when they look to all sides. */
    Vector3 way(Collection<Integer> chosen) {
        Vector3 out = new Vector3();
        chosen.forEach(f -> out.add(normal(f)));
        return out.len() < 1e-5f ? new Vector3(0f, 1f, 0f) : out.nor();
    }

    /** A smaller face within each, this far from its sides. */
    Result inset(Set<Integer> chosen, float by) {
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("Choose faces first");
        }
        if (by < 1e-3f) {
            throw new IllegalArgumentException("It needs a distance");
        }
        Next next = new Next();
        for (int f : chosen) {
            int[] face = faces[f];
            int n = face.length;
            Vector3 normal = normal(f).nor();
            int[] inner = new int[n];
            Vector3[] at = new Vector3[n];
            for (int i = 0; i < n; i++) {
                Vector3 p = points[face[i]];
                Vector3 in = new Vector3(normal).crs(new Vector3(p).sub(points[face[(i + n - 1) % n]]).nor());
                Vector3 out = new Vector3(normal).crs(new Vector3(points[face[(i + 1) % n]]).sub(p).nor());
                float sharp = 1f + in.dot(out);
                if (sharp < 0.05f) {
                    throw new IllegalArgumentException("A corner is too sharp for it");
                }
                at[i] = new Vector3(p).mulAdd(in.add(out), by / sharp);
            }
            for (int i = 0; i < n; i++) {
                Vector3 before = new Vector3(points[face[(i + 1) % n]]).sub(points[face[i]]);
                if (new Vector3(at[(i + 1) % n]).sub(at[i]).dot(before) <= 1e-3f * before.len()) {
                    throw new IllegalArgumentException("The face is too small for it");
                }
                inner[i] = next.corner(at[i]);
            }
            next.made.set(f, inner);
            next.chosenFaces.add(f);
            for (int i = 0; i < n; i++) {
                next.face(of[f], face[i], face[(i + 1) % n], inner[(i + 1) % n], inner[i]);
                next.chosenCorners.add(inner[i]);
            }
        }
        return next.done();
    }

    /**
     * Cuts all round across an edge, through faces of four corners, as far as there are such.
     *
     * @param part 0 to 1, from the edge's first corner
     */
    Result cut(long edge, float part) {
        Map<Long, List<Integer>> edges = edges();
        if (!edges.containsKey(edge)) {
            throw new IllegalArgumentException("There is no such edge");
        }
        float at = Math.max(0.001f, Math.min(0.999f, part));
        Next next = new Next();
        Map<Long, Integer> cuts = new LinkedHashMap<>();
        Set<Integer> done = new HashSet<>();
        cuts.put(edge, next.corner(new Vector3(points[first(edge)]).lerp(points[second(edge)], at)));
        for (int begin : edges.get(edge)) {
            int a = first(edge);   // the end that the part counts from, carried along
            int b = second(edge);
            int face = begin;
            while (face >= 0 && faces[face].length == 4 && done.add(face)) {
                int[] f = faces[face];
                int i = has(f, a, b) ? index(f, a) : index(f, b);
                boolean forward = has(f, a, b);
                int c = f[(i + (forward ? 3 : 2)) % 4];   // beside a
                int d = f[(i + (forward ? 2 : 3)) % 4];   // beside b
                long opposite = edge(c, d);
                Integer from = cuts.get(edge(a, b));
                Integer to = cuts.get(opposite);
                if (to == null) {
                    to = next.corner(new Vector3(points[c]).lerp(points[d], at));
                    cuts.put(opposite, to);
                }
                if (forward) {
                    next.made.set(face, new int[] {a, from, to, c});
                    next.face(of[face], from, b, d, to);
                } else {
                    next.made.set(face, new int[] {from, a, c, to});
                    next.face(of[face], b, from, to, d);
                }
                a = c;
                b = d;
                int last = face;
                face = edges.get(opposite).stream().filter(o -> o != last).findFirst().orElse(-1);
            }
        }
        // Faces that were not cut get the new corner on their side, so that no gap opens there.
        for (Map.Entry<Long, Integer> cut : cuts.entrySet()) {
            for (int f : edges.get(cut.getKey())) {
                if (!done.contains(f)) {
                    next.made.set(f, with(next.made.get(f), cut.getKey(), cut.getValue()));
                }
            }
        }
        next.chosenCorners.addAll(cuts.values());
        return next.done();
    }

    private static int index(int[] face, int corner) {
        for (int i = 0; i < face.length; i++) {
            if (face[i] == corner) {
                return i;
            }
        }
        return -1;
    }

    private static int[] with(int[] face, long edge, int corner) {
        int[] out = new int[face.length + 1];
        int n = 0;
        for (int i = 0; i < face.length; i++) {
            out[n++] = face[i];
            if (n <= face.length && edge(face[i], face[(i + 1) % face.length]) == edge) {
                out[n++] = corner;
            }
        }
        return out;
    }

    Result without(Set<Integer> chosen) {
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("Choose faces first");
        }
        Next next = new Next();
        chosen.forEach(f -> next.made.set(f, null));
        return next.done();
    }

    /** The faces that have one of these corners, or all of an edge's. */
    Set<Integer> facesAt(Collection<Integer> corners, Collection<Long> edges) {
        Set<Integer> out = new TreeSet<>();
        for (int f = 0; f < faces.length; f++) {
            for (int i = 0; i < faces[f].length; i++) {
                if (corners.contains(faces[f][i])
                        || edges.contains(edge(faces[f][i], faces[f][(i + 1) % faces[f].length]))) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    /** A new face between open edges: over a hole whose corners are chosen, or between two edges. */
    Result filled(Set<Integer> corners) {
        // The open edges among them, each the other way round from the face that has it.
        Map<Integer, Integer> on = new HashMap<>();
        int material = 0;
        Map<Long, List<Integer>> edges = edges();
        for (Map.Entry<Long, List<Integer>> each : edges.entrySet()) {
            int a = first(each.getKey());
            int b = second(each.getKey());
            if (each.getValue().size() == 1 && corners.contains(a) && corners.contains(b)) {
                boolean forward = has(faces[each.getValue().get(0)], a, b);
                on.put(forward ? b : a, forward ? a : b);
                material = of[each.getValue().get(0)];
            }
        }
        if (corners.size() < 3) {
            throw new IllegalArgumentException("Choose the corners or edges round a hole");
        }
        List<Integer> loop = new ArrayList<>();
        Integer begin = on.keySet().stream().filter(c -> !on.containsValue(c)).findFirst()
                .orElse(on.isEmpty() ? null : on.keySet().iterator().next());
        Set<Integer> left = new LinkedHashSet<>(corners);
        while (!left.isEmpty()) {
            if (begin == null) {
                throw new IllegalArgumentException("A new face can only go between open edges");
            }
            for (Integer c = begin; c != null && left.remove(c); c = on.get(c)) {
                loop.add(c);
            }
            begin = on.keySet().stream().filter(left::contains).filter(c -> !on.containsValue(c)).findFirst()
                    .orElse(null);
            if (begin == null && !left.isEmpty() && on.keySet().stream().noneMatch(left::contains)) {
                begin = left.iterator().next();
            }
        }
        int[] face = loop.stream().mapToInt(i -> i).toArray();
        for (int i = 0; i < face.length; i++) {
            List<Integer> there = edges.get(edge(face[i], face[(i + 1) % face.length]));
            if (there != null && there.size() > 1) {
                throw new IllegalArgumentException("There are faces on both sides already");
            }
        }
        if (!isFlat(points, face) && normal(points, face).len() < LEAST_AREA) {
            throw new IllegalArgumentException("Its corners are not round a hole");
        }
        Next next = new Next();
        next.chosenFaces.add(next.made.size());
        next.chosenCorners.addAll(corners);
        next.face(material, face);
        return next.done();
    }

    /** Puts corners together at their middle; faces that lose their area go. */
    Result merged(Set<Integer> corners) {
        if (corners.size() < 2) {
            throw new IllegalArgumentException("Choose two or more corners");
        }
        Next next = new Next();
        int one = corners.iterator().next();
        next.corners.get(one).set(middle(corners));
        for (int f = 0; f < faces.length; f++) {
            List<Integer> now = new ArrayList<>();
            for (int c : faces[f]) {
                int to = corners.contains(c) ? one : c;
                if (now.isEmpty() || now.get(now.size() - 1) != to) {
                    now.add(to);
                }
            }
            if (now.size() > 1 && now.get(0).equals(now.get(now.size() - 1))) {
                now.remove(now.size() - 1);
            }
            if (now.size() != new HashSet<>(now).size()) {
                throw new IllegalArgumentException("A face would touch itself; choose corners beside each other");
            }
            next.made.set(f, now.size() < 3 ? null : now.stream().mapToInt(i -> i).toArray());
        }
        next.chosenCorners.add(one);
        return next.done();
    }

    /** Gives faces corners of their own, so that they can be moved away. */
    Result split(Set<Integer> chosen) {
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("Choose faces first");
        }
        Next next = new Next();
        Map<Integer, Integer> copy = new HashMap<>();
        for (int f : chosen) {
            next.made.set(f, Arrays.stream(faces[f]).map(c -> copy.computeIfAbsent(c, k -> next.corner(points[k])))
                    .toArray());
            next.chosenFaces.add(f);
        }
        next.chosenCorners.addAll(copy.values());
        return next.done();
    }

    /** Turns faces round, so that they are seen from the other side. */
    Result flipped(Set<Integer> chosen) {
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("Choose faces first");
        }
        Next next = new Next();
        for (int f : chosen) {
            int[] face = faces[f];
            int[] back = new int[face.length];
            for (int i = 0; i < face.length; i++) {
                back[i] = face[face.length - 1 - i];
            }
            next.made.set(f, back);
            next.chosenFaces.add(f);
        }
        next.chosenCorners.addAll(cornersOf(chosen));
        return next.done();
    }

    /** Gives faces a material; ones that no face has any more are forgotten. */
    Result painted(Set<Integer> chosen, String material) {
        List<String> names = new ArrayList<>();
        Next next = new Next();
        for (int f = 0; f < faces.length; f++) {
            String its = chosen.contains(f) ? material : materials[of[f]];
            if (!names.contains(its)) {
                names.add(its);
            }
            next.with.set(f, names.indexOf(its));
        }
        next.names = names.toArray(new String[0]);
        next.chosenFaces.addAll(chosen);
        next.chosenCorners.addAll(cornersOf(chosen));
        return next.done();
    }
}
