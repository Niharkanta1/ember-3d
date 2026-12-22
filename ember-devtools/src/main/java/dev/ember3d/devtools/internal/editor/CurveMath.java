package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The points of curves and gradients (F3-122), without a window. A point is a time from 0 to 1 and its value. */
final class CurveMath {

    record Point(float time, float value) {
    }

    record Stop(float time, Color color) {
    }

    /** Ready shapes, from 0 to 1. */
    static final Map<String, List<Point>> READY = ready();

    private CurveMath() {
    }

    private static Map<String, List<Point>> ready() {
        Map<String, List<Point>> out = new LinkedHashMap<>();
        out.put("Always 1", List.of(new Point(0f, 1f)));
        out.put("Rise", List.of(new Point(0f, 0f), new Point(1f, 1f)));
        out.put("Fall", List.of(new Point(0f, 1f), new Point(1f, 0f)));
        out.put("In and out", List.of(new Point(0f, 0f), new Point(0.2f, 1f), new Point(0.7f, 1f), new Point(1f, 0f)));
        out.put("Pop", List.of(new Point(0f, 0f), new Point(0.1f, 1f), new Point(0.3f, 0.75f), new Point(1f, 0f)));
        out.put("Bump", round(t -> (float) Math.sin(Math.PI * t)));
        out.put("Slow start", round(t -> t * t));
        out.put("Slow end", round(t -> 1f - (1f - t) * (1f - t)));
        return out;
    }

    private interface Shape {
        float at(float t);
    }

    private static List<Point> round(Shape shape) {
        List<Point> out = new ArrayList<>();
        for (int i = 0; i <= 8; i++) {
            out.add(new Point(i / 8f, Math.round(shape.at(i / 8f) * 1000f) / 1000f));
        }
        return List.copyOf(out);
    }

    // ---- curves ----

    /** Of {@code [[time, value], ...]}; a number is one point. */
    static List<Point> curve(JsonValue v) {
        List<Point> out = new ArrayList<>();
        if (v != null && v.isNumber()) {
            out.add(new Point(0f, v.asFloat()));
        }
        for (JsonValue p = v != null && v.isArray() ? v.child : null; p != null; p = p.next) {
            if (p.isArray() && p.size == 2 && p.get(0).isNumber() && p.get(1).isNumber()) {
                out.add(new Point(p.getFloat(0), p.getFloat(1)));
            }
        }
        if (out.isEmpty()) {
            out.add(new Point(0f, 1f));
        }
        return out;
    }

    static JsonValue json(List<Point> points) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        points.forEach(p -> out.addChild(EffectDocument.numbers(p.time, p.value)));
        return out;
    }

    static float at(List<Point> points, float time) {
        Point before = points.get(0);
        for (Point p : points) {
            if (p.time >= time) {
                return p.time <= before.time ? p.value
                        : before.value + (p.value - before.value) * (time - before.time) / (p.time - before.time);
            }
            before = p;
        }
        return before.value;
    }

    static float highest(List<Point> points) {
        return points.stream().map(Point::value).reduce(0f, Math::max);
    }

    static float lowest(List<Point> points) {
        return points.stream().map(Point::value).reduce(0f, Math::min);
    }

    /** Moves a point; it stays between its neighbours. */
    static List<Point> move(List<Point> points, int which, float time, float value, float least) {
        List<Point> out = new ArrayList<>(points);
        float from = which == 0 ? 0f : points.get(which - 1).time;
        float to = which == points.size() - 1 ? 1f : points.get(which + 1).time;
        out.set(which, new Point(Math.max(from, Math.min(to, time)), Math.max(least, value)));
        return out;
    }

    /** Adds a point where the time belongs. */
    static List<Point> add(List<Point> points, float time, float value, float least) {
        List<Point> out = new ArrayList<>(points);
        float t = Math.max(0f, Math.min(1f, time));
        out.add(place(points.stream().map(Point::time).toList(), t), new Point(t, Math.max(least, value)));
        return out;
    }

    static int place(List<Float> times, float time) {
        int i = 0;
        while (i < times.size() && times.get(i) <= time) {
            i++;
        }
        return i;
    }

    /** Without a point; the last one stays. */
    static <T> List<T> remove(List<T> points, int which) {
        List<T> out = new ArrayList<>(points);
        if (out.size() > 1) {
            out.remove(which);
        }
        return out;
    }

    /** A ready shape as high as the curve is now. */
    static List<Point> scaled(List<Point> shape, float height) {
        return shape.stream().map(p -> new Point(p.time, p.value * height)).toList();
    }

    // ---- gradients ----

    /** Of {@code [[time, "#rrggbbaa"], ...]}; a colour is one stop. */
    static List<Stop> gradient(JsonValue v) {
        List<Stop> out = new ArrayList<>();
        if (v != null && v.isString()) {
            out.add(new Stop(0f, color(v.asString())));
        }
        for (JsonValue p = v != null && v.isArray() ? v.child : null; p != null; p = p.next) {
            if (p.isArray() && p.size == 2 && p.get(0).isNumber() && p.get(1).isString()) {
                out.add(new Stop(p.getFloat(0), color(p.getString(1))));
            }
        }
        if (out.isEmpty()) {
            out.add(new Stop(0f, new Color(Color.WHITE)));
        }
        return out;
    }

    static Color color(String text) {
        try {
            return Color.valueOf(text);
        } catch (RuntimeException e) {
            return new Color(Color.WHITE);   // the panel says what is wrong with the file
        }
    }

    /** Without the alpha when it is whole. */
    static String text(Color c) {
        String all = c.toString();
        return "#" + (all.endsWith("ff") ? all.substring(0, 6) : all);
    }

    static JsonValue gradientJson(List<Stop> stops) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (Stop s : stops) {
            JsonValue each = new JsonValue(JsonValue.ValueType.array);
            each.addChild(EffectDocument.number(s.time));
            each.addChild(new JsonValue(text(s.color)));
            out.addChild(each);
        }
        return out;
    }

    static Color colorAt(List<Stop> stops, float time) {
        Stop before = stops.get(0);
        for (Stop s : stops) {
            if (s.time >= time) {
                return s.time <= before.time ? new Color(s.color)
                        : new Color(before.color).lerp(s.color, (time - before.time) / (s.time - before.time));
            }
            before = s;
        }
        return new Color(before.color);
    }

    static List<Stop> moveStop(List<Stop> stops, int which, float time) {
        List<Stop> out = new ArrayList<>(stops);
        float from = which == 0 ? 0f : stops.get(which - 1).time;
        float to = which == stops.size() - 1 ? 1f : stops.get(which + 1).time;
        out.set(which, new Stop(Math.max(from, Math.min(to, time)), stops.get(which).color));
        return out;
    }

    static List<Stop> addStop(List<Stop> stops, float time) {
        List<Stop> out = new ArrayList<>(stops);
        float t = Math.max(0f, Math.min(1f, time));
        out.add(place(stops.stream().map(Stop::time).toList(), t), new Stop(t, colorAt(stops, t)));
        return out;
    }
}
