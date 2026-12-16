package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.mgsx.gltf.data.GLTF;
import net.mgsx.gltf.data.extensions.KHRLightsPunctual;
import net.mgsx.gltf.data.scene.GLTFNode;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * Reads the node tree of a loaded model asset as plain data (F3-021), so level loading ({@code ember.scene3d}) never
 * sees gdx-gltf types: each node's name, parent, local transform, whether it has meshes, its glTF {@code extras} and
 * its {@code KHR_lights_punctual} light. Nodes come from the model's default scene, parents before children.
 */
public final class ModelNodes {

    /** One glTF node. */
    public static final class NodeData {
        /** The node's name; gdx-gltf names unnamed nodes {@code glNode<index>}. */
        public final String name;
        /** The index of the parent in the list, or -1 for a root. */
        public final int parent;
        /** The transform relative to the parent. */
        public final Matrix4 local;
        /** Whether the node has meshes of its own. */
        public final boolean mesh;
        /** The node's {@code extras} (Blender custom properties), or null. */
        public final JsonValue extras;
        /** The node's punctual light, or null. */
        public final LightData light;
        /** The bounds of the node's own meshes in its local frame (children not included), or null without meshes. */
        public final BoundingBox bounds;

        NodeData(String name, int parent, Matrix4 local, boolean mesh, JsonValue extras, LightData light,
                BoundingBox bounds) {
            this.name = name;
            this.parent = parent;
            this.local = local;
            this.mesh = mesh;
            this.extras = extras;
            this.light = light;
            this.bounds = bounds;
        }
    }

    /** A {@code KHR_lights_punctual} light as the file gives it. */
    public static final class LightData {
        /** {@code "directional"}, {@code "point"} or {@code "spot"}. */
        public final String type;
        /** Linear RGB. */
        public final float r;
        public final float g;
        public final float b;
        /** As in the file: candela for point and spot lights, lux for directional ones. */
        public final float intensity;
        /** Metres, or NaN when the file gives none (infinite). */
        public final float range;
        /** Cone angles in degrees (spot lights). */
        public final float innerAngle;
        public final float outerAngle;

        LightData(String type, float[] color, float intensity, Float range, float inner, float outer) {
            this.type = type;
            this.r = color == null ? 1f : color[0];
            this.g = color == null ? 1f : color[1];
            this.b = color == null ? 1f : color[2];
            this.intensity = intensity;
            this.range = range == null ? Float.NaN : range;
            this.innerAngle = inner;
            this.outerAngle = outer;
        }
    }

    private ModelNodes() {
    }

    /**
     * The nodes of a loaded {@code "model"} asset.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model or has no node data
     */
    public static List<NodeData> read(Assets assets, String modelId) {
        SceneAsset asset = loaded(assets, modelId);
        GLTF data = asset.data;
        Map<String, GLTFNode> byName = new HashMap<>();
        if (data != null && data.nodes != null) {
            for (int i = 0; i < data.nodes.size; i++) {
                GLTFNode n = data.nodes.get(i);
                byName.put(n.name == null ? "glNode" + i : n.name, n);   // gdx-gltf's node IDs
            }
        }
        Array<KHRLightsPunctual.GLTFLight> lights = null;
        if (data != null && data.extensions != null) {
            KHRLightsPunctual.GLTFLights all = data.extensions.get(KHRLightsPunctual.GLTFLights.class,
                    KHRLightsPunctual.EXT);
            lights = all == null ? null : all.lights;
        }
        List<NodeData> out = new ArrayList<>();
        for (Node root : asset.scene.model.nodes) {
            add(root, -1, byName, lights, out);
        }
        return out;
    }

    /**
     * A loaded {@code "model"} asset.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model
     */
    static SceneAsset loaded(Assets assets, String modelId) {
        Objects.requireNonNull(assets, "assets");
        Objects.requireNonNull(modelId, "modelId");
        if (!assets.contains(modelId)) {
            throw new IllegalArgumentException("'" + modelId + "' is not in the asset manifest");
        }
        if (!assets.isLoaded(modelId)) {
            throw new IllegalArgumentException("'" + modelId + "' is not loaded (its group is not loaded)");
        }
        SceneAsset asset;
        try {
            asset = assets.get(modelId, SceneAsset.class);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("'" + modelId + "' is not a model: " + e.getMessage(), e);
        }
        if (asset == null || asset.scene == null || asset.scene.model == null) {
            throw new IllegalArgumentException("'" + modelId + "' has no model");
        }
        return asset;
    }

    private static void add(Node node, int parent, Map<String, GLTFNode> byName,
            Array<KHRLightsPunctual.GLTFLight> lights, List<NodeData> out) {
        GLTFNode gl = byName.get(node.id);
        JsonValue extras = gl == null || gl.extras == null ? null : gl.extras.value;
        LightData light = null;
        if (gl != null && gl.extensions != null && lights != null) {
            KHRLightsPunctual.GLTFLightNode ln = gl.extensions.get(KHRLightsPunctual.GLTFLightNode.class,
                    KHRLightsPunctual.EXT);
            if (ln != null && ln.light != null && ln.light >= 0 && ln.light < lights.size) {
                KHRLightsPunctual.GLTFLight l = lights.get(ln.light);
                float inner = 0f;
                float outer = 45f;
                if (l.spot != null) {
                    inner = (float) Math.toDegrees(l.spot.innerConeAngle);
                    outer = (float) Math.toDegrees(l.spot.outerConeAngle);
                }
                light = new LightData(l.type, l.color, l.intensity, l.range, inner, outer);
            }
        }
        Matrix4 local = new Matrix4().set(node.translation, node.rotation, node.scale);
        int index = out.size();
        BoundingBox bounds = null;
        if (node.parts.size > 0) {
            bounds = new BoundingBox().inf();
            for (NodePart part : node.parts) {
                part.meshPart.mesh.extendBoundingBox(bounds, part.meshPart.offset, part.meshPart.size);
            }
        }
        out.add(new NodeData(node.id, parent, local, node.parts.size > 0, extras, light, bounds));
        for (Node child : node.getChildren()) {
            add(child, index, byName, lights, out);
        }
    }
}
