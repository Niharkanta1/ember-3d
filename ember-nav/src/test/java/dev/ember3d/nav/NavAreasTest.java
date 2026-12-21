package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class NavAreasTest {

    @AfterEach
    void forget() {
        NavAreas.reset();
    }

    @Test
    void namesGetTheNextNumberAndKeepIt() {
        assertThat(NavAreas.find("water")).isEqualTo(NavAreas.WATER);
        assertThat(NavAreas.find("mud")).isEqualTo(-1);
        int mud = NavAreas.define("mud");
        assertThat(mud).isEqualTo(5);
        assertThat(NavAreas.define("ice")).isEqualTo(6);
        assertThat(NavAreas.define("mud")).isEqualTo(mud);
        assertThat(NavAreas.define("grass")).isEqualTo(NavAreas.GRASS);
        assertThat(NavAreas.name(mud)).isEqualTo("mud");
        assertThat(NavAreas.name(7)).isNull();
    }

    @Test
    void thirtyTwoAtMost() {
        for (int i = 5; i < NavAreas.MAX; i++) {
            assertThat(NavAreas.define("area" + i)).isEqualTo(i);
        }
        assertThatThrownBy(() -> NavAreas.define("lava")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lava").hasMessageContaining("area31");
        assertThat(NavAreas.define("area31")).isEqualTo(31);
    }
}
