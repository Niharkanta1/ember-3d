package dev.ember3d.assets.internal;

import com.badlogic.gdx.assets.AssetDescriptor;
import com.badlogic.gdx.assets.AssetLoaderParameters;
import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.assets.loaders.SynchronousAssetLoader;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Array;

/** Loads {@code shader} manifest entries as UTF-8 text (F-035). */
final class TextLoader extends SynchronousAssetLoader<String, TextLoader.Parameters> {

    static final class Parameters extends AssetLoaderParameters<String> {
    }

    TextLoader(FileHandleResolver resolver) {
        super(resolver);
    }

    @Override
    public String load(AssetManager manager, String fileName, FileHandle file, Parameters parameters) {
        return file.readString("UTF-8");
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Array<AssetDescriptor> getDependencies(String fileName, FileHandle file, Parameters parameters) {
        return null;
    }
}
