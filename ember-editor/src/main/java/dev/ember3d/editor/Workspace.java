package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.devtools.internal.PanelFlags;
import dev.ember3d.devtools.internal.editor.CollideSettings;
import dev.ember3d.devtools.internal.editor.GreyboxSettings;
import dev.ember3d.devtools.internal.editor.ObjectMarks;
import dev.ember3d.devtools.internal.editor.OpenList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * How the user left the editor (F3-118), for all projects: which panels are open, the size of the text and the window,
 * and for each project the files that were open.
 */
final class Workspace {

    static final int LEAST_SCALE = 80;
    static final int MOST_SCALE = 200;

    /** The files that were open in a project. @param active the one that was shown, or null */
    record OpenIds(List<String> ids, String active) {
        static final OpenIds NONE = new OpenIds(List.of(), null);
    }

    private final Path file;
    private final Path filesFile;
    private final Path marksFile;
    private final Path openListFile;
    private final Path devicesFile;
    final PanelFlags panels = new PanelFlags();
    final LayoutFile layout;
    final KeysFile keys;
    int scale = 100;
    /** The colours, by {@link Theme#id()} (F3-171). */
    String theme = Theme.ALL.get(0).id();
    /** Whether the panels have the system's letters; else those of ImGui. */
    boolean systemLetters = true;
    /** Whether old build files are removed when the editor closes (F3-172), and after how many days. */
    boolean cleanAtEnd = true;
    int cleanDays = 3;
    int width = 1600;
    int height = 900;
    boolean maximised;
    /** The Blender that the user chose for importing; empty looks for it (F3-106). */
    String blender = "";
    /** What code opens in (F3-168); null for the first that is found. Never read from a file of a project. */
    CodeEditor.Choice codeEditor;
    /** How large the asset browser shows thumbnails, in percent. */
    int thumbnails = 70;
    /** How things are placed by what they touch (F3-169). */
    final CollideSettings collide = new CollideSettings();
    /** What the greybox builder is set to (F3-170). */
    final GreyboxSettings greybox = new GreyboxSettings();
    private String written;

    /** @param dir the user's folder for the editor's own files */
    Workspace(Path dir) {
        file = dir.resolve("workspace.json");
        filesFile = dir.resolve("open-files.json");
        marksFile = dir.resolve("marks.json");
        openListFile = dir.resolve("open-list.json");
        devicesFile = dir.resolve("devices.json");
        layout = new LayoutFile(dir.resolve("layout.ini"));
        keys = new KeysFile(dir.resolve("keys.json"));
        JsonValue json = read(file);
        if (json != null) {
            scale(json.getInt("scale", scale));
            theme = Theme.of(json.getString("theme", theme)).id();
            systemLetters = json.getBoolean("systemLetters", true);
            cleanAtEnd = json.getBoolean("cleanAtEnd", true);
            cleanDays(json.getInt("cleanDays", cleanDays));
            width = Math.max(640, json.getInt("width", width));
            height = Math.max(400, json.getInt("height", height));
            maximised = json.getBoolean("maximised", false);
            blender = json.getString("blender", blender);
            codeEditor = CodeEditor.Choice.read(json.get("codeEditor"));
            thumbnails = Math.max(30, Math.min(100, json.getInt("thumbnails", thumbnails)));
            JsonValue touching = json.get("collide");
            if (touching != null && touching.isObject()) {
                collide.on = touching.getBoolean("on", false);
                collide.turnToWall = touching.getBoolean("turnToWall", false);
                collide.overlaps = touching.getBoolean("overlaps", false);
                collide.distance(touching.getFloat("distance", collide.distance[0]));
            }
            readGreybox(json.get("greybox"));
            JsonValue open = json.get("panels");
            for (JsonValue v = open == null ? null : open.child; v != null; v = v.next) {
                panels.of(v.name, v.asBoolean()).set(v.asBoolean());
            }
        }
        written = text();
    }

