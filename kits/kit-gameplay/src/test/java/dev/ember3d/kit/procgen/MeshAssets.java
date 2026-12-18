package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.assets.MeshData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Assets that keep made models as copies of their mesh data, and JSON by id, without GL (F3-078's tests). */
final class MeshAssets implements Assets {

    final Map<String, MeshData> models = new HashMap<>();
    final Map<String, JsonValue> json = new LinkedHashMap<>();
    final List<String> log = new ArrayList<>();
    int created;
    int updated;

    @Override
    public <T> T get(String id, Class<T> type) {
        JsonValue v = json.get(id);
        if (v == null) {
            throw new IllegalArgumentException("no " + id);
        }
        return type.cast(v);
    }

    @Override
    public TextureRegion region(String id) {
        throw new UnsupportedOperationException();
    }

    @Override
    public AsyncLoad loadGroup(String group) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void unloadGroup(String group) {
    }

    @Override
    public boolean isLoaded(String id) {
        return contains(id);
    }

    @Override
    public boolean contains(String id) {
        return models.containsKey(id) || json.containsKey(id);
    }

    @Override
    public List<String> ids() {
        return new ArrayList<>(json.keySet());
    }

    @Override
    public String type(String id) {
        return json.containsKey(id) ? "json" : models.containsKey(id) ? "model" : null;
    }

    @Override
    public String path(String id) {
        return id.replace('.', '/') + ".json";
    }

    @Override
    public void createModel(String id, MeshData mesh) {
        if (models.containsKey(id)) {
            throw new IllegalArgumentException("taken: " + id);
        }
        mesh.check(id);
        models.put(id, copy(mesh));
        created++;
        log.add("create " + id);
    }

    @Override
    public void updateModel(String id, MeshData mesh) {
        MeshData before = models.get(id);
        if (before == null || before.vertexCount != mesh.vertexCount || before.indexCount != mesh.indexCount) {
            throw new IllegalArgumentException("cannot update " + id);
        }
        models.put(id, copy(mesh));
        updated++;
        log.add("update " + id);
    }

    @Override
    public void unload(String id) {
        if (models.remove(id) == null) {
            throw new IllegalArgumentException("no model " + id);
        }
        log.add("unload " + id);
    }

    private static MeshData copy(MeshData m) {
        MeshData c = new MeshData();
        c.positions = m.positions.clone();
        c.normals = m.normals.clone();
        c.colours = m.colours.clone();
        c.indices = m.indices.clone();
        c.vertexCount = m.vertexCount;
        c.indexCount = m.indexCount;
        return c;
    }
}
