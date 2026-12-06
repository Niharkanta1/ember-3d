package dev.ember3d.demo.arena;

import dev.ember3d.collision.Collider;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;

/**
 * The hand-made arena (F3-033): a 24 x 24 m room of KayKit "Prototype Bits" pieces. Floor tiles and the outer walls
 * are instanced; cover blocks, pillars and barrels are drawn one by one with outlines. Every solid piece gets a planar
 * box collider. Enemies come in at four gates, one in the middle of each wall. No GL: tests build it into a plain
 * world.
 */
final class ArenaLayout {

    /** Half the room's size, metres: the floor runs from -12 to 12 on x and z. */
    static final float HALF = 12f;
    /** Wall height, metres (the KayKit wall at half height, so the camera sees over it). */
    static final float WALL_HEIGHT = 2f;
    /** Gates: x, z pairs, just inside the walls. */
    static final float[] GATES = {0f, -10.5f, 0f, 10.5f, -10.5f, 0f, 10.5f, 0f};
    /** Cover: 2 x 2 x 2 m blocks, x, z centres, in four L shapes around the middle. */
    static final float[][] BLOCKS = {{-6f, -6f}, {-4f, -6f}, {6f, 6f}, {4f, 6f}, {-6f, 6f}, {-6f, 4f}, {6f, -6f},
        {6f, -4f}};
    /** 1 x 1 m pillars, 2.4 m high, between the gates and the middle. */
    static final float[][] PILLARS = {{0f, -5f}, {0f, 5f}, {-5f, 0f}, {5f, 0f}};
    /** 1 m barrels in the corners. */
    static final float[][] BARRELS = {{-9f, -9f}, {9f, 9f}, {-9f, 9f}, {9f, -9f}, {-8f, -9.5f}, {8.5f, 8f}};
    /** Where the player starts. */
    static final float START_X = 0f;
    static final float START_Z = 0f;

    private ArenaLayout() {
    }

    /** Adds the room's models and colliders to the world. */
    static void build(World world) {
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                piece(world, "model.floor", -HALF + 2f + x * 4f, -0.5f, -HALF + 2f + z * 4f, 0f, 1f, 1f, true);
            }
        }
        for (int i = 0; i < 6; i++) {
            float along = -HALF + 2f + i * 4f;
            float h = WALL_HEIGHT / 4f;
            piece(world, "model.wall", along, 0f, -HALF - 0.5f, 0f, 1f, h, true);
            piece(world, "model.wall", along, 0f, HALF + 0.5f, 0f, 1f, h, true);
            piece(world, "model.wall", -HALF - 0.5f, 0f, along, 90f, 1f, h, true);
            piece(world, "model.wall", HALF + 0.5f, 0f, along, 90f, 1f, h, true);
        }
        float outer = HALF + 1f;
        box(world, 0f, -HALF - 0.5f, outer, 0.5f, WALL_HEIGHT);
        box(world, 0f, HALF + 0.5f, outer, 0.5f, WALL_HEIGHT);
        box(world, -HALF - 0.5f, 0f, 0.5f, outer, WALL_HEIGHT);
        box(world, HALF + 0.5f, 0f, 0.5f, outer, WALL_HEIGHT);
        for (int i = 0; i < BLOCKS.length; i++) {
            float[] b = BLOCKS[i];
            int e = piece(world, i % 2 == 0 ? "model.block" : "model.block.b", b[0], 0f, b[1], 0f, 0.5f, 0.5f,
                    false);
            collider(world, e, 2f, 2f, 2f);   // scaled by 0.5 with the model: 2 x 2 m
        }
        for (float[] p : PILLARS) {
            int e = piece(world, "model.pillar", p[0], 0f, p[1], 0f, 1f, 0.6f, false);
            collider(world, e, 0.5f, 0.5f, 2.4f);
        }
        for (float[] b : BARRELS) {
            int e = piece(world, "model.barrel", b[0], 0.5f, b[1], 0f, 1f, 1f, false);
            Collider c = collider(world, e, 0.45f, 0.45f, 1f);
            c.minY = -0.5f;   // the barrel's origin is its centre
            c.maxY = 0.5f;
        }
    }

    private static int piece(World world, String asset, float x, float y, float z, float yaw, float scale,
            float scaleY, boolean instanced) {
        int e = world.create();
        Transform t = world.add(e, new Transform());
        t.teleport(x, y, z);
        t.setRotation(yaw, 0f, 0f);
        t.scale.set(scale, scaleY, scale);
        Model m = world.add(e, new Model(asset));
        m.instanced = instanced;
        if (!instanced) {
            world.add(e, new Outline()).width = 2.5f;
        }
        return e;
    }

    /** A collider-only box (the walls' one box per side), centred at (x, z). */
    private static void box(World world, float x, float z, float halfX, float halfZ, float height) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        collider(world, e, halfX, halfZ, height);
    }

    private static Collider collider(World world, int e, float halfX, float halfZ, float height) {
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        c.maxY = height;
        return c;
    }
}
