package dev.ember3d.data;

import dev.ember3d.core.PublicApi;

/**
 * What is solid of a piece of ground made of many parts, such as a chunk of a tile map (F3-109), in its entity's space.
 *
 * @param boxes six numbers a box: its centre x, y, z and half its size along each axis
 * @param vertices x, y, z of the corners of the triangles
 * @param indices three corners a triangle, counter-clockwise seen from outside
 */
@PublicApi
public record SolidParts(float[] boxes, float[] vertices, int[] indices) {

    public boolean isEmpty() {
        return boxes.length == 0 && indices.length == 0;
    }
}
