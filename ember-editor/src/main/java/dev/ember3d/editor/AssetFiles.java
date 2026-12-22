package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.tools.assets.ManifestTool;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Renames and deletes a game's assets with everything that names them (F3-106). Reads the files anew each time, so
 * what was saved a moment ago counts.
 */
final class AssetFiles {

    private static final List<String> ENDINGS = List.of(".map.json", ".env.json", ".effect.json", ".trail.json",
            ".material.json",
            ".shader.json", ".clips.json", ".asm.json", ".ink.json");
    private static final String MANIFEST = "manifest.json";

    private AssetFiles() {
    }

    /**
     * A rename that can be done and undone as one step.
     *
     * @param texts files with other content, by path: before and after
     * @param moves files that get another name: from, to
     * @param byHand uses that a rename cannot change: code and models
     */
    record Rename(Path assets, String oldId, String newId, Map<String, String[]> texts, Map<String, String> moves,
            List<AssetIndex.Use> byHand) {

        /** @throws IOException when a file cannot be written; then all are as they were */
        void apply() throws IOException {
            run(true);
        }

        /** @throws IOException when a file has changed since, or cannot be written; then all are as they were */
        void undo() throws IOException {
            run(false);
        }

        private void run(boolean forward) throws IOException {
            for (var text : texts.entrySet()) {
                String expected = text.getValue()[forward ? 0 : 1];
                String path = forward ? text.getKey() : moves.getOrDefault(text.getKey(), text.getKey());
                if (!Files.isRegularFile(assets.resolve(path))
                        || !expected.equals(Files.readString(assets.resolve(path)))) {
                    throw new IOException(path + " has changed since");
                }
            }
            List<Undo> done = new ArrayList<>();
            try {
                if (forward) {
                    write(done, 1);
                    move(done, true);
                } else {
                    move(done, false);
                    write(done, 0);
                }
            } catch (IOException e) {
                for (int i = done.size() - 1; i >= 0; i--) {
                    done.get(i).run();
                }
                throw e;
            }
        }

        private void write(List<Undo> done, int which) throws IOException {
            for (var text : texts.entrySet()) {
                Path file = assets.resolve(text.getKey());
                replace(file, text.getValue()[which]);
                done.add(() -> replace(file, text.getValue()[1 - which]));
            }
        }

        private void move(List<Undo> done, boolean forward) throws IOException {
            for (var move : moves.entrySet()) {
                Path from = assets.resolve(forward ? move.getKey() : move.getValue());
                Path to = assets.resolve(forward ? move.getValue() : move.getKey());
                Files.move(from, to);
                done.add(() -> Files.move(to, from));
            }
        }

        /** The files whose content changes, by their old names. */
        List<String> changedFiles() {
            return List.copyOf(texts.keySet());
        }
    }

    private interface Undo {
        void run() throws IOException;
    }

