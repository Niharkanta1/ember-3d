package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import imgui.ImGui;
import imgui.type.ImInt;

/** Fields for the numbers and colours of a shader's parameters, in materials (F3-107) and post effects (F3-124). */
final class ParamFields {

    private final float[] v = new float[4];
    private final ImInt whole = new ImInt();

    /**
     * Draws the field of a parameter that is no texture.
     *
     * @param standard the shader's own value
     * @param written what the file has, or null
     * @return the new value, or null when it was not changed
     */
    JsonValue draw(String name, String type, Color standard, JsonValue written) {
        read(standard, written);
        switch (type) {
            case "float" -> {
                float[] one = {v[0]};
                return ImGui.dragFloat(name, one, 0.01f) ? new JsonValue((double) one[0]) : null;
            }
            case "int" -> {
                whole.set(Math.round(v[0]));
                return ImGui.inputInt(name, whole) ? new JsonValue((long) whole.get()) : null;
            }
            case "bool" -> {
                return ImGui.checkbox(name, v[0] != 0f) ? new JsonValue(v[0] == 0f) : null;
            }
            case "color" -> {
                return ImGui.colorEdit4(name, v) ? new JsonValue("#" + new Color(v[0], v[1], v[2], v[3])) : null;
            }
            case "vec2" -> {
                float[] two = {v[0], v[1]};
                return ImGui.dragFloat2(name, two, 0.01f) ? PrefabPanel.array(two) : null;
            }
            case "vec3" -> {
                float[] three = {v[0], v[1], v[2]};
                return ImGui.dragFloat3(name, three, 0.01f) ? PrefabPanel.array(three) : null;
            }
            default -> {
                return ImGui.dragFloat4(name, v, 0.01f) ? PrefabPanel.array(v) : null;
            }
        }
    }

    private void read(Color standard, JsonValue written) {
        v[0] = standard.r;
        v[1] = standard.g;
        v[2] = standard.b;
        v[3] = standard.a;
        if (written == null) {
            return;
        }
        if (written.isString()) {
            try {
                Color c = Color.valueOf(written.asString());
                v[0] = c.r;
                v[1] = c.g;
                v[2] = c.b;
                v[3] = c.a;
            } catch (RuntimeException e) {
                // the panel says what is wrong with the file
            }
        } else if (written.isArray()) {
            for (int i = 0; i < Math.min(4, written.size); i++) {
                v[i] = written.get(i).isNumber() ? written.getFloat(i) : 0f;
            }
        } else {
            v[0] = written.isBoolean() ? written.asBoolean() ? 1f : 0f : written.isNumber() ? written.asFloat() : 0f;
        }
    }
}
