package dev.ember3d.assets.internal;

import com.badlogic.gdx.assets.AssetDescriptor;
import com.badlogic.gdx.assets.AssetLoaderParameters;
import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.assets.loaders.SynchronousAssetLoader;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Array;

/** Loads {@code binary} manifest entries as they are (F3-099). */
final class BytesLoader extends SynchronousAssetLoader<byte[], BytesLoader.Parameters> {

    static final class Parameters extends AssetLoaderParameters<byte[]> {
    }

    BytesLoader(FileHandleResolver resolver) {
        super(resolver);
    }

    @Override
    public byte[] load(AssetManager manager, String fileName, FileHandle file, Parameters parameters) {
        return file.readBytes();
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Array<AssetDescriptor> getDependencies(String fileName, FileHandle file, Parameters parameters) {
        return null;
    }
}