    private void readGreybox(JsonValue json) {
        if (json == null || !json.isObject()) {
            return;
        }
        JsonValue numbers = json.get("numbers");
        int i = 0;
        for (float[] each : greybox.numbers()) {
            for (int k = 0; k < each.length; k++, i++) {
                JsonValue v = numbers == null ? null : numbers.get(i);
                if (v != null && v.isNumber()) {
                    each[k] = v.asFloat();
                }
            }
        }
        greybox.sides[0] = Math.max(3, Math.min(64, json.getInt("sides", greybox.sides[0])));
        greybox.ceiling = json.getBoolean("ceiling", false);
        greybox.corners = json.getBoolean("corners", true);
        greybox.material = json.getString("material", "");
        greybox.prefab = json.getString("prefab", "");
    }

    private JsonValue greyboxText() {
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        JsonValue numbers = new JsonValue(JsonValue.ValueType.array);
        for (float[] each : greybox.numbers()) {
            for (float v : each) {
                numbers.addChild(new JsonValue(Double.parseDouble(Float.toString(v))));
            }
        }
        json.addChild("numbers", numbers);
        json.addChild("sides", new JsonValue(greybox.sides[0]));
        json.addChild("ceiling", new JsonValue(greybox.ceiling));
        json.addChild("corners", new JsonValue(greybox.corners));
        json.addChild("material", new JsonValue(greybox.material));
        json.addChild("prefab", new JsonValue(greybox.prefab));
        return json;
    }

    void scale(int percent) {
        scale = Math.max(LEAST_SCALE, Math.min(MOST_SCALE, percent));
    }

    void cleanDays(int days) {
        cleanDays = Math.max(1, Math.min(90, days));
    }

    /** Writes the settings when they have changed since the last time. */
    void saveChanges() {
        String now = text();
        if (!now.equals(written)) {
            written = now;
            SetAside.write(file, now);
        }
    }

    private String text() {
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        json.addChild("version", new JsonValue(1));
        json.addChild("scale", new JsonValue(scale));
        json.addChild("theme", new JsonValue(theme));
        json.addChild("systemLetters", new JsonValue(systemLetters));
        json.addChild("cleanAtEnd", new JsonValue(cleanAtEnd));
        json.addChild("cleanDays", new JsonValue(cleanDays));
        json.addChild("width", new JsonValue(width));
        json.addChild("height", new JsonValue(height));
        json.addChild("maximised", new JsonValue(maximised));
        json.addChild("blender", new JsonValue(blender));
        if (codeEditor != null) {
            json.addChild("codeEditor", codeEditor.toJson());
        }
        json.addChild("thumbnails", new JsonValue(thumbnails));
        JsonValue touching = new JsonValue(JsonValue.ValueType.object);
        touching.addChild("on", new JsonValue(collide.on));
        touching.addChild("turnToWall", new JsonValue(collide.turnToWall));
        touching.addChild("overlaps", new JsonValue(collide.overlaps));
        touching.addChild("distance", new JsonValue(collide.distance[0]));
        json.addChild("collide", touching);
        json.addChild("greybox", greyboxText());
        JsonValue open = new JsonValue(JsonValue.ValueType.object);
        panels.all().forEach((name, flag) -> open.addChild(name, new JsonValue(flag.get())));
        json.addChild("panels", open);
        return json.prettyPrint(JsonWriter.OutputType.json, 80);
    }

    /** The files that were open in a project when it was last shown. */
    OpenIds files(Path project) {
        JsonValue json = read(filesFile);
        JsonValue entry = json == null ? null : json.get(project.toString());
        if (entry == null || !entry.isObject() || entry.get("files") == null) {
            return OpenIds.NONE;
        }
        List<String> ids = new ArrayList<>();
        for (JsonValue v = entry.get("files").child; v != null; v = v.next) {
            ids.add(v.asString());
        }
        String active = entry.getString("active", null);
        return new OpenIds(ids, ids.contains(active) ? active : null);
    }

