package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.particles.TrailStyle;
import java.util.List;

/** How a trail or a beam looks (F3-121); not changed once it is read. */
final class TrailData {

    float seconds = 0.4f;
    float pointEvery = 0.1f;
    /** Metres, over the trail's age or the beam's length. */
    Curve width = line(0.1f, 0f);
    Curve color = Curve.of(Color.WHITE, new Color(1f, 1f, 1f, 0f));
    boolean additive = true;
    String texture;
    float repeat;
    float flow;
    boolean flat;
    float soft;
    float jagged;
    int branches;
    float shapes = 15f;

    static Curve line(float start, float end) {
        return Curve.of(List.of(new float[] {0f, start}, new float[] {1f, end}));
    }

    static TrailData of(TrailStyle s) {
        TrailData out = new TrailData();
        if (!(s.seconds > 0f && s.pointEvery > 0f && s.startWidth >= 0f && s.endWidth >= 0f && s.repeat >= 0f
                && s.jagged >= 0f && s.branches >= 0 && s.shapes >= 0f)) {
            throw new IllegalArgumentException("A TrailStyle needs seconds and pointEvery above 0 and nothing below 0");
        }
        out.seconds = s.seconds;
        out.pointEvery = s.pointEvery;
        out.width = line(s.startWidth, s.endWidth);
        out.color = Curve.of(s.startColor, s.endColor);
        out.additive = s.additive;
        out.texture = s.texture;
        out.repeat = s.repeat;
        out.flat = s.flat;
        out.jagged = s.jagged;
        out.branches = Math.min(s.branches, RibbonPool.MOST_BRANCHES);
        out.shapes = s.shapes;
        return out;
    }

    /** The engine's own, or null. */
    static TrailData builtIn(String name) {
        TrailData out = new TrailData();
        switch (name) {
            case "ember.trail" -> { }
            case "ember.blade" -> {
                out.seconds = 0.22f;
                out.width = Curve.of(1f);
                out.color = Curve.of(new Color(0.8f, 0.9f, 1f, 0.6f), new Color(0.5f, 0.7f, 1f, 0f));
            }
            case "ember.lightning" -> {
                out.width = line(0.14f, 0.1f);
                out.color = Curve.of(new Color(0.75f, 0.85f, 1f, 1f), new Color(0.6f, 0.7f, 1f, 1f));
                out.jagged = 0.12f;
                out.branches = 3;
                out.pointEvery = 0.25f;
            }
            case "ember.laser" -> {
                out.width = Curve.of(0.08f);
                out.color = Curve.of(new Color(1f, 0.25f, 0.2f, 1f), new Color(1f, 0.25f, 0.2f, 1f));
            }
            default -> {
                return null;
            }
        }
        return out;
    }
}
