package dev.ember3d.tools.assets;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Command line for the asset tools (F3-007; Ember2D F-028): {@code manifest --assets=<dir> [--prune=true]} and
 * {@code bake --assets=<dir>} (F3-099). Ember2D's {@code clips} command (2D sprite clips) is not ported.
 */
public final class AssetTools {

    private AssetTools() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: manifest --assets=<dir> [--prune=true], or bake --assets=<dir>");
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
            } else {
                throw new IOException("Unknown command " + args[0] + " (manifest, bake)");
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }
}
