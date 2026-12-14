package dev.ember3d.spike.s308;

/**
 * Spike S3-08 (throwaway): one room module. Its footprint in cells, its role ({@code start}, {@code normal},
 * {@code boss}, {@code treasure}), its prop count, and its sockets as (cell i, cell j, side). The model asset ID is
 * the module ID.
 */
final class RoomModule {

    final String id;
    final int width;
    final int depth;
    final String tag;
    final int props;
    final int[][] sockets;

    RoomModule(String id, int width, int depth, String tag, int props, int[][] sockets) {
        this.id = id;
        this.width = width;
        this.depth = depth;
        this.tag = tag;
        this.props = props;
        this.sockets = sockets;
    }
}
