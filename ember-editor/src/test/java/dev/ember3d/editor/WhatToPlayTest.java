package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.EmbeddedTools.PlayedScene;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which map F5 plays, and how the Game panel names the scenes (F3-108). */
class WhatToPlayTest {

    private static final List<String> USED = List.of("map.last", "map.before");

    @Test
    void theOpenMapThenTheLastOneThenTheStartMap() {
        assertThat(PlayRequest.map(false, "map.start", "map.open", USED)).isEqualTo("map.open");
        assertThat(PlayRequest.map(false, "map.start", null, USED)).isEqualTo("map.last");
        assertThat(PlayRequest.map(false, "map.start", null, List.of())).isEqualTo("map.start");
        assertThat(PlayRequest.map(false, null, null, List.of())).isNull();
    }

    @Test
    void theStartMapWhenItIsAlwaysWanted() {
        assertThat(PlayRequest.map(true, "map.start", "map.open", USED)).isEqualTo("map.start");
        assertThat(PlayRequest.map(true, null, "map.open", USED)).as("there is none").isEqualTo("map.open");
    }

    @Test
    void theLineNamesTheScenesAndTheirMaps() {
        assertThat(GamePanel.line(List.of(new PlayedScene("YardScene", List.of("map.yard")),
                new PlayedScene("TitleScene", List.of())))).isEqualTo("YardScene (map.yard) < TitleScene");
        assertThat(GamePanel.line(List.of(new PlayedScene("RunScene", List.of("room.a", "room.b", "room.c")))))
                .isEqualTo("RunScene (room.a and 2 more)");
    }
}
