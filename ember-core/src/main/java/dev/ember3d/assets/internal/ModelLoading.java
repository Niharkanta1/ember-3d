package dev.ember3d.assets.internal;

import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.utils.Array;
import java.util.Set;
import net.mgsx.gltf.data.GLTF;
import net.mgsx.gltf.loaders.glb.GLBAssetLoader;
import net.mgsx.gltf.loaders.gltf.GLTFAssetLoader;
import net.mgsx.gltf.loaders.shared.SceneAssetLoaderParameters;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;

/**
 * glTF models in the asset manager (F3-010). gdx-gltf's loaders create a new glTF parser for every file and load a
 * {@code .gltf} file's images as managed textures through the manager, so models survive a GL context loss like other
 * textures. (S3-01 found that one reused {@code GLTFLoader} corrupts earlier models; these loaders do not reuse one.)
 *
 * <p>Models keep the glTF description of their materials, scenes and nodes, and the file's extensions, in
 * {@link SceneAsset#data} (not its buffers, meshes or accessors), so the renderer can read material {@code extras}
 * (F3-011) and level loading can read node {@code extras} and punctual lights (F3-021, {@link ModelNodes}). Parts that
 * can be drawn together are merged on load ({@link ModelPartMerger}, F3-024).
 */
final class ModelLoading {

    private ModelLoading() {
    }

    /** Loads with the glTF description, which {@link #keepMaterials} trims. */
    private static final SceneAssetLoaderParameters WITH_DATA = new SceneAssetLoaderParameters();

    static {
        WITH_DATA.withData = true;
    }

    /** Loads a model and bakes clips of it (F3-143). */
    static final class Baking extends SceneAssetLoaderParameters {
        final Set<String> clips;

        Baking(Set<String> clips) {
            this.clips = clips;
            withData = true;
        }
    }

    static void register(AssetManager manager, FileHandleResolver resolver) {
        manager.setLoader(SceneAsset.class, ".gltf", new Gltf(resolver));
        manager.setLoader(SceneAsset.class, ".glb", new Glb(resolver));
    }

    /**
     * Keeps only the materials, scenes, nodes and extensions of the glTF description (embedded buffers would double
     * the memory of a model).
     */
    static SceneAsset keepMaterials(SceneAsset asset) {
        if (asset != null && asset.data != null) {
            GLTF kept = new GLTF();
            kept.materials = asset.data.materials;
            kept.scene = asset.data.scene;
            kept.scenes = asset.data.scenes;
            kept.nodes = asset.data.nodes;
            kept.extensions = asset.data.extensions;
            asset.data = kept;
        }
        return asset;
    }

    /** Merges the parts that can be drawn together (F3-024), then trims the glTF description. */
    static SceneAsset merged(SceneAsset asset, String fileName, SceneAssetLoaderParameters parameter) {
        ModelPartMerger.merge(asset, fileName);
        if (asset != null && asset.scenes != null) {
            for (SceneModel scene : asset.scenes) {
                if (scene.model.animations.size > 0) {
                    ClipSet.of(scene.model, fileName);   // now, not when the first character appears (F3-067)
                }
                if (parameter instanceof Baking baking) {
                    BakedClips.bake(scene.model, baking.clips, fileName);
                }
            }
        }
        return keepMaterials(asset);
    }

    private static final class Gltf extends GLTFAssetLoader {
        Gltf(FileHandleResolver resolver) {
            super(resolver);
        }

        @Override
        public void loadAsync(AssetManager manager, String fileName, FileHandle file,
                SceneAssetLoaderParameters parameter) {
            super.loadAsync(manager, fileName, file, parameter == null ? WITH_DATA : parameter);
        }

        @Override
        public SceneAsset loadSync(AssetManager manager, String fileName, FileHandle file,
                SceneAssetLoaderParameters parameter) {
            SceneAsset asset = super.loadSync(manager, fileName, file, parameter == null ? WITH_DATA : parameter);
            return merged(asset, fileName, parameter);
        }
    }

    private static final class Glb extends GLBAssetLoader {
        Glb(FileHandleResolver resolver) {
            super(resolver);
        }

        @Override
        public void loadAsync(AssetManager manager, String fileName, FileHandle file,
                SceneAssetLoaderParameters parameter) {
            super.loadAsync(manager, fileName, file, parameter == null ? WITH_DATA : parameter);
        }

        @Override
        public SceneAsset loadSync(AssetManager manager, String fileName, FileHandle file,
                SceneAssetLoaderParameters parameter) {
            SceneAsset asset = super.loadSync(manager, fileName, file, parameter == null ? WITH_DATA : parameter);
            return merged(asset, fileName, parameter);
        }
    }

    /** The fallback for a missing optional model: no nodes, draws nothing. */
    static SceneAsset emptyModel() {
        SceneModel scene = new SceneModel();
        scene.name = "empty";
        scene.model = new Model();
        SceneAsset asset = new SceneAsset();
        asset.scene = scene;
        asset.scenes = Array.with(scene);
        asset.animations = new Array<>();
        asset.textures = new Array<>();
        asset.pixmaps = new Array<>();
        asset.meshes = new Array<>();
        return asset;
    }
}
