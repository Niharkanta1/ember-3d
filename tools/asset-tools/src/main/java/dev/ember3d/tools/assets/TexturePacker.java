package dev.ember3d.tools.assets;

import dev.ember3d.assets.internal.KtxFile;
import dev.ember3d.assets.internal.TextureSets;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Writes the pictures of surfaces as the graphics card keeps them (F3-160): beside {@code brick_Color.png} a {@code
 * brick_Color.ktx} with all smaller copies. The picture stays the source; one that has not changed is left out.
 */
public final class TexturePacker {

    /** From this size on, occlusion, roughness and metal are kept at half the size: a set of 2048 takes 12 MB. */
    private static final int HALF_ORM_FROM = 2048;

    private TexturePacker() {
    }

    /** Packs every picture of a surface in a game's assets that has no KTX file of its present state. */
    public static List<String> packAll(Path assets) throws IOException {
        List<Path> pictures;
        try (Stream<Path> files = Files.walk(assets)) {
            pictures = files.filter(f -> TextureSets.use(f.getFileName().toString()) != null).sorted().toList();
        }
        List<String> out = new ArrayList<>();
        for (Path picture : pictures) {
            if (!isPacked(picture)) {
                pack(picture);
                out.add(assets.relativize(beside(picture)).toString().replace('\\', '/'));
            }
        }
        return out;
    }

    static Path beside(Path picture) {
        return picture.resolveSibling(KtxFile.beside(picture.getFileName().toString()));
    }

    private static boolean isPacked(Path picture) throws IOException {
        Path file = beside(picture);
        if (!Files.exists(file) || Files.getLastModifiedTime(file).compareTo(Files.getLastModifiedTime(picture)) < 0) {
            return false;
        }
        try {
            return KtxFile.read(Files.readAllBytes(file)).source == Files.size(picture);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Writes the KTX file of a picture of a surface. */
    public static void pack(Path picture) throws IOException {
        BufferedImage image = ImageIO.read(picture.toFile());
        if (image == null) {
            throw new IOException(picture + " is no picture that can be read");
        }
        TextureSets.Use use = TextureSets.use(picture.getFileName().toString());
        Files.write(beside(picture), pack(image, use, Files.size(picture)).write());
    }

    static KtxFile pack(BufferedImage image, TextureSets.Use use, long source) {
        int width = image.getWidth();
        int height = image.getHeight();
        float[] points = points(image);
        if (use == TextureSets.Use.ORM && Math.max(width, height) >= HALF_ORM_FROM) {
            points = half(points, width, height, use);
            width /= 2;
            height /= 2;
        }
        boolean normal = use == TextureSets.Use.NORMAL;
        List<byte[]> levels = new ArrayList<>();
        int w = width;
        int h = height;
        while (true) {
            levels.add(blocks(points, w, h, normal));
            if (w == 1 && h == 1) {
                break;
            }
            points = half(points, w, h, use);
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        return new KtxFile(normal ? KtxFile.BC5 : KtxFile.BC7, width, height, source, levels);
    }

    private static float[] points(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
        java.awt.image.Raster raster = image.getRaster();
        boolean grey = raster.getNumBands() <= 2 && raster.getSampleModel().getSampleSize(0) == 8
                && !(image.getColorModel() instanceof java.awt.image.IndexColorModel);
        float[] out = new float[argb.length * 4];
        for (int i = 0; i < argb.length; i++) {
            // Java would brighten a grey picture; the engine reads the numbers of the file
            int g = grey ? raster.getSample(i % width, i / width, 0) : -1;
            out[i * 4] = grey ? g : argb[i] >> 16 & 255;
            out[i * 4 + 1] = grey ? g : argb[i] >> 8 & 255;
            out[i * 4 + 2] = grey ? g : argb[i] & 255;
            out[i * 4 + 3] = argb[i] >>> 24;
        }
        return out;
    }

    /** Half as wide and high: colours are mixed as light is, and normals keep their length. */
    static float[] half(float[] in, int width, int height, TextureSets.Use use) {
        int w = Math.max(1, width / 2);
        int h = Math.max(1, height / 2);
        float[] out = new float[w * h * 4];
        IntStream.range(0, h).parallel().forEach(y -> {
            for (int x = 0; x < w; x++) {
                int o = (y * w + x) * 4;
                for (int s = 0; s < 4; s++) {
                    int sx = Math.min(width - 1, x * 2 + (s & 1));
                    int sy = Math.min(height - 1, y * 2 + (s >> 1));
                    int i = (sy * width + sx) * 4;
                    for (int c = 0; c < 4; c++) {
                        boolean light = use == TextureSets.Use.COLOR && c < 3;
                        out[o + c] += (light ? (float) Math.pow(in[i + c] / 255f, 2.2) : in[i + c]) / 4f;
                    }
                }
                if (use == TextureSets.Use.COLOR) {
                    for (int c = 0; c < 3; c++) {
                        out[o + c] = (float) Math.pow(out[o + c], 1 / 2.2) * 255f;
                    }
                } else if (use == TextureSets.Use.NORMAL) {
                    float nx = out[o] / 127.5f - 1f;
                    float ny = out[o + 1] / 127.5f - 1f;
                    float nz = out[o + 2] / 127.5f - 1f;
                    float length = Math.max(1e-6f, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
                    out[o] = (nx / length + 1f) * 127.5f;
                    out[o + 1] = (ny / length + 1f) * 127.5f;
                    out[o + 2] = (nz / length + 1f) * 127.5f;
                }
            }
        });
        return out;
    }

    private static byte[] blocks(float[] points, int width, int height, boolean normal) {
        int across = (width + 3) / 4;
        int down = (height + 3) / 4;
        byte[] out = new byte[across * down * 16];
        IntStream.range(0, down).parallel().forEach(by -> {
            float[] block = new float[64];
            for (int bx = 0; bx < across; bx++) {
                for (int i = 0; i < 16; i++) {
                    int x = Math.min(width - 1, bx * 4 + (i & 3));
                    int y = Math.min(height - 1, by * 4 + (i >> 2));
                    System.arraycopy(points, (y * width + x) * 4, block, i * 4, 4);
                }
                if (normal) {
                    TextureBlocks.bc5(block, out, (by * across + bx) * 16);
                } else {
                    TextureBlocks.bc7(block, out, (by * across + bx) * 16);
                }
            }
        });
        return out;
    }
}