    /**
     * Prepares a rename; nothing is written yet.
     *
     * @param name the new name, without folder and ending
     * @throws IOException with the reason when it cannot be done
     */
    static Rename rename(AssetIndex index, String id, String name) throws IOException {
        AssetInfo info = index.get(id);
        if (info == null || info.isMissing()) {
            throw new IOException(id + " has no file");
        }
        if (!name.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]*")) {
            throw new IOException("A name may have letters, digits, _ - and dots");
        }
        if (info.type().equals("skin") || info.type().equals("atlas")) {
            throw new IOException("Files of the type " + info.type() + " belong together with others of the same name");
        }
        Path assets = index.assets();
        String oldName = stem(info.path());
        String folder = info.folder().isEmpty() ? "" : info.folder() + "/";
        String path = folder + name + info.path().substring(folder.length() + oldName.length());
        String newId = newId(assets, id, oldName, name, path);
        if (newId.equals(id)) {
            throw new IOException("That is its name already");
        }
        if (index.get(newId) != null) {
            throw new IOException("There is a " + newId + " already");
        }
        if (Files.exists(assets.resolve(path))) {
            throw new IOException(path + " is there already");
        }
        Map<String, String> moves = new LinkedHashMap<>();
        moves.put(info.path(), path);
        Map<String, String[]> texts = new LinkedHashMap<>();
        if (info.path().endsWith(".gltf")) {
            String bin = folder + oldName + ".bin";
            String text = Files.readString(assets.resolve(info.path()));
            String changed = text.replace("\"" + oldName + ".bin\"", "\"" + name + ".bin\"");
            if (!changed.equals(text) && Files.exists(assets.resolve(bin))) {
                if (Files.exists(assets.resolve(folder + name + ".bin"))) {
                    throw new IOException(folder + name + ".bin is there already");
                }
                moves.put(bin, folder + name + ".bin");
                texts.put(info.path(), new String[] {text, changed});
            }
        }
        List<AssetIndex.Use> byHand = new ArrayList<>();
        for (AssetIndex.Use use : index.usesOf(id)) {
            if (use.kind() != AssetIndex.Kind.DATA) {
                byHand.add(use);
            } else if (!texts.containsKey(use.file())) {
                String text = Files.readString(assets.resolve(use.file()));
                texts.put(use.file(), new String[] {text, replaced(index, text, id, newId)});
            }
        }
        String manifest = Files.readString(assets.resolve(MANIFEST));
        texts.put(MANIFEST, new String[] {manifest, inManifest(manifest, id, newId, info.path(), path)});
        return new Rename(assets, id, newId, texts, moves, List.copyOf(byHand));
    }

    /** The ID changes as the name does, so that it stays what the asset tool would give the file. */
    private static String newId(Path assets, String id, String oldName, String name, String path) throws IOException {
        for (String[] names : new String[][] {{oldName, name},
            {ManifestTool.nameInId(oldName), ManifestTool.nameInId(name)}}) {
            if (id.endsWith(names[0]) && !names[1].isEmpty()) {
                return id.substring(0, id.length() - names[0].length()) + names[1];
            }
        }
        String made = ManifestTool.idFor(assets, path);
        if (made == null) {
            throw new IOException("The asset tool has no ID for " + path);
        }
        return made;
    }

    private static String replaced(AssetIndex index, String text, String id, String newId) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (AssetIndex.Quoted q : AssetIndex.quoted(text)) {
            if (q.text().equals(id) && index.names(q)) {
                out.append(text, from, q.start() + 1).append(newId);
                from = q.start() + 1 + id.length();
            }
        }
        return out.append(text, from, text.length()).toString();
    }

    /** Changes the ID and the path of one entry, and nothing else of the file. */
    private static String inManifest(String text, String id, String newId, String path, String newPath) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (AssetIndex.Quoted q : AssetIndex.quoted(text)) {
            String with = "id".equals(q.key()) && q.text().equals(id) ? newId
                    : "path".equals(q.key()) && q.text().equals(path) ? newPath : null;
            if (with != null) {
                out.append(text, from, q.start() + 1).append(with);
                from = q.start() + 1 + q.text().length();
            }
        }
        return out.append(text, from, text.length()).toString();
    }

    /** A file's name without its folder and ending. */
    static String stem(String path) {
        String file = path.substring(path.lastIndexOf('/') + 1);
        for (String ending : ENDINGS) {
            if (file.endsWith(ending)) {
                return file.substring(0, file.length() - ending.length());
            }
        }
        int dot = file.lastIndexOf('.');
        return dot <= 0 ? file : file.substring(0, dot);
    }

    /**
     * Moves an asset's files to the recycle bin and takes it out of the manifest.
     *
     * @param trash moves one file there; false when it cannot
     * @throws IOException with the reason; the manifest is as it was then
     */
    static void delete(AssetIndex index, String id, Predicate<Path> trash) throws IOException {
        AssetInfo info = index.get(id);
        if (info == null) {
            throw new IOException("There is no " + id);
        }
        Path assets = index.assets();
        List<Path> files = new ArrayList<>();
        files.add(assets.resolve(info.path()));
        if (info.path().endsWith(".gltf") && !info.isMissing()) {
            Path bin = files.get(0).resolveSibling(stem(info.path()) + ".bin");
            if (Files.isRegularFile(bin) && Files.readString(files.get(0)).contains("\"" + bin.getFileName() + "\"")) {
                files.add(bin);
            }
        }
        for (Path file : files) {
            if (Files.exists(file) && !trash.test(file)) {
                throw new IOException(file.getFileName() + " cannot be moved to the recycle bin");
            }
        }
        Path manifest = assets.resolve(MANIFEST);
        replace(manifest, without(Files.readString(manifest), id));
    }

    /** The manifest without one entry; the lines of the others stay as they are. */
    static String without(String manifest, String id) {
        JsonValue entries = new JsonReader().parse(manifest).get("assets");
        int start = -1;
        for (AssetIndex.Quoted q : AssetIndex.quoted(manifest)) {
            if ("id".equals(q.key()) && q.text().equals(id)) {
                start = manifest.lastIndexOf('{', q.start());
            }
        }
        if (start < 0 || entries == null) {
            return manifest;
        }
        int end = start;
        int depth = 0;
        boolean inText = false;
        do {
            char c = manifest.charAt(end++);
            if (c == '"') {
                inText = !inText;
            } else if (!inText) {
                depth += c == '{' ? 1 : c == '}' ? -1 : 0;
            }
        } while (depth > 0);
        int after = end;
        while (after < manifest.length() && Character.isWhitespace(manifest.charAt(after))) {
            after++;
        }
        int before = start;
        while (before > 0 && Character.isWhitespace(manifest.charAt(before - 1))) {
            before--;
        }
        if (manifest.charAt(after) == ',') {
            return manifest.substring(0, before) + manifest.substring(after + 1);
        }
        return manifest.substring(0, before > 0 && manifest.charAt(before - 1) == ',' ? before - 1 : before)
                + manifest.substring(end);
    }

    /** Moves a file to the system's recycle bin. */
    static boolean toRecycleBin(Path file) {
        return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                && Desktop.getDesktop().moveToTrash(file.toFile());
    }

    private static void replace(Path file, String text) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.writeString(part, text, StandardCharsets.UTF_8);
        try {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }
}