    /** What was hidden and locked in a map (F3-107). */
    ObjectMarks marks(Path project, String map) {
        JsonValue json = read(marksFile);
        JsonValue entry = json == null ? null : json.get(project + "|" + map);
        return entry == null || !entry.isObject() ? ObjectMarks.NONE
                : new ObjectMarks(names(entry.get("hidden")), names(entry.get("locked")));
    }

    void marks(Path project, String map, ObjectMarks marks) {
        JsonValue json = read(marksFile);
        if (json == null) {
            json = new JsonValue(JsonValue.ValueType.object);
        }
        String key = project + "|" + map;
        json.remove(key);
        if (!marks.equals(ObjectMarks.NONE)) {
            JsonValue entry = new JsonValue(JsonValue.ValueType.object);
            entry.addChild("hidden", array(marks.hidden()));
            entry.addChild("locked", array(marks.locked()));
            json.addChild(key, entry);
        }
        SetAside.write(marksFile, json.prettyPrint(JsonWriter.OutputType.json, 80));
    }

    /** The serial number of the device a project was played on last, or null (F3-108). */
    String device(Path project) {
        JsonValue json = read(devicesFile);
        return json == null ? null : json.getString(project.toString(), null);
    }

    void device(Path project, String serial) {
        JsonValue json = read(devicesFile);
        if (json == null) {
            json = new JsonValue(JsonValue.ValueType.object);
        }
        json.remove(project.toString());
        json.addChild(project.toString(), new JsonValue(serial));
        SetAside.write(devicesFile, json.prettyPrint(JsonWriter.OutputType.json, 80));
    }

    /** What the Open panel remembers of a project (F3-125); it is written when it changes. */
    OpenList openList(Path project) {
        JsonValue json = read(openListFile);
        JsonValue entry = json == null ? null : json.get(project.toString());
        OpenList[] out = new OpenList[1];
        Runnable changed = () -> write(project, out[0]);
        out[0] = entry == null || !entry.isObject() ? new OpenList(changed) : new OpenList(names(entry.get("recent")),
                names(entry.get("toggled")), entry.getBoolean("byName", true),
                entry.getBoolean("playsStart", false), changed);
        return out[0];
    }

    private void write(Path project, OpenList list) {
        JsonValue json = read(openListFile);
        if (json == null) {
            json = new JsonValue(JsonValue.ValueType.object);
        }
        json.remove(project.toString());
        JsonValue entry = new JsonValue(JsonValue.ValueType.object);
        entry.addChild("recent", array(list.recent()));
        entry.addChild("toggled", array(list.toggled()));
        entry.addChild("byName", new JsonValue(list.byName()));
        entry.addChild("playsStart", new JsonValue(list.playsStart()));
        json.addChild(project.toString(), entry);
        SetAside.write(openListFile, json.prettyPrint(JsonWriter.OutputType.json, 80));
    }

    private static List<String> names(JsonValue array) {
        return array == null || !array.isArray() ? List.of() : List.of(array.asStringArray());
    }

    private static JsonValue array(List<String> names) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        names.forEach(name -> out.addChild(new JsonValue(name)));
        return out;
    }

    void files(Path project, OpenIds files) {
        JsonValue json = read(filesFile);
        if (json == null) {
            json = new JsonValue(JsonValue.ValueType.object);
        }
        json.remove(project.toString());
        JsonValue entry = new JsonValue(JsonValue.ValueType.object);
        JsonValue ids = new JsonValue(JsonValue.ValueType.array);
        files.ids().forEach(id -> ids.addChild(new JsonValue(id)));
        entry.addChild("files", ids);
        if (files.active() != null) {
            entry.addChild("active", new JsonValue(files.active()));
        }
        json.addChild(project.toString(), entry);
        SetAside.write(filesFile, json.prettyPrint(JsonWriter.OutputType.json, 80));
    }

    private static JsonValue read(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            JsonValue json = new JsonReader().parse(Files.readString(file));
            if (json != null && json.isObject()) {
                return json;
            }
            SetAside.broken(file, "it is no JSON object");
        } catch (IOException | RuntimeException e) {
            SetAside.broken(file, e.getMessage());
        }
        return null;
    }
}
