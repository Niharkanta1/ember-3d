package dev.ember3d.assets.internal;

import com.badlogic.gdx.assets.AssetDescriptor;
import com.badlogic.gdx.assets.AssetLoaderParameters;
import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.assets.loaders.SynchronousAssetLoader;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.AssetLoadException;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads {@code shader} and {@code material} entries (F3-011) as JSON and checks them with {@link ShaderFiles}, so an
 * invalid file fails its group's load with every problem listed.
 */
final class ShaderFileLoader extends SynchronousAssetLoader<JsonValue, ShaderFileLoader.Parameters> {

    static final class Parameters extends AssetLoaderParameters<JsonValue> {
    }

    private final boolean material;

    /** {@code material}: material files, else shader files. */
    ShaderFileLoader(FileHandleResolver resolver, boolean material) {
        super(resolver);
        this.material = material;
    }

    /** Registers the loaders for {@code .shader.json} and {@code .material.json}. */
    static void register(AssetManager manager, FileHandleResolver resolver) {
        manager.setLoader(JsonValue.class, ".shader.json", new ShaderFileLoader(resolver, false));
        manager.setLoader(JsonValue.class, ".material.json", new ShaderFileLoader(resolver, true));
    }

    @Override
    public JsonValue load(AssetManager manager, String fileName, FileHandle file, Parameters parameters) {
        JsonValue root = new JsonReader().parse(file);
        List<String> problems = new ArrayList<>();
        if (material) {
            ShaderFiles.material(fileName, root, fileName, problems);
        } else {
            ShaderFiles.shader(fileName, root, fileName, problems);
        }
        if (!problems.isEmpty()) {
            throw new AssetLoadException("Invalid " + (material ? "material" : "shader") + " file " + fileName,
                    problems);
        }
        return root;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Array<AssetDescriptor> getDependencies(String fileName, FileHandle file, Parameters parameters) {
        return null;
    }
}
