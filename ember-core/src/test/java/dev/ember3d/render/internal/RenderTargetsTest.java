package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.render.MultisampleTextures;
import java.lang.reflect.Proxy;
import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The scene with several samples of each pixel (F3-158): made when asked for, and nothing of it is left over. */
class RenderTargetsTest {

    private final Set<String> alive = new HashSet<>();
    private final MultisampleTextures textures = (samples, format, width, height) -> { };
    private int next = 1;
    private int most = 8;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        GL30 gl = (GL30) Proxy.newProxyInstance(GL30.class.getClassLoader(), new Class<?>[] {GL30.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.startsWith("glGen") && method.getReturnType() == int.class) {
                        alive.add(name.substring(5) + next);
                        return next++;
                    } else if (name.startsWith("glDelete") && args.length == 1 && args[0] instanceof Integer id && id != 0) {
                        assertThat(alive.remove(name.substring(8) + id)).as(name + " of what there is").isTrue();
                    } else if (name.equals("glCheckFramebufferStatus")) {
                        return GL20.GL_FRAMEBUFFER_COMPLETE;
                    } else if (name.equals("glGetIntegerv")) {
                        ((IntBuffer) args[1]).put(0, most);
                    }
                    return method.getReturnType() == int.class ? 0 : method.getReturnType() == boolean.class ? false
                            : null;
                });
        Gdx.graphics = new MockGraphics() {
            @Override
            public boolean isGL30Available() {
                return true;
            }
        };
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.gl30 = gl;
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
    }

    @Test
    void theSamplesCanChangeAndNothingIsLeftOver() {
        RenderTargets targets = new RenderTargets(true);
        targets.use(targets.scene, 640, 360);
        int plain = alive.size();

        Multisampled four = targets.multi(4, textures);
        assertThat(four.samples).isEqualTo(4);
        assertThat(targets.count()).isEqualTo(2);
        int withFour = alive.size();
        assertThat(targets.multi(4, textures)).as("the same one is used again").isSameAs(four);

        assertThat(targets.multi(2, textures).samples).isEqualTo(2);
        assertThat(alive).as("the one with four is gone").hasSize(withFour);
        targets.use(targets.scene, 800, 450);
        assertThat(targets.multi(2, textures).width).isEqualTo(800);
        assertThat(alive).hasSize(withFour);

        for (int i = 0; i < 4; i++) {
            targets.use(targets.scene, 800, 450);
            assertThat(targets.multi(1, textures)).isNull();
            targets.endFrame();
        }
        assertThat(alive).as("one sample needs none").hasSize(plain);
        assertThat(targets.count()).isEqualTo(1);

        targets.multi(4, textures);
        targets.dispose();
        assertThat(alive).isEmpty();
    }

    @Test
    void thereIsOneSampleWhereThePlatformHasNoMore() {
        RenderTargets targets = new RenderTargets(true);
        targets.use(targets.scene, 640, 360);
        int plain = alive.size();
        assertThat(targets.multi(4, null)).as("Android").isNull();
        most = 2;
        assertThat(targets.multi(4, textures)).as("a card that can do two").isNull();
        assertThat(alive).hasSize(plain);
        targets.dispose();
    }
}
