package dev.ember3d.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.tools.assets.GltfFile;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Makes the thumbnails of a game's assets from their files (F3-106), and keeps them as PNG under a hash of all files
 * that are in the picture. For one thread at a time, which is not the one that draws.
 */
final class ThumbnailMaker {

    static final int SIZE = 128;
    /** Part of the hash: goes up when the pictures would come out differently. */
    private static final String VERSION = "1";
    private static final Set<String> SHOWN = Set.of("model", "prefab", "map", "texture", "material", "effect");
    private static final int DEEPEST = 16;
    private static final int MOST_TEXTURES = 24;

    private final AssetIndex index;
    private final Path folder;
    private final Map<Path, String> hashes = new HashMap<>();
    private final Map<Path, BufferedImage> textures = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Path, BufferedImage> eldest) {
            return size() > MOST_TEXTURES;
        }
    };

    /** @param folder where the pictures are kept, or null to keep none */
    ThumbnailMaker(AssetIndex index, Path folder) {
        this.index = index;
        this.folder = folder;
    }

    /** Whether assets of this type have a picture. */
    static boolean shows(String type) {
        return SHOWN.contains(type);
    }

    /**
     * The picture of an asset, made or kept from the last time.
     *
     * @throws IOException when one of its files cannot be read
     */
    BufferedImage picture(AssetInfo asset) throws IOException {
        Set<Path> files = new LinkedHashSet<>();
        files(asset, files, 0);
        Path kept = folder == null ? null : folder.resolve(hash(asset.type(), files) + ".png");
        if (kept != null && Files.isRegularFile(kept)) {
            BufferedImage read = ImageIO.read(kept.toFile());
            if (read != null) {
                return read;
            }
        }
        BufferedImage made = make(asset);
        if (kept != null) {
            Files.createDirectories(folder);
            ImageIO.write(made, "png", kept.toFile());
        }
        return made;
    }

    private BufferedImage make(AssetInfo asset) throws IOException {
        Path file = index.assets().resolve(asset.path());
        return switch (asset.type()) {
            case "texture" -> ThumbnailPainter.smaller(image(file), SIZE);
            case "material" -> material(json(file));
            case "effect" -> effect(json(file));
            default -> {
                List<ThumbnailPainter.Piece> pieces = new ArrayList<>();
                pieces(asset, new Matrix4(), pieces, 0);
                yield ThumbnailPainter.paint(pieces, SIZE);
            }
        };
    }

    // ---- What belongs to a picture ----

    private void files(AssetInfo asset, Set<Path> out, int depth) throws IOException {
        Path file = index.assets().resolve(asset.path());
        if (depth > DEEPEST || !out.add(file) || asset.isMissing()) {
            return;
        }
        if (asset.type().equals("model")) {
            if (asset.path().endsWith(".gltf")) {
                String text = Files.readString(file);
                for (AssetIndex.Quoted q : AssetIndex.quoted(text)) {
                    if ("uri".equals(q.key()) && !q.text().startsWith("data:")) {
                        out.add(file.resolveSibling(q.text().replace("%20", " ")).normalize());
                    }
                }
            }
        } else if (asset.path().endsWith(".json")) {
            for (AssetIndex.Quoted q : AssetIndex.quoted(Files.readString(file))) {
                AssetInfo used = q.isKey() ? null : index.get(q.text());
                if (used != null && Set.of("model", "prefab", "texture").contains(used.type())) {
                    files(used, out, depth + 1);
                }
            }
        }
    }

    private String hash(String type, Set<Path> files) throws IOException {
        MessageDigest all = sha();
        all.update((VERSION + type).getBytes());
        for (Path file : files) {
            String one = hashes.get(file);
            if (one == null) {
                one = Files.isRegularFile(file) ? HexFormat.of().formatHex(sha().digest(Files.readAllBytes(file)))
                        : "missing";
                hashes.put(file, one);   // files that change get a new index, and with it a new maker
            }
            all.update(one.getBytes());
        }
        return HexFormat.of().formatHex(all.digest());
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void pieces(AssetInfo asset, Matrix4 pose, List<ThumbnailPainter.Piece> out, int depth)
            throws IOException {
        if (depth > DEEPEST || asset == null || asset.isMissing()) {
            return;
        }
        if (asset.type().equals("model")) {
            model(asset, null, pose, out);
        } else if (asset.type().equals("prefab")) {
            prefab(json(index.assets().resolve(asset.path())), pose, out, depth);
        } else if (asset.type().equals("map")) {
            map(json(index.assets().resolve(asset.path())), out, depth);
        }
    }

    private void model(AssetInfo asset, String node, Matrix4 pose, List<ThumbnailPainter.Piece> out)
            throws IOException {
        if (asset == null || asset.isMissing() || !asset.type().equals("model")) {
            return;
        }
        GltfFile model = GltfFile.read(index.assets().resolve(asset.path()));
        for (GltfFile.Part part : model.parts) {
            if (node == null || node.equals(part.node())) {
                out.add(new ThumbnailPainter.Piece(part, pose, part.image() < 0 ? null
                        : texture(model.images.get(part.image()))));
            }
        }
    }

    /** A prefab or a child of one: its model, then its children. */
    private void prefab(JsonValue json, Matrix4 above, List<ThumbnailPainter.Piece> out, int depth)
            throws IOException {
        JsonValue components = json.get("components");
        JsonValue transform = components == null ? null : components.get("Transform");
        Matrix4 pose = new Matrix4(above).mul(pose(json));
        if (transform != null && transform.isObject()) {
            pose.mul(pose(transform));
        }
        JsonValue model = components == null ? null : components.get("Model");
        if (model != null && model.isObject()) {
            model(index.get(model.getString("asset", "")), model.getString("node", null), pose, out);
        }
        if (json.has("prefab")) {
            pieces(index.get(json.getString("prefab")), pose, out, depth + 1);
        }
        JsonValue children = json.get("children");
        for (JsonValue c = children == null ? null : children.child; c != null; c = c.next) {
            prefab(c, pose, out, depth + 1);
        }
    }

    private void map(JsonValue json, List<ThumbnailPainter.Piece> out, int depth) throws IOException {
        model(index.get(json.getString("base", "")), null, new Matrix4(), out);
        JsonValue objects = json.get("objects");
        Map<String, JsonValue> byName = new HashMap<>();
        for (JsonValue o = objects == null ? null : objects.child; o != null; o = o.next) {
            byName.put(o.getString("name", ""), o);
        }
        for (JsonValue o = objects == null ? null : objects.child; o != null; o = o.next) {
            Matrix4 pose = pose(o);
            JsonValue parent = byName.get(o.getString("parent", ""));
            for (int i = 0; parent != null && i < DEEPEST; i++) {
                pose.mulLeft(pose(parent));
                parent = byName.get(parent.getString("parent", ""));
            }
            model(index.get(o.getString("model", "")), null, pose, out);
            pieces(index.get(o.getString("prefab", "")), pose, out, depth + 1);
        }
    }

    private static Matrix4 pose(JsonValue json) {
        Vector3 position = vector(json.get("position"), 0f);
        Vector3 scale = vector(json.get("scale"), 1f);
        Vector3 r = vector(json.get("rotation"), 0f);
        return new Matrix4(position, new Quaternion().setEulerAngles(r.x, r.y, r.z), scale);
    }

    private static Vector3 vector(JsonValue v, float standard) {
        if (v != null && v.isNumber()) {
            return new Vector3(v.asFloat(), v.asFloat(), v.asFloat());
        }
        return v == null || !v.isArray() || v.size != 3 ? new Vector3(standard, standard, standard)
                : new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }

    // ---- Materials and effects ----

    /** A ball in the material's colour, with its texture. */
    private BufferedImage material(JsonValue json) throws IOException {
        JsonValue params = json.get("params");
        Color colour = new Color(Color.WHITE);
        BufferedImage texture = null;
        boolean found = false;
        for (JsonValue p = params == null ? null : params.child; p != null; p = p.next) {
            if (!p.isString()) {
                continue;
            }
            AssetInfo picture = index.get(p.asString());
            if (texture == null && picture != null && picture.type().equals("texture") && !picture.isMissing()) {
                texture = image(index.assets().resolve(picture.path()));
            } else if (p.asString().startsWith("#")
                    && (!found || p.name.toLowerCase(Locale.ROOT).contains("basecolor"))) {
                colour = colour(p.asString());
                found = true;
            }
        }
        float[] linear = {power(colour.r), power(colour.g), power(colour.b), 1f};
        GltfFile.Part ball = ball(linear);
        return ThumbnailPainter.paint(List.of(new ThumbnailPainter.Piece(ball, new Matrix4(), texture)), SIZE);
    }

    private static float power(float c) {
        return (float) Math.pow(c, 2.2);
    }

    private static GltfFile.Part ball(float[] colour) {
        int round = 32;
        int high = 16;
        float[] at = new float[(round + 1) * (high + 1) * 3];
        float[] uvs = new float[(round + 1) * (high + 1) * 2];
        int[] indices = new int[round * high * 6];
        int n = 0;
        for (int y = 0; y <= high; y++) {
            for (int x = 0; x <= round; x++) {
                int i = y * (round + 1) + x;
                float up = MathUtils.PI * y / high;
                float turn = MathUtils.PI2 * x / round;
                at[i * 3] = (float) (Math.sin(up) * Math.sin(turn));
                at[i * 3 + 1] = (float) Math.cos(up);
                at[i * 3 + 2] = (float) (Math.sin(up) * Math.cos(turn));
                uvs[i * 2] = 2f * x / round;
                uvs[i * 2 + 1] = (float) y / high;
                if (x < round && y < high) {
                    for (int k : new int[] {i, i + round + 1, i + 1, i + 1, i + round + 1, i + round + 2}) {
                        indices[n++] = k;
                    }
                }
            }
        }
        return new GltfFile.Part(at, at.clone(), uvs, null, indices, colour, -1, "");
    }

    /** Dots that go from the effect's first colour in the middle to its last one outside. */
    private static BufferedImage effect(JsonValue json) {
        JsonValue colours = json.get("colors");
        List<Color> all = new ArrayList<>();
        for (JsonValue c = colours == null ? null : colours.child; c != null; c = c.next) {
            if (c.isString()) {
                all.add(colour(c.asString()));
            }
        }
        if (all.isEmpty()) {
            all.add(new Color(Color.WHITE));
        }
        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Random random = new Random(7);   // the same picture each time
        for (int i = 0; i < 70; i++) {
            float age = 1f - i / 70f;
            double turn = random.nextDouble() * Math.PI * 2;
            double far = age * SIZE * 0.42 * (0.6 + 0.4 * random.nextDouble());
            float at = age * (all.size() - 1);
            Color c = new Color(all.get((int) at)).lerp(all.get(Math.min((int) at + 1, all.size() - 1)),
                    at - (int) at);
            float r = SIZE * (0.03f + 0.07f * (1f - age));
            g.setColor(new java.awt.Color(c.r, c.g, c.b, Math.max(0.25f, c.a) * 0.8f));
            g.fillOval((int) (SIZE / 2f + Math.cos(turn) * far - r), (int) (SIZE / 2f + Math.sin(turn) * far - r),
                    (int) (2 * r), (int) (2 * r));
        }
        g.dispose();
        return out;
    }

    private static Color colour(String hex) {
        try {
            return Color.valueOf(hex);
        } catch (RuntimeException e) {
            return new Color(Color.WHITE);
        }
    }

    // ---- Files ----

    private static JsonValue json(Path file) throws IOException {
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            if (json != null && json.isObject()) {
                return json;
            }
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is not JSON: " + e.getMessage(), e);
        }
        throw new IOException(file.getFileName() + " holds no object");
    }

    private BufferedImage texture(GltfFile.Image image) throws IOException {
        if (image.isMissing()) {
            return null;
        }
        if (image.bytes() == null) {
            return image(image.file());
        }
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(image.bytes()));
        return read == null ? null : ThumbnailPainter.smaller(read, 512);
    }

    /** Small versions: many models share a texture, and a picture of 128 pixels needs no more. */
    private BufferedImage image(Path file) throws IOException {
        BufferedImage out = textures.get(file);
        if (out == null) {
            BufferedImage read = ImageIO.read(file.toFile());
            if (read == null) {
                throw new IOException(file.getFileName() + " is no picture");
            }
            out = ThumbnailPainter.smaller(read, 512);
            textures.put(file, out);
        }
        return out;
    }
}
