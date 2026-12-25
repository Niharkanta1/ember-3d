package dev.ember3d.devtools.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.render.EnvironmentValues;
import dev.ember3d.render.Environments;
import imgui.ImGui;
import java.util.Locale;

/**
 * The environment's part of the Lighting panel (F3-072): shows one of the game's files, changes the values that are
 * drawn while the panel is open, and copies them as the JSON of an {@code *.env.json} file.
 */
final class EnvironmentPanel {

    private static final float GAMMA = 2.2f;

    private final float[] f1 = new float[1];
    private final float[] f3 = new float[3];
    private final float[] blendSeconds = {0f};
    /** The values as changed here; written every frame while the box is ticked. */
    private final EnvironmentValues own = new EnvironmentValues();
    private boolean changing;

    void draw(Environments environments, Assets assets) {
        String current = environments.current();
        if (ImGui.beginCombo("Environment", current == null ? "(none)" : current)) {
            if (ImGui.selectable("(none)", current == null)) {
                show(environments, null);
            }
            for (String id : assets.ids()) {
                if ("environment".equals(assets.type(id)) && assets.isLoaded(id)
                        && ImGui.selectable(id, id.equals(current))) {
                    show(environments, id);
                }
            }
            ImGui.endCombo();
        }
        ImGui.dragFloat("Blend seconds", blendSeconds, 0.1f, 0f, 60f);
        if (environments.progress() < 1f) {
            ImGui.progressBar(environments.progress());
        }
        if (ImGui.checkbox("Change what is drawn", changing)) {
            changing = !changing;
            copy(environments.values(), own);
        }
        if (changing) {
            fields(own);
            copy(own, environments.values());
        }
        if (ImGui.button("Copy as JSON")) {
            JsonValue file = current == null || !assets.isLoaded(current) ? null : assets.get(current, JsonValue.class);
            Gdx.app.getClipboard().setContents(json(changing ? own : environments.values(), file));
        }
    }

    private void show(Environments environments, String id) {
        environments.show(id, blendSeconds[0]);
        changing = false;
    }

    private void fields(EnvironmentValues v) {
        colour("Sky top", v.skyTop);
        colour("Sky horizon", v.skyHorizon);
        colour("Sky ground", v.skyGround);
        f1[0] = yaw(v.sunDirection);
        float pitch = pitch(v.sunDirection);
        boolean turned = ImGui.dragFloat("Sun yaw", f1, 0.5f);
        float yaw = f1[0];
        f1[0] = pitch;
        turned |= ImGui.dragFloat("Sun pitch", f1, 0.25f, -89.9f, 89.9f);
        if (turned) {
            float flat = MathUtils.cosDeg(f1[0]);
            v.sunDirection.set(-MathUtils.sinDeg(yaw) * flat, -MathUtils.sinDeg(f1[0]), -MathUtils.cosDeg(yaw) * flat);
        }
        colour("Sun colour", v.sunColor);
        v.sunIntensity = number("Sun intensity", v.sunIntensity, 0.02f, 20f);
        v.sunSize = number("Sun size (degrees)", v.sunSize, 0.05f, 90f);
        v.sunGlow = number("Sun glow", v.sunGlow, 0.01f, 10f);
        colour("Ambient from above", v.ambientSky);
        colour("Ambient from below", v.ambientGround);
        v.ambientIntensity = number("Ambient strength", v.ambientIntensity, 0.01f, 10f);
        if (v.fogColor.a > 0f) {
            colour("Fog", v.fogColor);
            v.fogStart = number("Fog from", v.fogStart, 0.5f, 10_000f);
            v.fogEnd = number("Fog to", v.fogEnd, 0.5f, 10_000f);
            v.fogSky = number("Fog of the sky's colour", v.fogSky, 0.01f, 1f);
            v.fogLowAmount = number("Low fog", v.fogLowAmount, 0.01f, 1f);
        }
        if (v.fogLowAmount > 0f) {
            f1[0] = v.fogLowTop;
            if (ImGui.dragFloat("Low fog top", f1, 0.05f)) {
                v.fogLowTop = f1[0];
            }
            f1[0] = v.fogLowBottom;
            if (ImGui.dragFloat("Low fog bottom", f1, 0.05f)) {
                v.fogLowBottom = f1[0];
            }
            colour("Low fog colour", v.fogLowColor);
            v.fogLowColor.a = number("Low fog has that colour", v.fogLowColor.a, 0.01f, 1f);
        }
        v.shadowStrength = number("Shadow strength", v.shadowStrength, 0.01f, 1f);
        v.exposure = number("Exposure", v.exposure, 0.01f, 10f);
        v.contrast = number("Contrast", v.contrast, 0.01f, 10f);
        v.saturation = number("Saturation", v.saturation, 0.01f, 10f);
        colour("Tint", v.tint);
    }

