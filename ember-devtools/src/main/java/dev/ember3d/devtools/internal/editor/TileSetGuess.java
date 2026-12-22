package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Makes a tile set from the names and sizes of models such as {@code SM_Buildings_Wall_2x3} (F3-110), for the user to
 * correct. Models that are not as wide as a cell are left out, and so are slanted and round ones.
 */
final class TileSetGuess {

    /** @param used how many models have a piece; {@code left} those that have none */
    record Result(JsonValue set, int used, List<String> left) {
    }

    private static final List<String> NOT_SQUARE = List.of("chamfer", "curve", "angle", "hole", "inner", "rail",
            "fence", "ramp", "point", "trim", "half");
    /** Sizes this near to each other are the same, in metres. */
    private static final float SAME = 0.12f;

    private enum What { FLOOR, ROOF, WALL, DOOR, WINDOW, POST, STAIRS, BLOCK }

    private record Model(String id, What what, String word, BoundingBox box) {
        float along() {
            return Math.max(box.getWidth(), box.getDepth());
        }
    }

    private TileSetGuess() {
    }

    /** @param boxes the box round a model, or null when it cannot be read */
    static Result of(List<String> models, Function<String, BoundingBox> boxes) {
        List<Model> found = new ArrayList<>();
        List<String> left = new ArrayList<>();
        for (String id : models) {
            What what = what(id);
            boolean twin = id.toLowerCase(Locale.ROOT).matches(".*[0-9]p") && models.contains(
                    id.substring(0, id.length() - 1));   // the same with another pivot
            BoundingBox box = what == null || twin ? null : boxes.apply(id);
            if (box == null || !box.isValid()) {
                left.add(id);
            } else {
                found.add(new Model(id, what, word(id, what), box));
            }
        }
        float cell = cell(found);
        float storey = storey(found, cell);
        Map<String, List<String>> groups = new LinkedHashMap<>();
        Map<String, Integer> names = new LinkedHashMap<>();
        int used = 0;
        boolean post = false;
        for (Model m : found) {
            boolean wide = Math.abs(m.along() - cell) < SAME;
            boolean square = wide && Math.abs(Math.min(m.box.getWidth(), m.box.getDepth()) - cell) < SAME;
            boolean tall = Math.abs(m.box.getHeight() - storey) < SAME;
            boolean fits = switch (m.what) {
                case FLOOR, ROOF -> square && m.box.getHeight() < storey / 2f;
                case BLOCK -> square;
                case WALL, DOOR, WINDOW -> wide && tall;
                case POST -> tall && m.along() < cell && !post;
                case STAIRS -> m.box.getHeight() > storey * 0.6f && m.box.getHeight() < storey * 1.4f
                        && Math.min(m.box.getWidth(), m.box.getDepth()) < cell + SAME;
            };
            if (!fits) {
                left.add(m.id);
                continue;
            }
            used++;
            switch (m.what) {
                case FLOOR -> add(groups, "floor", piece(m, "middle", null, 0, "", cell));
                case ROOF -> add(groups, "roof", piece(m, "middle", null, 0, "", cell));
                case BLOCK -> add(groups, "block", piece(m, "middle", null, 0, "", cell));
                case WALL -> add(groups, "wall", piece(m, "straight", null, turn(m), "", cell));
                case DOOR -> add(groups, "wall", piece(m, "door", name(names, m.word), turn(m),
                        ", \"collider\": \"mesh\"", cell));
                case WINDOW -> add(groups, "wall", piece(m, "window", name(names, m.word), turn(m),
                        ", \"collider\": \"mesh\"", cell));
                case POST -> {
                    post = true;
                    for (String role : List.of("end", "corner", "tee", "cross")) {
                        add(groups, "wall", piece(m, role, null, 0, "", cell));
                    }
                }
                case STAIRS -> {
                    int cells = Math.max(1, Math.round(m.box.getDepth() / cell));
                    int across = Math.max(1, Math.round(m.box.getWidth() / cell));
                    add(groups, "stairs", piece(m, "middle", name(names, m.word), 0, ", \"opens\": true, \"size\": ["
                            + across + ", " + cells + "]", cell));
                }
            }
        }
        StringBuilder out = new StringBuilder("{ \"version\": 1, \"cell\": " + number(cell) + ", \"storey\": "
                + number(storey) + ", \"groups\": [");
        String comma = "";
        for (Map.Entry<String, List<String>> group : groups.entrySet()) {
            String name = group.getKey();
            String kind = name.equals("wall") || name.equals("block") ? name : "floor";
            out.append(comma).append("{ \"name\": \"").append(name).append("\", \"kind\": \"").append(kind).append('"')
                    .append(name.equals("stairs") ? ", \"collider\": \"mesh\"" : "").append(", \"pieces\": [")
                    .append(String.join(", ", group.getValue())).append("] }");
            comma = ", ";
        }
        return new Result(new JsonReader().parse(out.append("] }").toString()), used, List.copyOf(left));
    }

