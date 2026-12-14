package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;

/**
 * A door socket of a {@link RoomModule} (F3-035): the outer cell edge where a door can join the room to a
 * neighbour, in the module's own frame.
 *
 * @param index the socket's index in the module, in file order
 * @param cellX the module cell the socket belongs to, along +X
 * @param cellZ the module cell, along +Z
 * @param side  the cell's side the socket is on ({@link RoomGrid#PLUS_Z} ...)
 * @param tag   the socket's tag ({@code "door"}, ...); sockets join when the generator's rules say their tags fit
 * @param width the opening's width in metres, or 0 when not given
 * @param node  the glTF node's name ({@code Level.find(node)} gives its marker entity once loaded)
 */
@PublicApi
public record RoomSocket(int index, int cellX, int cellZ, int side, String tag, float width, String node) {
}
