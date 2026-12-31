package dev.ember3d.tools.assets;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Command line for the asset tools (F3-007; Ember2D F-028): {@code manifest --assets=<dir> [--prune=true]} and
 * {@code bake --assets=<dir>} (F3-099), {@code import --assets=<dir> --from=<file or folder>} (F3-106) {@code textures
 * --assets=<dir>} and {@code surfaces --assets=<dir> [--only=<names>]} (F3-160) and {@code detail --assets=<dir> --model=<id>} (F3-159).
 * Ember2D's {@code clips} command (2D sprite clips) is not ported.
 */
public final class AssetTools {

    private AssetTools() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: manifest --assets=<dir> [--prune=true], bake or land --assets=<dir>, or import ...");
            System.exit(1);
        }
        Map<String, String> o = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            int eq = args[i].indexOf('=');
            if (args[i].startsWith("--") && eq > 2) {
                o.put(args[i].substring(2, eq), args[i].substring(eq + 1));
            }
        }
        Path assets = Path.of(o.getOrDefault("assets", ""));
        try {
            if (args[0].equals("manifest")) {
                ManifestTool.Result r = ManifestTool.update(assets, Boolean.parseBoolean(o.get("prune")));
                r.added().forEach(a -> System.out.println("added    " + a));
                r.removed().forEach(a -> System.out.println("removed  " + a));
                r.missing().forEach(a -> System.out.println("missing  " + a + "  (run with -Pprune=true to remove)"));
                r.waiting().forEach(a -> System.out.println("waiting for Phase 1  " + a));
                System.out.println(r.written() ? "manifest.json updated" : "manifest.json is up to date");
            } else if (args[0].equals("bake")) {
                NavBake.bake(assets).forEach(b -> System.out.println("baked    " + b));
            } else if (args[0].equals("land")) {
                List<String> written = LandBake.bake(assets);
                written.forEach(b -> System.out.println("baked    " + b));
                System.out.println(written.isEmpty() ? "every far view is up to date" : written.size() + " written");
            } else if (args[0].equals("import")) {
                importFiles(assets, o);
            } else if (args[0].equals("textures")) {
                List<String> packed = TexturePacker.packAll(assets);
                packed.forEach(p -> System.out.println("packed   " + p));
                System.out.println(packed.isEmpty() ? "every picture of a surface is packed" : packed.size()
                        + " pictures packed");
            } else if (args[0].equals("surfaces")) {
                String only = o.getOrDefault("only", "");
                SurfaceMaker.make(assets, only.isBlank() ? List.of() : List.of(only.split("[, ]+")), o.get("blender"))
                        .forEach(a -> System.out.println("added    " + a));
                System.out.println("made " + (only.isBlank() ? "all surfaces and skies" : only));
            } else if (args[0].equals("corners")) {
                CornerBaker.bakeAll(assets, o.getOrDefault("model", "")).forEach(System.out::println);
            } else if (args[0].equals("detail")) {
                if (o.getOrDefault("model", "").isBlank()) {
                    throw new IOException("detail needs --model=<ID of a model in the manifest>");
                }
                DetailMaker.make(assets, o.get("model"),
                        Float.parseFloat(o.getOrDefault("middle", String.valueOf(DetailMaker.MIDDLE))),
                        Float.parseFloat(o.getOrDefault("far", String.valueOf(DetailMaker.FAR))),
                        Boolean.parseBoolean(o.get("replace")), o.get("blender"))
                        .forEach(l -> System.out.println("made     " + l.line()));
            } else {
                throw new IOException("Unknown command " + args[0] + " (manifest, bake, land, import, textures, surfaces,"
                        + " detail, corners)");
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    /** {@code --from=<file or folder>}, and optionally {@code --into, --scale, --base, --replace, --colliders,
     * --corners}. */
    private static void importFiles(Path assets, Map<String, String> o) throws IOException {
        if (o.getOrDefault("from", "").isBlank()) {
            throw new IOException("import needs --from=<file or folder>");
        }
        Importer.Settings settings = new Importer.Settings(assets, o.get("into"),
                Float.parseFloat(o.getOrDefault("scale", "1")), Boolean.parseBoolean(o.get("base")),
                Boolean.parseBoolean(o.get("replace")), false, Boolean.parseBoolean(o.get("colliders")),
                Boolean.parseBoolean(o.get("corners")), o.get("blender"));
        Importer.Result result = new Importer(settings, line -> { }, () -> false).run(List.of(Path.of(o.get("from"))));
        for (Importer.Item item : result.items()) {
            System.out.println(item.ok() ? "imported " + item.id() + (item.report() == null ? ""
                    : "  " + item.report().line()) : "FAILED   " + item.source() + ": " + item.problem());
            item.notes().forEach(n -> System.out.println("         " + n));
            if (item.report() != null) {
                item.report().warnings().forEach(w -> System.out.println("         warning: " + w));
            }
        }
        result.prefabs().forEach(p -> System.out.println("prefab   " + p));
        System.out.println(result.items().size() - result.failed() + " imported, " + result.failed() + " failed");
        if (result.items().isEmpty()) {
            throw new IOException("There is nothing to import in " + o.get("from"));
        }
    }
}
