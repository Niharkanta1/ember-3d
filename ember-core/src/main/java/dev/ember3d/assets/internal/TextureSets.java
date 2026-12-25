package dev.ember3d.assets.internal;

/**
 * The pictures that make a surface (F3-160), known by the ends of their names as the importer writes them:
 * {@code brick_Color.png}, {@code brick_NormalGL.png}, {@code brick_ORM.png} (occlusion, roughness and metal in red, green
 * and blue, as in glTF) and {@code scratches_Mask.png}.
 */
public final class TextureSets {

    /** What a picture is for. */
    public enum Use {
        COLOR("_Color"), NORMAL("_NormalGL"), ORM("_ORM"), MASK("_Mask");

        /** The end of the name, before the extension. */
        public final String end;

        Use(String end) {
            this.end = end;
        }
    }

    private TextureSets() {
    }

    /** What the picture at a path is for; null when its name does not say so. */
    public static Use use(String path) {
        int dot = path.lastIndexOf('.');
        String ext = dot < 0 ? "" : path.substring(dot + 1);
        if (!ext.equals("png") && !ext.equals("jpg") && !ext.equals("jpeg")) {
            return null;
        }
        for (Use use : Use.values()) {
            if (path.startsWith(use.end, dot - use.end.length())) {
                return use;
            }
        }
        return null;
    }
}