    private float number(String label, float value, float speed, float max) {
        f1[0] = value;
        return ImGui.dragFloat(label, f1, speed, 0f, max) ? Math.max(0f, f1[0]) : value;
    }

    /** Edits a linear colour as it looks on the screen; alpha stays. */
    private void colour(String label, Color c) {
        f3[0] = screen(c.r);
        f3[1] = screen(c.g);
        f3[2] = screen(c.b);
        if (ImGui.colorEdit3(label, f3)) {
            c.r = (float) Math.pow(f3[0], GAMMA);
            c.g = (float) Math.pow(f3[1], GAMMA);
            c.b = (float) Math.pow(f3[2], GAMMA);
        }
    }

    private static float screen(float linear) {
        return linear <= 0f ? 0f : Math.min(1f, (float) Math.pow(linear, 1f / GAMMA));
    }

    private static float yaw(Vector3 falling) {
        return MathUtils.atan2(-falling.x, -falling.z) * MathUtils.radiansToDegrees;
    }

    private static float pitch(Vector3 falling) {
        return (float) Math.asin(MathUtils.clamp(-falling.y, -1f, 1f)) * MathUtils.radiansToDegrees;
    }

    private static void copy(EnvironmentValues a, EnvironmentValues b) {
        b.skyTop.set(a.skyTop);
        b.skyHorizon.set(a.skyHorizon);
        b.skyGround.set(a.skyGround);
        b.sunColor.set(a.sunColor);
        b.ambientSky.set(a.ambientSky);
        b.ambientGround.set(a.ambientGround);
        b.fogColor.set(a.fogColor);
        b.tint.set(a.tint);
        b.sunDirection.set(a.sunDirection);
        b.sunIntensity = a.sunIntensity;
        b.sunSize = a.sunSize;
        b.sunGlow = a.sunGlow;
        b.ambientIntensity = a.ambientIntensity;
        b.fogStart = a.fogStart;
        b.fogEnd = a.fogEnd;
        b.fogSky = a.fogSky;
        b.fogLowTop = a.fogLowTop;
        b.fogLowBottom = a.fogLowBottom;
        b.fogLowAmount = a.fogLowAmount;
        b.fogLowColor.set(a.fogLowColor);
        b.shadowStrength = a.shadowStrength;
        b.exposure = a.exposure;
        b.contrast = a.contrast;
        b.saturation = a.saturation;
    }

