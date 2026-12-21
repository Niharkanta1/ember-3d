package dev.ember3d.nav;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.BuiltTile;
import dev.ember3d.nav.internal.DetourMesh;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * A navmesh as bytes, so a level's mesh is built once and loaded in a few milliseconds. Reading and writing files is
 * the caller's; the bytes are the same on every device.
 */
@PublicApi
public final class NavMeshBytes {

    /** "E3NM". */
    private static final int MAGIC = 'E' | '3' << 8 | 'N' << 16 | 'M' << 24;
    private static final int VERSION = 2;
    /** Magic, version, the hashes of the settings and the input, the checksum of what follows. */
    private static final int HEADER = 4 + 4 + 8 + 8 + 8;
    /** The bounds and the number of tiles. */
    private static final int PREFIX = 6 * 4 + 4;

    /** Where the input's hash is. */
    private static final int INPUT_HASH = 4 + 4 + 8;
    private static final Log LOG = Log.get("nav");

    private NavMeshBytes() {
    }

    public static byte[] write(NavMesh mesh) {
        return write(mesh, 0L);
    }

    /** As {@link #write(NavMesh)}, with the input the mesh was built from noted, for {@link #readBaked}. */
    public static byte[] write(NavMesh mesh, NavInput builtFrom) {
        return write(mesh, builtFrom.hash());
    }

    private static byte[] write(NavMesh mesh, long inputHash) {
        DetourMesh from = mesh.detour();
        List<byte[]> tiles = new ArrayList<>();
        int size = HEADER + PREFIX;
        for (int i = 0; i < from.slots(); i++) {
            byte[] tile = from.write(i);
            if (tile != null) {
                tiles.add(tile);
                size += tile.length;
            }
        }
        byte[] bytes = new byte[size];
        ByteBuffer out = ByteBuffer.wrap(bytes, HEADER, size - HEADER).order(ByteOrder.LITTLE_ENDIAN);
        BoundingBox bounds = mesh.bounds(new BoundingBox());
        out.putFloat(bounds.min.x).putFloat(bounds.min.y).putFloat(bounds.min.z);
        out.putFloat(bounds.max.x).putFloat(bounds.max.y).putFloat(bounds.max.z);
        out.putInt(tiles.size());
        for (byte[] tile : tiles) {
            out.put(tile);
        }
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(MAGIC).putInt(VERSION).putLong(mesh.settingsHash()).putLong(inputHash).putLong(checksum(bytes));
        return bytes;
    }

    /**
     * @param expected the settings the game would build it with
     * @throws NavMeshFormatException if the bytes are not a navmesh, are damaged, or were built with other settings
     */
    public static NavMesh read(byte[] bytes, NavMeshSettings expected) {
        NavMeshSettings settings = expected.checked();
        if (bytes.length < HEADER + PREFIX) {
            throw new NavMeshFormatException("Not a navmesh: only " + bytes.length + " bytes");
        }
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (in.getInt() != MAGIC) {
            throw new NavMeshFormatException("Not a navmesh: the bytes do not start with E3NM");
        }
        int version = in.getInt();
        if (version != VERSION) {
            throw new NavMeshFormatException("Navmesh format " + version + ", but this engine reads " + VERSION
                    + ": build the mesh again");
        }
        long found = in.getLong();
        if (found != settings.hash()) {
            throw new NavMeshFormatException("The navmesh was built with other settings (expected "
                    + Long.toHexString(settings.hash()) + ", found " + Long.toHexString(found)
                    + "): build the mesh again");
        }
        in.getLong();   // the input's
        if (in.getLong() != checksum(bytes)) {
            throw new NavMeshFormatException("The navmesh is damaged: its checksum does not match");
        }
        try {
            return tiles(in, settings);
        } catch (IOException | RuntimeException e) {
            throw new NavMeshFormatException("The navmesh's tiles cannot be read", e);
        }
    }

    /**
     * A mesh baked by the asset tools ({@code bakeNavMeshes}), or null if it no longer fits: the level or the settings
     * have changed since, or the bytes cannot be read. The log says which; build the mesh from the input then.
     *
     * @param level the level's input as it is now ({@link NavLevelInput#add})
     */
    public static NavMesh readBaked(byte[] bytes, NavMeshSettings expected, NavInput level) {
        NavMesh mesh;
        try {
            mesh = read(bytes, expected);
        } catch (NavMeshFormatException e) {
            LOG.warn("The baked navmesh is not used: " + e.getMessage() + " (run bakeNavMeshes)");
            return null;
        }
        long found = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(INPUT_HASH);
        long now = level.hash();
        if (found != now) {
            LOG.warn("The baked navmesh is not used: the level has changed since it was baked (expected "
                    + Long.toHexString(now) + ", found " + Long.toHexString(found) + "; run bakeNavMeshes)");
            mesh.dispose();
            return null;
        }
        return mesh;
    }

    private static NavMesh tiles(ByteBuffer in, NavMeshSettings settings) throws IOException {
        BoundingBox bounds = new BoundingBox();
        bounds.min.set(in.getFloat(), in.getFloat(), in.getFloat());
        bounds.max.set(in.getFloat(), in.getFloat(), in.getFloat());
        int count = in.getInt();
        if (!settings.tiled()) {
            return new NavMesh(settings, bounds, DetourMesh.solo(count == 0 ? null : DetourMesh.read(in)));
        }
        NavMesh mesh = new NavMesh(settings, bounds);
        NavTileData data = new NavTileData();
        for (int i = 0; i < count; i++) {
            BuiltTile tile = DetourMesh.read(in);
            data.fill(tile, DetourMesh.tileX(tile), DetourMesh.tileZ(tile), 0, false, mesh.settingsHash());
            mesh.addTile(data);
        }
        return mesh;
    }

    private static long checksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, HEADER, bytes.length - HEADER);
        return crc.getValue();
    }
}
