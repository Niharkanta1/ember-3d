package dev.ember3d.tools.assets;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Pictures that belong to one surface (F3-160), found by the ends of their names, which differ from one library to the
 * next: {@code brick_basecolor.png}, {@code Bricks075_1K-JPG_Color.jpg}, {@code brick_nor_dx.png}.
 */
final class TextureSet {

    static final int LARGEST = 4096;

    /** What a file may be for; three of them are packed into one picture. */
    enum Part {
        COLOR("color", "colour", "basecolor", "base_color", "albedo", "diffuse", "diff", "col"),
        NORMAL("normalgl", "normal_gl", "nor_gl", "normal_opengl", "normal", "nrm", "nor"),
        NORMAL_DX("normaldx", "normal_dx", "nor_dx", "normal_directx"),
        ORM("orm", "arm", "occlusionroughnessmetallic"),
        OCCLUSION("ao", "ambientocclusion", "ambient_occlusion", "occlusion"),
        ROUGHNESS("roughness", "rough"),
        METAL("metalness", "metallic", "metal"),
        MASK("mask");

        final List<String> ends;

        Part(String... ends) {
            this.ends = List.of(ends);
        }
    }

    final String name;
    final Map<Part, Path> files = new EnumMap<>(Part.class);
    /** What the user should know: what was turned, what is missing. */
    final List<String> notes = new ArrayList<>();

    private TextureSet(String name) {
        this.name = name;
    }

    /** The sets among these files, in order; a file that belongs to none is in none. A set has at least two files. */
    static List<TextureSet> find(List<Path> pictures) {
        Map<String, TextureSet> sets = new LinkedHashMap<>();
        for (Path file : pictures) {
            String stem = stem(file);
            String low = stem.toLowerCase(Locale.ROOT);
            Part best = null;
            String end = "";
            for (Part part : Part.values()) {
                for (String each : part.ends) {
                    if (each.length() > end.length() && low.length() > each.length() + 1 && low.endsWith(each)
                            && "_- .".indexOf(low.charAt(low.length() - each.length() - 1)) >= 0) {
                        best = part;
                        end = each;
                    }
                }
            }
            if (best == null) {
                continue;
            }
            String name = stem.substring(0, stem.length() - end.length() - 1);
            Path folder = file.toAbsolutePath().getParent();
            sets.computeIfAbsent(folder + "|" + name.toLowerCase(Locale.ROOT), k -> new TextureSet(
                    name.replaceAll("[^A-Za-z0-9_-]+", "_"))).files.putIfAbsent(best, file);
        }
        return sets.values().stream().filter(s -> s.files.size() > 1).toList();
    }

    private static String stem(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.lastIndexOf('.'));
    }

    /** What the pictures are, checked, and read. */
    record Pictures(BufferedImage color, BufferedImage normal, BufferedImage orm, BufferedImage mask) {
    }

    /** @throws IOException naming the file and what to do about it */
    Pictures read() throws IOException {
        if (!files.containsKey(Part.COLOR)) {
            throw new IOException("there is no picture for the colour; name it " + name + "_Color.png");
        }
        BufferedImage color = picture(Part.COLOR);
        BufferedImage normal = picture(Part.NORMAL);
        if (normal == null && files.containsKey(Part.NORMAL_DX)) {
            normal = turned(picture(Part.NORMAL_DX));
            notes.add(files.get(Part.NORMAL_DX).getFileName() + " is for DirectX; its green was turned round");
        } else if (normal == null) {
            notes.add("no normal picture, so it is flat; add " + name + "_NormalGL.png and import again");
        }
        BufferedImage orm = picture(Part.ORM);
        if (orm == null && (files.containsKey(Part.ROUGHNESS) || files.containsKey(Part.METAL)
                || files.containsKey(Part.OCCLUSION))) {
            orm = packed(picture(Part.OCCLUSION), picture(Part.ROUGHNESS), picture(Part.METAL));
            notes.add("occlusion, roughness and metal were put into one picture");
        } else if (orm == null) {
            notes.add("no picture for occlusion, roughness and metal, so it is rough and no metal; add " + name
                    + "_ORM.png and import again");
        }
        return new Pictures(color, normal, orm, picture(Part.MASK));
    }

    private BufferedImage picture(Part part) throws IOException {
        Path file = files.get(part);
        if (file == null) {
            return null;
        }
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException(file.getFileName() + " is no picture that can be read; save it as PNG or JPG");
        }
        int w = image.getWidth();
        int h = image.getHeight();
        if (Integer.bitCount(w) != 1 || Integer.bitCount(h) != 1) {
            throw new IOException(file.getFileName() + " has " + w + " x " + h + " points; make it "
                    + nearest(w) + " x " + nearest(h) + ", as each side must be a power of two");
        }
        if (w > LARGEST || h > LARGEST) {
            throw new IOException(file.getFileName() + " has " + w + " x " + h + " points; make it at most "
                    + LARGEST + " x " + LARGEST);
        }
        return image;
    }

    private static int nearest(int size) {
        int below = Math.min(LARGEST, Integer.highestOneBit(size));
        return below < LARGEST && size - below > below / 2 ? below * 2 : below;
    }

    static BufferedImage turned(BufferedImage in) {
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                int c = in.getRGB(x, y);
                out.setRGB(x, y, c & 0xff00ff | 255 - (c >> 8 & 255) << 8);
            }
        }
        return out;
    }

    private BufferedImage packed(BufferedImage occlusion, BufferedImage roughness, BufferedImage metal)
            throws IOException {
        BufferedImage first = roughness != null ? roughness : occlusion != null ? occlusion : metal;
        BufferedImage out = new BufferedImage(first.getWidth(), first.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (BufferedImage each : new BufferedImage[] {occlusion, roughness, metal}) {
            if (each != null && (each.getWidth() != first.getWidth() || each.getHeight() != first.getHeight())) {
                throw new IOException("the pictures for occlusion, roughness and metal have different sizes; make them"
                        + " the same");
            }
        }
        for (int y = 0; y < out.getHeight(); y++) {
            for (int x = 0; x < out.getWidth(); x++) {
                out.setRGB(x, y, first(occlusion, x, y, 255) << 16 | first(roughness, x, y, 255) << 8
                        | first(metal, x, y, 0));
            }
        }
        return out;
    }

    private static int first(BufferedImage image, int x, int y, int without) {
        return image == null ? without : Math.min(255, image.getRaster().getSample(x, y, 0)
                >> Math.max(0, image.getRaster().getSampleModel().getSampleSize(0) - 8));
    }
}
