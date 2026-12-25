package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.BakedClips;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiKey;
import imgui.type.ImBoolean;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * The components of the open prefab (F3-056): every field data can set, with an editor for its kind. Fields the file
 * does not set are greyed. Changes go to {@link Changes}; nothing is changed here.
 */
final class PrefabPanel {

    /** Takes the changes the panel asks for. */
    interface Changes {

        /**
         * Called each time the value changes, so many times in one drag; calls with the same key in a row are one
         * change.
         *
         * @param shown the document the panel was drawn for
         * @param change makes the new data from the data before the first of these calls
         */
        void change(String key, String label, PrefabDocument shown, Change change);
    }

    /** One change, which can be made to several documents: each has its own defaults (F3-107). */
    interface Change {
        JsonValue apply(PrefabDocument document, JsonValue root);
    }

    /** Draws an asset's picture, as wide and high as told; false when there is none (yet). */
    interface Pictures {
        boolean draw(String id, float size);
    }

    /** Takes what the tree of a prefab's entities asks for (F3-105). */
    interface Parts {
        void choose(String path);

        /** @param chosen the path that is chosen after it */
        void change(String key, String label, UnaryOperator<JsonValue> change, String chosen);

        void duplicate();

        void delete();
    }

    /** Knows what a text field can say where that is not the name of an asset (F3-126); null where it does not. */
    interface Names {
        List<String> of(PrefabDocument document, String component, String field);
    }

    /** For the menu of a changed field of a map's object: writes one value into the prefab. */
    interface Applying {
        void apply(String component, String field);
    }

    private static final String DRAGGED = "prefabPart";
    private static final float LABEL_WIDTH = 130f;
    private static final float PICTURE = 40f;
    /** In place of a value that differs between the selected objects. */
    static final String DIFFERS = "--";
    private static final String[] RECTANGLE = {"x", "y", "width", "height"};
    private static final String[] AXES = {"x", "y", "z"};
    private static final String[] ANGLES = {"yaw", "pitch", "roll"};

    /** What ImGui calls an asset that is dragged; its ID is the content (F3-106). */
    static final String DRAGGED_ASSET = "ember.asset";

    private final Assets assets;
    private final Schema schema;
    private final Changes changes;
    /** For "Fit to model" (F3-062), or null where it is not offered. */
    private final FitWords fit;
    private String fitError;

    /** What is changed together with the document that shows; fields that differ show no value (F3-107). */
    List<PrefabDocument> others = List.of();
    /** Null where there are none, as in a game's dev build. */
    Pictures pictures;
    /** For the buttons to a component's code (F3-168); null in a game's dev build. */
    OpenFiles files;
    /** Looks at the prefab as whoever holds it does, aimed or not (F3-163); null where that is not offered. */
    Consumer<Boolean> lookFrom;
    Names names = (document, component, field) -> null;
    private int changedPart;    // of the vector that was changed last, or -1

    Applying applying;          // null: there is no prefab to write to
    private PrefabTree overTree;
    private String overPart;
    private Schema over;

    private final Map<String, ImString> buffers = new HashMap<>();
    private String hangsOn;     // the model above the entity shown, for the bones to choose from
    private String typing;      // the text field in use; its buffer is not overwritten
    private String typingNow;
    private int textColour;     // not greyed, for popups of greyed fields
    private final ImString filter = new ImString(64);
    private final ImBoolean allIds = new ImBoolean();
    private final ImInt intValue = new ImInt();
    private final ImDouble doubleValue = new ImDouble();
    private final float[] f1 = new float[1];
    private final float[] f2 = new float[2];
    private final float[] f3 = new float[3];
    private final float[] f4 = new float[4];

    PrefabPanel(Assets assets, Schema schema, FitWords fit, Changes changes) {
        this.fit = fit;
        this.assets = assets;
        this.schema = schema;
        this.changes = changes;
    }

