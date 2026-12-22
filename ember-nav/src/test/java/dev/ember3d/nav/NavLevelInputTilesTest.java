package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.MeshData;
import dev.ember3d.nav.internal.MeshProbe;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tile maps as ground, walls and areas of a navmesh, and what follows a change (F3-109). */
class NavLevelInputTilesTest {

    private static final String SET = """
            { "version": 1, "groups": [
              { "name": "floor", "kind": "floor", "pieces": [ { "model": "piece" } ] },
              { "name": "pool", "kind": "floor", "nav": "water", "pieces": [ { "model": "piece" } ] },
              { "name": "gap", "kind": "floor", "nav": "ignore", "pieces": [ { "model": "piece" } ] },
              { "name": "rock", "kind": "block", "pieces": [ { "model": "piece" } ] },
              { "name": "wall", "kind": "wall", "pieces": [ { "model": "piece" } ] } ] }
            """;
    /** Twelve by six cells: a wall from top to bottom in the middle, a pool, a gap, a rock. */
    private static final String ROOMS = """
            { "version": 1, "set": "tiles.set", "storeys": [ {
              "cells": ["ffffffffffff", "fppfffffffff", "fppffffffrrf", "ffffffffffff", "fggfffffffff", "ffffffffffff"],
              "walls-z": ["......w", "......w", "......w", "......w", "......w", "......w"] } ],
              "groups": { "f": "floor", "p": "pool", "g": "gap", "r": "rock", "w": "wall" } }
            """;
    private static final String MAP = """
            { "version": 4, "objects": [], "tiles": [ { "map": "tiles.rooms", "position": [-12, 0, -6] } ] }
            """;

    @TempDir
    Path folder;
    private TestAssets game;

    @BeforeEach
    void load() throws Exception {
        start(SET);
    }

    private void start(String set) throws Exception {
        game = new TestAssets(folder, TestAssets.tower(), MAP, "tiles.set", set, "tiles.rooms", ROOMS);
        MeshData piece = new MeshData(3, 3, false);
        piece.positions[3] = 1f;
        piece.positions[8] = 1f;
        piece.indices[1] = 1;
        piece.indices[2] = 2;
        game.assets.createModel("piece", piece);
    }

    @AfterEach
    void close() {
        NavAreas.reset();
        game.world.clear();
        game.close();
    }

    private static void check(NavMesh mesh) {
        MeshProbe probe = new MeshProbe(mesh.detour());
        assertThat(probe.areaAt(-3f, 0f, 1f)).as("the floor").isEqualTo(NavAreas.GROUND);
        assertThat(probe.areaAt(-8f, 0f, -2f)).as("the pool").isEqualTo(NavAreas.WATER);
        assertThat(probe.on(-8f, 0f, 3f)).as("the gap").isFalse();
        assertThat(probe.on(8f, 0f, -1f)).as("in the rock").isFalse();
        assertThat(probe.on(8f, 3f, -1f)).as("on the rock").isFalse();
        assertThat(probe.on(0f, 0f, 1f)).as("in the wall").isFalse();
        assertThat(probe.reaches(-3f, 0f, 1f, -10f, 0f, 5f)).as("around the pool").isTrue();
        assertThat(probe.reaches(-3f, 0f, 1f, 3f, 0f, 1f)).as("through the wall").isFalse();
    }

    @Test
    void groundWallsAndAreasComeFromTheTilesOfALevelOrAMap() {
        Level level = game.load("map.yard");
        NavInput input = new NavInput();
        assertThat(new NavLevelInput(game.assets).add(level, input)).isEqualTo(input.triangleCount()).isPositive();
        check(new NavMeshBuilder(NavMeshBuilderTest.settings(0f)).build(input));

        NavInput unloaded = new NavInput();
        MapFile map = MapFile.read("map.yard", new JsonReader().parse(MAP), new ArrayList<>());
        assertThat(new NavLevelInput(game.assets).add(map, null, unloaded)).isEqualTo(input.triangleCount());
        check(new NavMeshBuilder(NavMeshBuilderTest.settings(0f)).build(unloaded));
    }

    @Test
    void theTilesOfAMeshFollowAWallThatGoes() {
        Level level = game.load("map.yard");
        TileMap rooms = level.tiles("tiles.rooms");
        NavLevelInput source = new NavLevelInput(game.assets);
        source.add(level, new NavInput());
        NavMeshSettings settings = NavMeshBuilderTest.settings(8f);
        source.setTiling(settings, null);
        NavMesh mesh = new NavMesh(settings, new BoundingBox(new Vector3(-16f, -1f, -8f), new Vector3(16f, 5f, 8f)));
        build(mesh, source, settings);
        check(mesh);

        int near = source.version(0, 0);
        int far = source.version(20, 0);
        rooms.setWall(5, 3, TileSide.PLUS_X, 0, 0);
        assertThat(source.version(0, 0)).as("not before the tiles are made again").isEqualTo(near);
        rooms.update(0L);
        assertThat(source.version(0, 0)).isNotEqualTo(near);
        assertThat(source.version(20, 0)).isEqualTo(far);
        build(mesh, source, settings);
        assertThat(new MeshProbe(mesh.detour()).reaches(-3f, 0f, 1f, 3f, 0f, 1f)).isTrue();
    }

    private static void build(NavMesh mesh, NavLevelInput source, NavMeshSettings settings) {
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavTileData tile = new NavTileData();
        for (int z = -1; z < 1; z++) {
            for (int x = -2; x < 2; x++) {
                NavInput in = new NavInput();
                if (source.tileInput(x, z, in) && builder.buildTile(in, x, z, tile)) {
                    mesh.addTile(tile);
                }
            }
        }
    }

    @Test
    void anUnknownNavWordNamesTheFile() throws Exception {
        game.close();
        start(SET.replace("\"nav\": \"water\"", "\"nav\": \"lava\""));
        Level level = game.load("map.yard");
        assertThatThrownBy(() -> new NavLevelInput(game.assets).add(level, new NavInput()))
                .isInstanceOf(LevelException.class).hasMessageContaining("tiles.rooms: nav of a tile group must be one")
                .hasMessageContaining("(was \"lava\")");
    }
}