    private static What what(String id) {
        String name = id.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(".", "");
        if (NOT_SQUARE.stream().anyMatch(name::contains)) {
            return null;
        }
        if (name.contains("stair") || name.contains("steps")) {
            return What.STAIRS;
        }
        if (name.contains("wall")) {
            return name.contains("corner") || name.contains("post") ? What.POST
                    : name.contains("door") || name.contains("arch") ? What.DOOR
                    : name.contains("window") ? What.WINDOW : What.WALL;
        }
        if (name.contains("door") || name.contains("window")) {
            return null;   // the part that opens
        }
        return name.contains("column") || name.contains("pillar") || name.contains("post") ? What.POST
                : name.contains("roof") || name.contains("ceiling") ? What.ROOF
                : name.contains("floor") || name.contains("ground") || name.contains("tile") ? What.FLOOR
                : name.contains("block") || name.contains("cube") || name.contains("rock") ? What.BLOCK : null;
    }

    private static String word(String id, What what) {
        String name = id.toLowerCase(Locale.ROOT);
        return switch (what) {
            case DOOR -> name.contains("arch") ? "arch" : name.contains("double") ? "double-door" : "door";
            case WINDOW -> name.contains("double") ? "double-window" : "window";
            case STAIRS -> "stairs";
            default -> "";
        };
    }

    /** The width that the most walls and floors have; the smaller of two. */
    private static float cell(List<Model> models) {
        float best = 2f;
        int most = 0;
        for (Model m : models) {
            if (m.what != What.WALL && m.what != What.FLOOR) {
                continue;
            }
            int count = 0;
            for (Model other : models) {
                boolean flat = other.what == What.FLOOR || other.what == What.ROOF;
                boolean wall = other.what == What.WALL || other.what == What.DOOR || other.what == What.WINDOW;
                if ((flat || wall && other.box.getHeight() > 1.8f) && Math.abs(other.along() - m.along()) < SAME) {
                    count += other.what == What.WALL || other.what == What.FLOOR ? 3 : 1;
                }
            }
            if (count > most || count == most && m.along() < best) {
                most = count;
                best = m.along();
            }
        }
        return rounded(best);
    }

    private static float storey(List<Model> models, float cell) {
        float best = 3f;
        int most = 0;
        for (Model m : models) {
            if (m.what != What.WALL || Math.abs(m.along() - cell) > SAME || m.box.getHeight() < 1.8f) {
                continue;
            }
            int count = 0;
            for (Model other : models) {
                boolean wall = other.what == What.WALL || other.what == What.DOOR || other.what == What.WINDOW;
                count += wall && Math.abs(other.box.getHeight() - m.box.getHeight()) < SAME
                        && Math.abs(other.along() - cell) < SAME ? 1 : 0;
            }
            if (count > most) {
                most = count;
                best = m.box.getHeight();
            }
        }
        return rounded(best);
    }

    /** Walls are modelled along X at turn 0. */
    private static int turn(Model m) {
        return m.box.getDepth() > m.box.getWidth() ? 90 : 0;
    }

    /** A piece whose offset puts it into the middle of its place, wherever the model has its own middle. */
    private static String piece(Model m, String role, String name, int turn, String more, float cell) {
        float x = m.box.getCenterX();
        float z = m.box.getCenterZ();
        if (m.what == What.STAIRS) {   // the first cell is where one steps on; the others are towards -Z
            z = m.box.max.z - cell / 2f;
            x -= (Math.max(1, Math.round(m.box.getWidth() / cell)) - 1) * cell / 2f;
        }
        // The top of a floor is what one stands on; the others stand on it.
        float y = m.what == What.FLOOR ? m.box.max.y : m.box.min.y;
        String offset = Math.abs(x) + Math.abs(y) + Math.abs(z) < 0.02f ? ""
                : ", \"offset\": [" + number(-x) + ", " + number(-y) + ", " + number(-z) + "]";
        return "{ " + (name == null ? "" : "\"name\": \"" + name + "\", ") + "\"role\": \"" + role
                + "\", \"model\": " + PrefabFiles.quoted(m.id) + (turn == 0 ? "" : ", \"turn\": " + turn)
                + offset + more
                + " }";
    }

    private static void add(Map<String, List<String>> groups, String group, String piece) {
        groups.computeIfAbsent(group, g -> new ArrayList<>()).add(piece);
    }

    private static String name(Map<String, Integer> names, String word) {
        int number = names.merge(word, 1, Integer::sum);
        return number == 1 ? word : word + "-" + number;
    }

    private static float rounded(float value) {
        return Math.round(value * 20f) / 20f;
    }

    private static String number(float value) {
        return PrefabFiles.inline(new JsonValue((double) MapDocument.rounded(value)));
    }
}
