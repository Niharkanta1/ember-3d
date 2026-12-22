package dev.ember3d.editor;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import dev.ember3d.core.Log;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The thumbnails of the open project (F3-106): made on a thread of their own, only of assets that are in view, and
 * given to the graphics card one a frame.
 */
final class Thumbnails {

    private static final Log LOG = Log.get("editor");

    private static final class Thumb {
        Texture texture;
        AssetIndex of;      // the state of the files that it was asked for
        String problem;
    }

    private record Ready(String id, AssetIndex of, BufferedImage picture, String problem) {
    }

    private final Map<String, Thumb> thumbs = new HashMap<>();
    private final Queue<Ready> ready = new ConcurrentLinkedQueue<>();
    private ExecutorService worker;
    private ThumbnailMaker maker;
    private volatile AssetIndex index;

    /** Goes on with changed files; the pictures there are stay until they have been looked at again. */
    void follow(AssetIndex now, Path folder) {
        index = now;
        maker = new ThumbnailMaker(now, folder);
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(code -> {
                Thread thread = new Thread(code, "editor-thumbnails");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
        }
    }

    /** Once a frame. */
    void upload() {
        Ready next = ready.poll();
        while (next != null && next.of() != index) {
            next = ready.poll();   // of files that have changed since
        }
        if (next == null) {
            return;
        }
        Thumb thumb = thumbs.computeIfAbsent(next.id(), id -> new Thumb());
        thumb.problem = next.problem();
        if (thumb.texture != null) {
            thumb.texture.dispose();
            thumb.texture = null;
        }
        if (next.picture() != null) {
            Pixmap pixmap = pixmap(next.picture());
            thumb.texture = new Texture(pixmap);
            thumb.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            pixmap.dispose();
        }
    }

    private static Pixmap pixmap(BufferedImage from) {
        Pixmap out = new Pixmap(from.getWidth(), from.getHeight(), Pixmap.Format.RGBA8888);
        ByteBuffer to = out.getPixels();
        for (int argb : from.getRGB(0, 0, from.getWidth(), from.getHeight(), null, 0, from.getWidth())) {
            to.putInt(argb << 8 | argb >>> 24);
        }
        to.flip();
        return out;
    }

    /** The picture of an asset that is in view; null while it is made, or when it has none. */
    Texture of(AssetInfo asset) {
        if (!ThumbnailMaker.shows(asset.type()) || asset.isMissing()) {
            return null;
        }
        Thumb thumb = thumbs.computeIfAbsent(asset.id(), id -> new Thumb());
        if (thumb.of != index) {
            thumb.of = index;
            AssetIndex asked = index;
            ThumbnailMaker by = maker;
            worker.execute(() -> make(asked, by, asset));
        }
        return thumb.texture;
    }

    private void make(AssetIndex asked, ThumbnailMaker by, AssetInfo asset) {
        if (asked != index) {
            return;
        }
        BufferedImage picture = null;
        String problem = null;
        try {
            picture = by.picture(asset);
        } catch (IOException | RuntimeException e) {
            problem = e.getMessage() == null ? e.toString() : e.getMessage();
            LOG.debug("No thumbnail of " + asset.id() + ": " + problem);
        }
        ready.add(new Ready(asset.id(), asked, picture, problem));
    }

    /** Why an asset has no picture, or null. */
    String problem(String id) {
        Thumb thumb = thumbs.get(id);
        return thumb == null ? null : thumb.problem;
    }

    /** How many have a picture now. */
    int count() {
        return (int) thumbs.values().stream().filter(t -> t.texture != null).count();
    }

    void clear() {
        index = null;
        maker = null;
        ready.clear();
        thumbs.values().stream().filter(t -> t.texture != null).forEach(t -> t.texture.dispose());
        thumbs.clear();
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
    }
}
