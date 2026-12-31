package dev.ember3d.land;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.terrain.Terrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Makes the far view of a land from its maps (F3-184), for tools: the editor's <i>Bake</i> and {@code gradlew
 * bakeLand}. All maps with their terrains must be loaded. Nothing is drawn, so no window is needed.
 */
@PublicApi
public final class LandBaker implements LandFar.Colours {

    /** Metres from one height of the far view to the next, unless a tool says otherwise (spike S3-15). */
    public static final float METRES = 16f;
    private static final Log LOG = Log.get("land");
    /** A lake from far away, in linear light. */
    private static final Color WATER = new Color(0.05f, 0.16f, 0.22f, 1f);

    private final Assets assets;
    private final Function<String, byte[]> pictures;
    private final Map<String, Color> textures = new HashMap<>();
    private final Color one = new Color();

    /** @param pictures reads the PNG or JPEG file of a texture asset; may throw {@code GdxRuntimeException} */
    public LandBaker(Assets assets, Function<String, byte[]> pictures) {
        this.assets = assets;
        this.pictures = pictures;
    }

    /**
     * Makes it.
     *
     * @param land read without its far view
     * @throws IllegalArgumentException if a piece is not loaded, wrong or does not fit the others, naming it
     */
    public LandFar bake(Land land) {
        Terrain[] pieces = new Terrain[land.across() * land.down()];
        for (int i = 0; i < pieces.length; i++) {
            String map = land.map(i % land.across(), i / land.across());
            if (map != null) {
                pieces[i] = terrain(assets, map);
                if (pieces[i].sizeX() != land.pieceSize() || pieces[i].sizeZ() != land.pieceSize()) {
                    throw new IllegalArgumentException("'" + pieces[i].asset() + "' must be " + land.pieceSize() + " m "
                            + "along each side, as the land's pieces (was " + pieces[i].sizeX() + " x "
                            + pieces[i].sizeZ() + " m)");
                }
            }
        }
        return LandFar.bake(land.across(), land.down(), pieces, METRES, this);
    }

    /**
     * The terrain of a loaded map, not placed in a world.
     *
     * @throws IllegalArgumentException if it has none that can be used
     */
    public static Terrain terrain(Assets assets, String map) {
        if (!assets.isLoaded(map)) {
            throw new IllegalArgumentException("The map '" + map + "' is not loaded");
        }
        JsonValue its = assets.get(map, JsonValue.class).get("terrain");
        String id = its == null ? null : its.getString("map", null);
        List<String> wrong = new ArrayList<>();
        Terrain out = id == null ? null : Terrain.read(assets, id, null, wrong);
        if (out == null || !wrong.isEmpty()) {
            throw new IllegalArgumentException("The map '" + map + "' has no terrain that can be used"
                    + (wrong.isEmpty() ? "" : ": " + String.join("; ", wrong)));
        }
        return out;
    }

    @Override
    public void ground(Terrain terrain, int layer, Color out) {
        terrain.layerColor(layer, one);
        out.set(linear(one.r), linear(one.g), linear(one.b), 1f);
        String texture = terrain.layerTexture(layer);
        if (texture != null) {
            Color its = textures.computeIfAbsent(texture, this::average);
            out.r *= its.r;
            out.g *= its.g;
            out.b *= its.b;
        }
    }

    @Override
    public void water(Terrain terrain, Color out) {
        out.set(WATER);
    }

    /** What a texture looks like from too far away to see it, in linear light; white if it cannot be read. */
    private Color average(String texture) {
        Pixmap picture = null;
        try {
            byte[] file = pictures.apply(texture);
            picture = new Pixmap(file, 0, file.length);
            double r = 0;
            double g = 0;
            double b = 0;
            int step = Math.max(1, Math.max(picture.getWidth(), picture.getHeight()) / 128);
            int count = 0;
            for (int y = 0; y < picture.getHeight(); y += step) {
                for (int x = 0; x < picture.getWidth(); x += step, count++) {
                    Color.rgba8888ToColor(one, picture.getPixel(x, y));
                    r += linear(one.r);
                    g += linear(one.g);
                    b += linear(one.b);
                }
            }
            return new Color((float) (r / count), (float) (g / count), (float) (b / count), 1f);
        } catch (GdxRuntimeException | IllegalArgumentException e) {
            LOG.warn("The far view has the layer's colour only: '" + texture + "' cannot be read (" + e.getMessage()
                    + ")");
            return new Color(Color.WHITE);
        } finally {
            if (picture != null) {
                picture.dispose();
            }
        }
    }

    private static float linear(float v) {
        return (float) Math.pow(v, 2.2);
    }
}