    /** @param part the path of the entity whose components show */
    void draw(PrefabDocument document, PrefabTree tree, String part, List<String> problems, Parts parts) {
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Components###editorComponents")) {
            textColour = ImGui.getColorU32(ImGuiCol.Text);
            for (String problem : problems) {
                ImGui.textColored(1f, 0.4f, 0.4f, 1f, "Problem:");
                ImGui.textWrapped(problem);
            }
            beginTexts();
            parts(tree, part, document.id(), parts);
            ImGui.separator();
            PrefabTree.Node node = tree.node(part);
            hangsOn = tree.hangsOn(part);
            ImGui.pushID(part);
            if (!node.isRoot()) {
                child(tree, node, parts);
            }
            if (node.owner == null) {
                List<String> free = new ArrayList<>(schema.names());
                if (!node.isRoot()) {
                    free.remove("Transform");   // its pose is above
                }
                components(node.isRoot() ? document : new PrefabDocument(part, tree.view(part), schema), schema, free);
            } else {
                if (tree != overTree || !part.equals(overPart)) {
                    over = schema.over(PrefabTree.form(node.standard));
                    overTree = tree;
                    overPart = part;
                }
                components(new PrefabDocument(part, tree.view(part), over), over, List.of());
            }
            ImGui.popID();
            endTexts();
        }
        ImGui.end();
    }

    // ---- The entities of a prefab (F3-105) ----

    /** A line for each entity; the path of the one clicked, or null. */
    static String lines(List<PrefabTree.Node> nodes, String root, String chosen, Consumer<PrefabTree.Node> each) {
        String clicked = null;
        for (PrefabTree.Node node : nodes) {
            float in = node.depth() * ImGui.getTreeNodeToLabelSpacing() * 0.7f;
            if (in > 0f) {
                ImGui.indent(in);
            }
            String what = node.prefab != null ? "  (" + node.prefab + ")" : "";
            boolean gray = node.json == null;
            if (gray) {
                ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
            }
            if (ImGui.selectable((node.isRoot() ? root : node.name()) + what + "###part" + node.path,
                    node.path.equals(chosen))) {
                clicked = node.path;
            }
            if (gray) {
                ImGui.popStyleColor();
            }
            if (each != null) {
                each.accept(node);
            }
            if (in > 0f) {
                ImGui.unindent(in);
            }
        }
        return clicked;
    }

    private void parts(PrefabTree tree, String part, String id, Parts parts) {
        PrefabTree.Node chosen = tree.node(part);
        String clicked = lines(tree.nodes(), id, part, node -> {
            if (node.isOwnChild() && ImGui.beginDragDropSource()) {
                ImGui.setDragDropPayload(DRAGGED, node.path);
                ImGui.text(node.name());
                ImGui.endDragDropSource();
            }
            if (node.json != null && ImGui.beginDragDropTarget()) {
                String dropped = ImGui.acceptDragDropPayload(DRAGGED);
                PrefabTree.Node moved = dropped == null ? null : tree.node(dropped);
                if (moved != null && !node.path.equals(moved.parent) && !node.path.equals(dropped)
                        && !node.path.startsWith(dropped + "/")) {
                    parts.change("move" + dropped, "Set the parent of " + moved.name(),
                            root -> tree.changed(root).reparented(dropped, node.path),
                            PrefabTree.join(node.path, tree.freeName(node.path, moved.name())));
                }
                ImGui.endDragDropTarget();
            }
        });
        if (clicked != null) {
            parts.choose(clicked);
        }
        ImGui.beginDisabled(chosen.json == null);
        if (ImGui.button("Add child")) {
            add(tree, part, "child", null, parts);
        }
        ImGui.setItemTooltip("a new entity below the chosen one");
        ImGui.sameLine();
        if (ImGui.button("Add prefab")) {
            filter.set("");
            ImGui.openPopup("addPrefab");
        }
        ImGui.setItemTooltip("another prefab below the chosen entity");
        ImGui.endDisabled();
        if (ImGui.beginPopup("addPrefab")) {
            List<String> ids = ids("prefab");
            ids.remove(id);
            String prefab = chooseAsset(ids);
            if (prefab != null) {
                add(tree, part, MapDocument.stem(prefab), prefab, parts);
            }
            ImGui.endPopup();
        }
        ImGui.beginDisabled(!chosen.isOwnChild());
        if (ImGui.button("Copy")) {
            parts.duplicate();
        }
        ImGui.setItemTooltip("a copy beside the chosen child");
        ImGui.sameLine();
        if (ImGui.button("Delete")) {
            parts.delete();
        }
        ImGui.endDisabled();
    }

    private void add(PrefabTree tree, String parent, String wanted, String prefab, Parts parts) {
        String base = schema.component(wanted) == null ? wanted : wanted + "-1";   // names of components are not free
        String name = tree.freeName(parent, base);
        MapDocument.Item child = new MapDocument.Item(0, new JsonValue(JsonValue.ValueType.object))
                .with("name", new JsonValue(name));
        MapDocument.Item made = prefab != null ? child.with("prefab", new JsonValue(prefab))
                : child.with("components", new JsonValue(JsonValue.ValueType.object));
        parts.change("add" + parent + name, "Add " + name, root -> tree.changed(root).withChild(parent, made.json()),
                PrefabTree.join(parent, name));
    }

    /** The name and pose of a child, or why they are not here. */
    private void child(PrefabTree tree, PrefabTree.Node node, Parts parts) {
        if (node.json == null) {
            ImGui.textDisabled("inside " + tree.node(node.owner).prefab
                    + "; its values can be changed for this prefab");
            return;
        }
        String path = node.path;
        ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
        String typed = text("name " + path, "name", node.name());
        String wanted = typed == null ? "" : typed.trim();
        if (!wanted.isEmpty() && !wanted.equals(node.name())) {
            String name = tree.freeName(node.parent, schema.component(wanted) == null ? wanted : wanted + "-1");
            parts.change("name" + path, "Rename " + node.name(), root -> tree.changed(root).renamed(path, name),
                    PrefabTree.join(node.parent, name));
        }
        ImGui.setItemTooltip("maps that change values of this child name it by its path;\n"
                + "their changes do not follow a new name");
        MapDocument.Item item = new MapDocument.Item(0, node.json);
        for (String key : new String[] {"position", "rotation", "scale"}) {
            System.arraycopy(item.numbers(key), 0, f3, 0, 3);
            if (ImGui.dragFloat3(key, f3, key.equals("rotation") ? 0.5f : 0.02f)) {
                float x = f3[0];
                float y = f3[1];
                float z = f3[2];
                parts.change(key + path, "Change " + node.name(),
                        root -> tree.changed(root).with(path, i -> i.withNumbers(key, x, y, z)), path);
            }
        }
        ImGui.popItemWidth();
    }

    /** Before and after everything that uses {@link #text}, once a frame. */
    void beginTexts() {
        textColour = ImGui.getColorU32(ImGuiCol.Text);
        typingNow = null;
    }

    void endTexts() {
        typing = typingNow;
    }

    /**
     * The components in the current window (a map's objects use this too, F3-058).
     *
     * @param schema with the defaults to grey
     * @param free what "Add component" may offer; empty for no such button
     */
    void components(PrefabDocument document, Schema schema, List<String> free) {
        if (!free.isEmpty()) {
            addComponent(document, free);
        }
        for (JsonValue c = document.components().child; c != null; c = c.next) {
            String name = c.name;
            if (others.stream().allMatch(other -> other.has(name))) {
                component(document, schema, c);
            }
        }
    }

    private void addComponent(PrefabDocument document, List<String> free) {
        if (ImGui.button("Add component")) {
            filter.set("");
            ImGui.openPopup("addComponent");
        }
        if (ImGui.beginPopup("addComponent")) {
            List<String> names = new ArrayList<>(free);
            names.removeIf(name -> document.components().get(name) != null);
            String name = choose(names);
            if (name != null) {
                changes.change("+" + name, "Add " + name, document,
                        (d, root) -> d.withComponent(root, name));
            }
            ImGui.endPopup();
        }
    }

    /** A filter and a list, inside a popup; the chosen name, or null. */
    String choose(List<String> names) {
        return choose(names, false);
    }

    /** The same for assets, with their pictures (F3-107). */
    String chooseAsset(List<String> ids) {
        return choose(ids, pictures != null);
    }

    private String choose(List<String> names, boolean withPictures) {
        if (ImGui.isWindowAppearing()) {
            filter.set("");   // that of the list before
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(280f);
        ImGui.inputTextWithHint("##filter", "filter", filter);
        String wanted = filter.get().trim().toLowerCase(Locale.ROOT);
        String chosen = null;
        if (ImGui.beginChild("names", withPictures ? 340f : 280f, withPictures ? 340f : 260f)) {
            for (String name : names) {
                if (!name.toLowerCase(Locale.ROOT).contains(wanted)) {
                    continue;
                }
                if (withPictures) {   // only those in view, since the others need no picture made
                    if (!ImGui.isRectVisible(PICTURE, PICTURE) || !pictures.draw(name, PICTURE)) {
                        ImGui.dummy(PICTURE, PICTURE);
                    }
                    ImGui.sameLine();
                }
                if (ImGui.selectable(name, false, 0, 0f, withPictures ? PICTURE : 0f)) {
                    chosen = name;
                }
            }
        }
        ImGui.endChild();
        if (chosen != null || ImGui.isKeyPressed(ImGuiKey.Escape, false)) {   // else Escape only leaves the filter
            ImGui.closeCurrentPopup();
        }
        return chosen;
    }

    private void component(PrefabDocument document, Schema schema, JsonValue data) {
        String name = data.name;
        Schema.Component type = schema.component(name);
        ImGui.pushID(name);
        ImBoolean keep = new ImBoolean(true);
        boolean open = ImGui.collapsingHeader(type == null ? name + " (unknown)" : name, keep);
        if (files != null && type != null && ImGui.beginPopupContextItem("code")) {
            boolean can = files.codeProblem(type.className()) == null;
            if (ImGui.menuItem("Open its code", "", false, can)) {
                files.openCode(type.className());
            }
            if (ImGui.menuItem("Where it is used", "", false, can)) {
                files.showUses(type.className());
            }
            ImGui.endPopup();
        }
        if (!keep.get()) {
            changes.change("-" + name, "Remove " + name, document,
                    (d, root) -> d.withoutComponent(root, name));
        } else if (open && type != null && data.isObject()) {
            if (files != null) {
                code(type.className());
            }
            if (fit != null && !fit.values(name).isEmpty()) {
                fit(document, name);
            }
            if (name.equals("ViewModel") && lookFrom != null) {
                if (ImGui.button("Look from the hip")) {
                    lookFrom.accept(false);
                }
                ImGui.sameLine();
                if (ImGui.button("Look through the sight")) {
                    lookFrom.accept(true);
                }
            }
            if (type.params()) {
                for (JsonValue v = data.child; v != null; v = v.next) {
                    parameter(document, name, v);
                }
                newEntry(name, "parameter", key -> document.value(name, key) == null, key -> changes.change(
                        name + "." + key, "Add " + name + "." + key, document,
                        (d, root) -> d.withValue(root, name, key, new JsonValue(0L))));
            }
            for (Schema.Field field : type.fields()) {
                if (name.equals("Transform") && field.name().equals("position")) {
                    ImGui.textDisabled("position: given when it is spawned");
                } else {
                    field(document, name, field);
                }
            }
            if (!type.params() && type.fields().isEmpty()) {
                ImGui.textDisabled("no fields");
            }
        }
        ImGui.popID();
    }

    /** The buttons to a component's Java class and to the code that uses it (F3-168). */
    private void code(String className) {
        String problem = files.codeProblem(className);
        ImGui.beginDisabled(problem != null);
        if (ImGui.smallButton("Code")) {
            files.openCode(className);
        }
        codeTooltip(problem, "Opens " + className + " in your code editor");
        ImGui.sameLine();
        if (ImGui.smallButton("Uses")) {
            files.showUses(className);
        }
        codeTooltip(problem, "Lists the code that uses it");
        ImGui.endDisabled();
    }

    private static void codeTooltip(String problem, String text) {
        if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled | ImGuiHoveredFlags.DelayShort)) {
            ImGui.setTooltip(problem == null ? text : problem);
        }
    }

    /** Sets the component's shape from the prefab's model, as the level word does in a map (F3-062). */
    private void fit(PrefabDocument document, String component) {
        JsonValue model = document.value("Model", "asset");
        boolean has = model != null && model.isString() && assets.contains(model.asString())
                && assets.isLoaded(model.asString());
        ImGui.beginDisabled(!has);
        if (ImGui.button("Fit to model")) {
            fitError = null;
            ImGui.openPopup("fit");
        }
        ImGui.endDisabled();
        if (!has) {
            ImGui.sameLine();
            ImGui.textDisabled("needs a loaded Model");
        }
        if (ImGui.beginPopup("fit")) {
            for (String value : fit.values(component)) {
                if (ImGui.selectable(value)) {
                    JsonValue node = document.value("Model", "node");
                    JsonValue scale = document.value("Transform", "scale");
                    Vector3 size = new Vector3(1f, 1f, 1f);
                    if (scale != null) {
                        numbers(scale, f3, "x", "y", "z");
                        size.set(f3);
                    }
                    fit(document, component, value, model.asString(),
                            node != null && node.isString() ? node.asString() : null, size);
                }
            }
            ImGui.endPopup();
        }
        if (fitError != null) {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, fitError);
        }
    }

    private void fit(PrefabDocument document, String component, String value, String model, String node,
            Vector3 scale) {
        Map<String, JsonValue> fields;
        try {
            fields = fit.fit(component, value, FitWords.mesh(assets, model, node), scale);
        } catch (IllegalArgumentException e) {
            fitError = e.getMessage();
            return;
        }
        if (fields == null) {
            fitError = "The model has no mesh for " + value;
            return;
        }
        changes.change("fit " + component + value, "Fit " + component + " to the model as " + value, document,
                (d, root) -> d.withValues(root, component, fields));
    }

    private void field(PrefabDocument document, String component, Schema.Field field) {
        JsonValue written = document.value(component, field.name());
        JsonValue shown = written == null ? field.standard() : written;
        boolean differs = differs(shown, component, field.name());
        changedPart = -1;
        ImGui.pushID(field.name());
        if (written == null) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
        }
        ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
        JsonValue changed = edit(document, component, field, shown, differs);
        ImGui.popItemWidth();
        if (written == null) {
            ImGui.popStyleColor();
        }
        if (changed != null && changedPart >= 0) {
            int i = changedPart;
            JsonValue value = changed.get(i);
            changes.change(component + "." + field.name(), "Change " + component + "." + field.name(), document,
                    (d, root) -> d.withValue(root, component, field.name(),
                            withPart(field.kind(), d.shown(root, component, field.name()), i, value)));
        } else if (changed != null) {
            change(document, component, field.name(), changed);
        }
        ImGui.popID();
    }

    private boolean differs(JsonValue shown, String component, String field) {
        for (PrefabDocument other : others) {
            if (!PrefabDocument.same(shown, other.shown(component, field))) {
                return true;
            }
        }
        return false;
    }

    /** A vector with one of its numbers replaced; the others stay as each object has them. */
    static JsonValue withPart(String kind, JsonValue vector, int part, JsonValue value) {
        float[] v = new float[kind.equals("vector2") ? 2 : 3];
        numbers(vector, v, kind.equals("rotation") ? ANGLES : AXES);
        v[part] = value.asFloat();
        return array(v);
    }

    private void change(PrefabDocument document, String component, String field, JsonValue value) {
        changes.change(component + "." + field, "Change " + component + "." + field, document,
                (d, root) -> d.withValue(root, component, field, value));
    }

    private void resetMenu(PrefabDocument document, String component, String field) {
        if (ImGui.beginPopupContextItem("reset")) {
            ImGui.pushStyleColor(ImGuiCol.Text, textColour);
            ImGui.beginDisabled(document.value(component, field) == null
                    && others.stream().allMatch(other -> other.value(component, field) == null));
            if (ImGui.menuItem(applying == null ? "Reset to default" : "Back to the prefab's value")) {
                changes.change("0" + component + "." + field, "Reset " + component + "." + field, document,
                        (d, root) -> d.withValue(root, component, field, null));
            }
            if (applying != null && ImGui.menuItem("Apply to prefab")) {
                applying.apply(component, field);
            }
            ImGui.endDisabled();
            ImGui.popStyleColor();
            ImGui.endPopup();
        }
    }

    /** Draws the field; the new value when it was changed, otherwise null. */
    private JsonValue edit(PrefabDocument document, String component, Schema.Field field, JsonValue value,
            boolean differs) {
        String label = field.name();
        Schema.Help help = field.help();
        String format = differs ? DIFFERS : help.format();
        boolean turn = help.unit().equals("deg");
        JsonValue out = null;
        switch (field.kind()) {
            case "int" -> {
                intValue.set(value.isNumber() ? value.asInt() : 0);
                int[] whole = {intValue.get()};
                out = differs ? ImGui.dragInt(label, whole, 0.1f, 0, 0, DIFFERS) ? new JsonValue((long) whole[0])
                        : null : ImGui.inputInt(label, intValue) ? new JsonValue((long) intValue.get()) : null;
            }
            case "float" -> {
                f1[0] = value.isNumber() ? value.asFloat() : 0f;
                out = ImGui.dragFloat(label, f1, turn ? 0.5f : 0.02f, help.min(), help.max(), format)
                        ? new JsonValue((double) f1[0]) : null;
            }
            case "double" -> {
                doubleValue.set(value.isNumber() ? value.asDouble() : 0d);
                out = ImGui.inputDouble(label, doubleValue, 0d, 0d, differs ? DIFFERS : "%.6f")
                        ? new JsonValue(doubleValue.get()) : null;
            }
            case "boolean" -> {
                boolean b = value.isBoolean() && value.asBoolean();
                out = ImGui.checkbox(differs ? label + "  " + DIFFERS : label, !differs && b)
                        ? new JsonValue(differs || !b) : null;
            }
            case "enum" -> {
                String now = differs ? DIFFERS : value.isString() ? value.asString() : "";
                if (ImGui.beginCombo(label, now)) {
                    for (String each : field.values()) {
                        out = ImGui.selectable(each, each.equals(now)) ? new JsonValue(each) : out;
                    }
                    ImGui.endCombo();
                }
            }
            case "color" -> {
                color(value);
                out = ImGui.colorEdit4(differs ? label + "  " + DIFFERS : label, f4)
                        ? new JsonValue("#" + new Color(f4[0], f4[1], f4[2], f4[3])) : null;
            }
            case "vector2" -> {
                numbers(value, f2, AXES);
                out = vector(document, component, field, f2, AXES, differs, 0.02f);
            }
            case "vector3" -> {
                numbers(value, f3, AXES);
                out = vector(document, component, field, f3, AXES, differs, 0.02f);
            }
            case "rotation" -> {
                numbers(value, f3, ANGLES);
                out = vector(document, component, field, f3, ANGLES, differs, 0.5f);
                ImGui.setItemTooltip("yaw, pitch, roll in degrees");
            }
            case "rectangle" -> {
                numbers(value, f4, RECTANGLE);
                if (ImGui.dragFloat4(label, f4, 0.02f, 0f, 0f, differs ? DIFFERS : "%.3f")) {
                    out = new JsonValue(JsonValue.ValueType.object);
                    for (int i = 0; i < 4; i++) {
                        out.addChild(RECTANGLE[i], new JsonValue((double) f4[i]));
                    }
                }
            }
            case "long" -> out = parsed(text(component + "." + label, label,
                    differs ? DIFFERS : value.isNumber() ? value.asString() : "0"), JsonValue::isLong);
            case "floats" -> {
                String text = text(component + "." + label, label,
                        differs ? DIFFERS : value.isArray() ? PrefabFiles.inline(value) : "");
                ImGui.setItemTooltip("numbers: 0, 1, 2");
                if (text != null) {
                    String list = text.trim();
                    out = list.isEmpty() ? PrefabDocument.copy(field.standard())
                            : parsed(list.startsWith("[") ? list : "[" + list + "]", PrefabPanel::onlyNumbers);
                }
            }
            case "stringMap" -> {
                if (differs) {
                    ImGui.textDisabled(label + ": " + DIFFERS);
                } else {
                    map(document, component, field, value);
                }
            }
            case "string" -> out = string(document, component, field, differs ? new JsonValue(DIFFERS) : value);
            default -> ImGui.textDisabled(label + ": " + PrefabFiles.inline(value));
        }
        if (!field.kind().equals("string") && !field.kind().equals("stringMap")) {
            help(field);
            resetMenu(document, component, label);   // the others have their own label to click
        }
        return out;
    }

    /** What is known about the last item's field, when the pointer rests on it. */
    private static void help(Schema.Field field) {
        Schema.Help help = field.help();
        if (!help.text().isEmpty() && !field.kind().equals("rotation")) {
            ImGui.setItemTooltip((help.text() + (help.unit().isEmpty() ? "" : ", in " + help.unit()))
                    .replace("%", "%%"));
        }
    }

    /** Two or three numbers; where objects differ, each on its own, and {@link #changedPart} is the changed one. */
    private JsonValue vector(PrefabDocument document, String component, Schema.Field field, float[] v, String[] names,
            boolean differs, float speed) {
        Schema.Help help = field.help();
        if (!differs) {
            boolean changed = v.length == 2
                    ? ImGui.dragFloat2(field.name(), v, speed, help.min(), help.max(), help.format())
                    : ImGui.dragFloat3(field.name(), v, speed, help.min(), help.max(), help.format());
            return changed ? array(v) : null;
        }
        float[] each = new float[v.length];
        boolean[] differ = new boolean[v.length];
        for (PrefabDocument other : others) {
            numbers(other.shown(component, field.name()), each, names);
            for (int i = 0; i < v.length; i++) {
                differ[i] |= each[i] != v[i];
            }
        }
        changedPart = parts(field.name(), v, differ, speed, help);
        return changedPart < 0 ? null : array(v);
    }

    /** Numbers beside each other that are changed one by one; the index of the changed one, or -1. */
    static int parts(String label, float[] v, boolean[] differ, float speed, Schema.Help help) {
        int out = -1;
        float gap = ImGui.getStyle().getItemInnerSpacingX();
        float width = (ImGui.calcItemWidth() - gap * (v.length - 1)) / v.length;
        ImGui.beginGroup();
        ImGui.pushID(label);
        for (int i = 0; i < v.length; i++) {
            float[] one = {v[i]};
            ImGui.setNextItemWidth(width);
            if (ImGui.dragFloat("##" + i, one, speed, help.min(), help.max(), differ[i] ? DIFFERS : "%.3f")) {
                v[i] = one[0];
                out = i;
            }
            ImGui.sameLine(0f, gap);
        }
        ImGui.text(label);
        ImGui.popID();
        ImGui.endGroup();
        return out;
    }

    // ---- Text ----

    /** A text field; the text when it was changed and left, otherwise null. */
    String text(String key, String label, String shown) {
        ImString buffer = buffers.computeIfAbsent(key, k -> {
            ImString made = new ImString(256);
            made.inputData.isResizable = true;   // long lists must not be cut off
            return made;
        });
        if (!key.equals(typing)) {
            buffer.set(shown);
        }
        ImGui.inputText(label, buffer);
        if (ImGui.isItemActive()) {
            typingNow = key;
        }
        return ImGui.isItemDeactivatedAfterEdit() && !buffer.get().equals(shown) ? buffer.get() : null;
    }

    /** The text as a JSON value the check accepts, or null. */
    static JsonValue parsed(String text, Predicate<JsonValue> check) {
        if (text == null) {
            return null;
        }
        try {
            JsonValue value = new JsonReader().parse("[" + text.trim() + "]");
            return value.size == 1 && check.test(value.child) ? PrefabDocument.copy(value.child) : null;
        } catch (RuntimeException e) {
            return null;   // not a value: the field shows the old one again
        }
    }

    private static boolean onlyNumbers(JsonValue array) {
        for (JsonValue v = array.child; v != null; v = v.next) {
            if (!v.isNumber()) {
                return false;
            }
        }
        return array.isArray();
    }

    private JsonValue string(PrefabDocument document, String component, Schema.Field field, JsonValue value) {
        String shown = value.isString() ? value.asString() : "";
        boolean baked = component.equals("BakedAnimator");
        boolean clip = (component.equals("Animator") || baked) && field.name().equals("clip");
        String kind = clip ? null : kind(component, field.name());
        String text = pick(component + "." + field.name(), field.name(), shown, kind,
                clip ? clips(document, baked)
                        : component.equals("BoneAttachment") && field.name().equals("bone") ? bones(hangsOn)
                        : names.of(document, component, field.name()),
                () -> {
                    help(field);
                    resetMenu(document, component, field.name());
                });
        if (text == null) {
            return null;
        }
        return text.isEmpty() && field.standard().isNull() ? PrefabDocument.copy(field.standard()) : new JsonValue(text);
    }

    /**
     * A text with a list to choose from: assets with their pictures, or other names; a dragged asset can be dropped.
     *
     * @param kind of assets, or null for all
     * @param names what to offer in place of assets, or null
     * @param label runs after the label was drawn
     * @return the new text, or null when it was not changed
     */
    String pick(String key, String name, String shown, String kind, List<String> names, Runnable label) {
        ImGui.setNextItemWidth(ImGui.calcItemWidth() - 30f);
        String text = text(key, "##text", shown);
        String dropped = names != null ? null : dropped(kind);
        text = dropped == null ? text : dropped;
        ImGui.sameLine(0f, 4f);
        if (ImGui.smallButton("...")) {
            filter.set("");
            allIds.set(names == null && kind == null);
            ImGui.openPopup("pick");
        }
        ImGui.sameLine(0f, 4f);
        ImGui.text(name);
        label.run();
        if (ImGui.beginPopup("pick")) {
            ImGui.pushStyleColor(ImGuiCol.Text, textColour);
            if (kind != null) {
                ImGui.checkbox("all kinds", allIds);
            }
            String chosen = names != null ? choose(names) : chooseAsset(ids(allIds.get() ? null : kind));
            text = chosen == null ? text : chosen;
            ImGui.popStyleColor();
            ImGui.endPopup();
        }
        if (kind != null && !shown.isEmpty() && !shown.equals(DIFFERS) && !assets.isLoaded(shown)) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, assets.contains(shown) ? "  not loaded now" : "  not in the manifest");
        }
        return text;
    }

    /** An asset of the program's browser that was let go over the last item, if it is of this kind (F3-106). */
    private String dropped(String kind) {
        String held = ImGui.getDragDropPayload(DRAGGED_ASSET);
        if (held == null || !isOfKind(held, kind) || !ImGui.beginDragDropTarget()) {
            return null;
        }
        String out = ImGui.acceptDragDropPayload(DRAGGED_ASSET);
        ImGui.endDragDropTarget();
        return out;
    }

    private boolean isOfKind(String id, String kind) {
        return assets.contains(id) && (kind == null
                || (kind.equals("probe") ? ProbeTools.isPicture(assets, id)
                : kind.equals("prefab") ? Editor.isPrefab(assets, id) : kind.equals(assets.type(id))));
    }

    /** The kind of asset a text field names, judged by its name; null when it is not known to name one. */
    static String kind(String component, String field) {
        String name = field.toLowerCase(Locale.ROOT);
        if (name.equals("model") || component.equals("Model") && name.equals("asset")
                || component.equals("DetailLevels")) {
            return "model";
        }
        if (component.equals("ReflectionProbe") && name.equals("picture")) {
            return "probe";
        }
        for (String kind : new String[] {"material", "environment", "sound", "music", "prefab"}) {
            if (name.contains(kind)) {
                return kind;
            }
        }
        return name.equals("projectile") ? "prefab" : null;
    }

    List<String> ids(String kind) {
        List<String> out = new ArrayList<>();
        for (String id : assets.ids()) {
            if (isOfKind(id, kind)) {
                out.add(id);
            }
        }
        return out;
    }

    private List<String> clips(PrefabDocument document, boolean baked) {
        JsonValue model = document.value("Model", "asset");
        List<String> out = new ArrayList<>();
        if (model != null && model.isString() && "model".equals(assets.type(model.asString()))
                && assets.isLoaded(model.asString())) {
            SceneAsset asset = assets.get(model.asString(), SceneAsset.class);
            BakedClips clips = baked ? BakedClips.of(asset.scene.model) : null;
            if (clips != null) {
                out.addAll(clips.clipNames());
            } else if (asset.animations != null) {
                asset.animations.forEach(animation -> out.add(animation.id));
            }
        }
        return out;
    }

    private List<String> bones(String model) {
        List<String> out = new ArrayList<>();
        if (model != null && assets.contains(model) && "model".equals(assets.type(model)) && assets.isLoaded(model)) {
            assets.get(model, SceneAsset.class).scene.model.nodes.forEach(node -> bones(node, out));
        }
        return out;
    }

    private static void bones(Node node, List<String> out) {
        out.add(node.id);
        node.getChildren().forEach(child -> bones(child, out));
    }

    // ---- Keys with values ----

    private void map(PrefabDocument document, String component, Schema.Field field, JsonValue value) {
        String where = component + "." + field.name();
        ImGui.text(field.name());
        resetMenu(document, component, field.name());
        ImGui.indent();
        JsonValue entries = value.isObject() ? value : new JsonValue(JsonValue.ValueType.object);
        for (JsonValue v = entries.child; v != null; v = v.next) {
            String key = v.name;
            ImGui.pushID(key);
            String text = text(where + "/" + key, key, v.isString() ? v.asString() : "");
            ImGui.sameLine();
            boolean remove = ImGui.smallButton("x");
            if (text != null || remove) {
                change(document, component, field.name(), with(entries, key, remove ? null : new JsonValue(text)));
            }
            ImGui.popID();
        }
        newEntry(where, "key", key -> with(entries, key, null).size == entries.size,
                key -> change(document, component, field.name(), with(entries, key, new JsonValue(""))));
        ImGui.unindent();
    }

    /** A copy with one key set, or left out when the value is null. */
    static JsonValue with(JsonValue object, String key, JsonValue value) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        boolean found = false;
        for (JsonValue v = object.child; v != null; v = v.next) {
            if (!v.name.equals(key)) {
                out.addChild(v.name, PrefabDocument.copy(v));
            } else if (value != null) {
                out.addChild(key, value);
                found = true;
            }
        }
        if (value != null && !found) {
            out.addChild(key, value);
        }
        return out;
    }

    /** A shader parameter: a number, a list of numbers, or text (a colour or a texture ID). */
    private void parameter(PrefabDocument document, String component, JsonValue value) {
        String key = value.name;
        ImGui.pushID(key);
        String shown = value.isString() ? value.asString() : PrefabFiles.inline(value);
        ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
        String text = text(component + "." + key, "##value", shown);
        ImGui.setItemTooltip("a number, [1, 2, 3], #RRGGBB or a texture ID");
        ImGui.sameLine(0f, 4f);
        if (ImGui.smallButton("x")) {
            changes.change("0" + component + "." + key, "Remove " + component + "." + key, document,
                    (d, root) -> d.withValue(root, component, key, null));
        }
        ImGui.sameLine(0f, 4f);
        ImGui.text(key);
        if (text != null && !text.isBlank()) {
            JsonValue parsed = parsed(text, v -> v.isNumber() || v.isBoolean() || onlyNumbers(v));
            change(document, component, key, parsed == null ? new JsonValue(text.trim()) : parsed);
        }
        ImGui.popID();
    }

    void newEntry(String where, String what, Predicate<String> free, Consumer<String> add) {
        ImString name = buffers.computeIfAbsent(where + "+", k -> new ImString(64));
        ImGui.setNextItemWidth(120f);
        ImGui.inputTextWithHint("##new", "new " + what, name);
        ImGui.sameLine();
        String key = name.get().trim();
        ImGui.beginDisabled(key.isEmpty() || !free.test(key));
        if (ImGui.smallButton("Add")) {
            add.accept(key);
            name.set("");
        }
        ImGui.endDisabled();
    }

    // ---- Numbers ----

    private void color(JsonValue value) {
        f4[0] = 1f;
        f4[1] = 1f;
        f4[2] = 1f;
        f4[3] = 1f;
        if (value.isObject()) {
            numbers(value, f4, "r", "g", "b", "a");
        } else if (value.isString()) {
            try {
                Color c = Color.valueOf(value.asString());
                f4[0] = c.r;
                f4[1] = c.g;
                f4[2] = c.b;
                f4[3] = c.a;
            } catch (RuntimeException e) {
                // shown as white; the problem is listed above
            }
        }
    }

    /** Reads {@code [1, 2]} or {@code {"x": 1, "y": 2}}; what is missing is 0, an alpha 1. */
    private static void numbers(JsonValue value, float[] out, String... keys) {
        for (int i = 0; i < out.length; i++) {
            JsonValue v = value.isArray() ? value.get(i) : value.isObject() ? value.get(keys[i]) : null;
            out[i] = v != null && v.isNumber() ? v.asFloat() : keys[i].equals("a") ? 1f : 0f;
        }
    }

    static JsonValue array(float... values) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float v : values) {
            out.addChild(new JsonValue((double) v));
        }
        return out;
    }
}
