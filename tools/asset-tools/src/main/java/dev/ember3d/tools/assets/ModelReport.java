package dev.ember3d.tools.assets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * What a model is, measured from its file (F3-106).
 *
 * @param size width, height and depth in metres
 * @param base how high its lowest point is above its origin, in metres
 * @param texture the longest side of its largest picture, in pixels; 0 without one
 * @param missing the pictures that it names and that are not there
 * @param warnings what will look wrong or be slow on a phone, in words for the user
 */
public record ModelReport(float[] size, float base, int triangles, List<String> materials, int bones,
        List<String> clips, int texture, List<String> missing, List<String> warnings) {

    /** The most bones the engine draws (spike S3-07); a model with more cannot be shown. */
    public static final int MOST_BONES = 48;
    /** Above these a model is dear on a phone: for one that is seen once, not for many. */
    static final int MANY_TRIANGLES = 20_000;
    static final int MANY_MATERIALS = 4;
    static final int LARGE_TEXTURE = 2048;
    static final float LARGE = 100f;
    static final float SMALL = 0.02f;

    /** @param missing pictures that are known to be missing already */
    public static ModelReport of(Path gltf, List<String> missing) throws IOException {
        GltfFile model = GltfFile.read(gltf);
        float[] b = model.bounds();
        float[] size = b == null ? new float[3] : new float[] {b[3] - b[0], b[4] - b[1], b[5] - b[2]};
        List<String> gone = new ArrayList<>(missing);
        int texture = 0;
        for (GltfFile.Image image : model.images) {
            if (image.isMissing()) {
                gone.add(image.file().getFileName().toString());
            } else {
                texture = Math.max(texture, longestSide(image));
            }
        }
        int triangles = model.triangles();
        List<String> warnings = new ArrayList<>();
        if (triangles == 0) {
            warnings.add("it has no triangles");
        }
        float largest = Math.max(size[0], Math.max(size[1], size[2]));
        if (largest > LARGE) {
            warnings.add(String.format(Locale.ROOT, "it is %.0f m large; a file in centimetres needs the scale 0.01",
                    largest));
        } else if (triangles > 0 && largest < SMALL) {
            warnings.add(String.format(Locale.ROOT, "it is only %.1f cm large; try the scale 100", largest * 100f));
        }
        if (model.bones > MOST_BONES) {
            warnings.add(model.bones + " bones; the engine draws at most " + MOST_BONES);
        }
        if (triangles > MANY_TRIANGLES) {
            warnings.add(triangles + " triangles are many for a phone (over " + MANY_TRIANGLES + ")");
        }
        if (model.materials.size() > MANY_MATERIALS) {
            warnings.add(model.materials.size() + " materials: each is a draw call of its own");
        }
        if (texture > LARGE_TEXTURE) {
            warnings.add("a texture of " + texture + " pixels is large for a phone (over " + LARGE_TEXTURE + ")");
        }
        gone.forEach(name -> warnings.add("the texture " + name + " is missing"));
        return new ModelReport(size, b == null ? 0f : b[1], triangles, List.copyOf(model.materials), model.bones,
                List.copyOf(model.clips), texture, List.copyOf(gone), List.copyOf(warnings));
    }

    private static int longestSide(GltfFile.Image image) throws IOException {
        try (InputStream raw = image.bytes() == null ? Files.newInputStream(image.file())
                : new ByteArrayInputStream(image.bytes());
                ImageInputStream in = ImageIO.createImageInputStream(raw)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return 0;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return Math.max(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    /** One line: {@code 1.0 x 3.0 x 0.1 m, 12 triangles, 1 material}. */
    public String line() {
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%.2f x %.2f x %.2f m, %d triangles, %d %s",
                size[0], size[1], size[2], triangles, materials.size(),
                materials.size() == 1 ? "material" : "materials"));
        if (bones > 0) {
            out.append(", ").append(bones).append(" bones");
        }
        if (!clips.isEmpty()) {
            out.append(", ").append(clips.size()).append(clips.size() == 1 ? " clip" : " clips");
        }
        return out.toString();
    }
}
