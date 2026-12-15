package dev.ember3d.app;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.assets.AssetWatcher;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Log;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Hot reload driver (dev builds, F-008, I-150): once per frame, on the render thread, takes the changed files from the
 * {@link AssetWatcher}, reloads the affected assets, publishes {@link AssetReloaded}, applies changed input bindings
 * and restarts the current scene after a map change that the scene did not handle.
 */
final class HotReload {

    private static final Log LOG = Log.get("hotreload");

    private final AssetWatcher watcher;
    private final GdxAssets assets;
    private final SceneManager scenes;
    private final DefaultEventBus events;
    private final DefaultInput input;
    private final String inputBindings;
    private final Set<String> changed = new LinkedHashSet<>();

    HotReload(AssetWatcher watcher, GdxAssets assets, SceneManager scenes, DefaultEventBus events, DefaultInput input,
            String inputBindings) {
        this.watcher = watcher;
        this.assets = assets;
        this.scenes = scenes;
        this.events = events;
        this.input = input;
        this.inputBindings = inputBindings;
    }

    /** Returns true when something was reloaded (the frame was long). */
    boolean step() {
        watcher.drainChanges(changed::add);
        if (changed.isEmpty()) {
            return false;
        }
        Set<AssetManifest.Entry> entries = new LinkedHashSet<>();
        boolean manifestChanged = false;
        for (String path : changed) {
            if (path.equals(assets.manifest().source())) {
                manifestChanged = true;
                continue;
            }
            List<AssetManifest.Entry> affected = assets.entriesForChange(path);
            if (affected.isEmpty()) {
                LOG.debug(path + " changed; no loaded asset uses it");
            }
            entries.addAll(affected);
        }
        changed.clear();
        boolean added = manifestChanged && addEntries();   // after the others, so a new file is not loaded twice
        if (entries.isEmpty()) {
            return added;
        }
        List<AssetReloaded> reloaded = assets.reload(entries, events::queue);
        boolean restart = false;
        for (AssetReloaded event : reloaded) {
            events.queue(event);
            if (event.id().equals(inputBindings)) {
                applyBindings(event);
            }
            Scene scene = scenes.current();
            try {
                boolean handled = scene != null && scene.onAssetReloaded(event);
                restart |= !handled && event.type().equals(AssetManifest.Type.MAP.manifestName());
            } catch (RuntimeException e) {   // a mistake in the file must not end the dev run (F3-058)
                LOG.error(scene.getClass().getSimpleName() + " could not take over " + event.id() + "; restarting it", e);
                restart = true;
            }
        }
        if (!reloaded.isEmpty() && scenes.isBroken()) {
            restart = true;   // a scene whose restart failed tries again after any fix
        }
        if (restart && scenes.canRestart()) {
            LOG.info("Restarting the current scene for the changed map");
            scenes.restart();
        }
        return added || !reloaded.isEmpty();
    }

    /** Takes over new entries of the saved manifest (F3-056); other changes to it still need a restart. */
    private boolean addEntries() {
        AssetManifest newer;
        try {
            newer = assets.readManifest();
        } catch (RuntimeException e) {
            LOG.error("Hot reload of " + assets.manifest().source() + " failed; keeping the old one: " + e.getMessage());
            return false;
        }
        for (AssetManifest.Entry entry : assets.manifest().entries()) {
            if (!entry.equals(newer.find(entry.id()))) {
                LOG.warn("Entries of " + newer.source() + " were changed or removed (" + entry.id()
                        + "); restart the game to apply that");
                break;
            }
        }
        List<AssetManifest.Entry> added = assets.addEntries(newer, events::queue);
        for (AssetManifest.Entry entry : added) {
            LOG.info("New asset " + entry.id() + " (" + entry.path() + ")");
        }
        return !added.isEmpty();
    }

    private void applyBindings(AssetReloaded event) {
        try {
            input.setBindings(InputBindings.parse(assets.get(event.id(), JsonValue.class), event.path()));
        } catch (RuntimeException e) {
            LOG.error("Hot reload of " + event.id() + ": invalid input bindings; keeping the old ones: "
                    + e.getMessage());
        }
    }
}
