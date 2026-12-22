package dev.ember3d.tools.assets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The {@code MaterialList*.txt} of an asset pack, which say what texture each material of each model has (F3-106):
 * needed because the models themselves name files on their maker's disk.
 */
final class MaterialLists {

    private static final Pattern SLOT = Pattern.compile("Slot: (.+) \\((.+)\\)");

    private MaterialLists() {
    }

    static boolean isList(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.startsWith("materiallist") && name.endsWith(".txt");
    }

    /** Model or mesh, to material, to texture: all in lower case, the models without {@code SM_} or {@code SK_}. */
    static Map<String, Map<String, String>> read(List<Path> files) throws IOException {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (Path file : files) {
            String prefab = "";
            String mesh = "";
            for (String line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\R")) {
                String t = line.trim();
                Matcher slot = SLOT.matcher(t);
                if (t.startsWith("Prefab Name: ")) {
                    prefab = key(t.substring("Prefab Name: ".length()));
                    mesh = "";
                } else if (t.startsWith("Mesh Name: ")) {
                    mesh = key(t.substring("Mesh Name: ".length()));
                } else if (slot.matches() && !slot.group(2).contains(" ")) {   // else "Uses custom shader"
                    for (String model : new String[] {prefab, mesh}) {
                        if (!model.isEmpty()) {
                            out.computeIfAbsent(model, m -> new LinkedHashMap<>())
                                    .putIfAbsent(slot.group(1).toLowerCase(Locale.ROOT), slot.group(2));
                        }
                    }
                }
            }
        }
        return out;
    }

    static String key(String model) {
        return model.trim().toLowerCase(Locale.ROOT).replaceFirst("^s[mk]_", "");
    }
}