    /**
     * The values as an environment file.
     *
     * @param file the shown file, or null: whether there is a sky, and its picture, are not in the values
     */
    static String json(EnvironmentValues v, JsonValue file) {
        StringBuilder b = new StringBuilder("{\n  \"version\": ")
                .append(file != null && (file.has("post") || file.has("day")) ? 2 : 1);
        JsonValue sky = file == null ? null : file.get("sky");
        if (sky != null) {
            b.append(",\n  \"sky\": { ");
            if (sky.has("picture")) {
                b.append("\"picture\": \"").append(sky.getString("picture")).append('"');
                if (sky.has("turn")) {
                    b.append(", \"turn\": ").append(number(sky.getFloat("turn")));
                }
            } else {
                b.append("\"top\": ").append(hex(v.skyTop)).append(", \"horizon\": ").append(hex(v.skyHorizon))
                        .append(", \"ground\": ").append(hex(v.skyGround));
            }
            b.append(", \"sunSize\": ").append(number(v.sunSize)).append(", \"sunGlow\": ").append(number(v.sunGlow))
                    .append(" }");
        }
        if (v.sunIntensity > 0f) {
            b.append(",\n  \"sun\": { \"yaw\": ").append(number(yaw(v.sunDirection))).append(", \"pitch\": ")
                    .append(number(pitch(v.sunDirection))).append(", \"color\": ").append(hex(v.sunColor))
                    .append(", \"intensity\": ").append(number(v.sunIntensity)).append(" }");
        }
        b.append(",\n  \"ambient\": { \"sky\": ").append(hex(v.ambientSky)).append(", \"ground\": ")
                .append(hex(v.ambientGround)).append(", \"intensity\": ").append(number(v.ambientIntensity))
                .append(" }");
        if (v.fogColor.a > 0f) {
            boolean ofSky = sky != null && v.fogSky >= 0.5f;
            b.append(",\n  \"fog\": { \"color\": ").append(ofSky ? "\"sky\"" : hex(v.fogColor)).append(", \"start\": ")
                    .append(number(v.fogStart)).append(", \"end\": ").append(number(v.fogEnd));
            if (v.fogLowAmount > 0f) {
                b.append(",\n    \"low\": { \"top\": ").append(number(v.fogLowTop)).append(", \"bottom\": ")
                        .append(number(v.fogLowBottom)).append(", \"amount\": ").append(number(v.fogLowAmount));
                if (v.fogLowColor.a >= 0.5f) {
                    b.append(", \"color\": ").append(hex(v.fogLowColor));
                }
                b.append(" }");
            }
            b.append(" }");
        }
        JsonValue shadows = file == null ? null : file.get("shadows");
        if (shadows != null || v.shadowStrength != 1f) {
            b.append(",\n  \"shadows\": { \"softness\": ")
                    .append(shadows == null ? 0 : shadows.getInt("softness", 0));
            if (shadows != null && shadows.has("distance")) {
                b.append(", \"distance\": ").append(number(shadows.getFloat("distance")));
            }
            b.append(", \"strength\": ").append(number(v.shadowStrength)).append(" }");
        }
        if (v.exposure != 1f || v.contrast != 1f || v.saturation != 1f || !hex(v.tint).equals("\"#ffffff\"")) {
            b.append(",\n  \"grade\": { \"exposure\": ").append(number(v.exposure)).append(", \"contrast\": ")
                    .append(number(v.contrast)).append(", \"saturation\": ").append(number(v.saturation))
                    .append(", \"tint\": ").append(hex(v.tint)).append(" }");
        }
        for (String part : new String[] {"exposure", "toneMap", "litFog", "occlusion", "moon", "stars",
            "clouds", "air", "wind", "post", "day"}) {   // as the file has them (F3-074)
            JsonValue kept = file == null ? null : file.get(part);
            if (kept != null) {
                b.append(",\n  \"").append(part).append("\": ").append(kept.toJson(JsonWriter.OutputType.json));
            }
        }
        return b.append("\n}\n").toString();
    }

    private static String hex(Color c) {
        return String.format(Locale.ROOT, "\"#%02x%02x%02x\"", Math.round(screen(c.r) * 255f),
                Math.round(screen(c.g) * 255f), Math.round(screen(c.b) * 255f));
    }

    /** To 0.001, without a tail of zeros. */
    private static String number(float n) {
        double rounded = Math.round(n * 1000.0) / 1000.0;
        return rounded == Math.rint(rounded) ? Long.toString((long) rounded) : Double.toString(rounded);
    }
}
