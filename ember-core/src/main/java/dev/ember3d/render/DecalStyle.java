package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * A kind of decal (F3-018): its texture, size, tint and lifetime, made once and passed to {@link Decals#spawn}. The
 * style is read when a decal is placed; changing it later does not change decals already placed.
 *
 * <pre>{@code
 * DecalStyle scorch = new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(20f, 2f);
 * }</pre>
 */
@PublicApi
public final class DecalStyle {

    /** The manifest ID of a {@code "texture"} asset; its alpha cuts the shape out. */
    public String texture;
    /**
     * The manifest ID of a {@code "material"} asset to draw it with instead of the plain {@link #texture} (F3-160), or
     * null: with a {@code ember.surface} material the decal is lit and has a normal, a roughness and a metal of its own,
     * as a bullet hole or a puddle needs. The material's {@code blend} should be {@code alpha}.
     */
    public String material;
    /** Width along the decal's own x axis, in metres. */
    public float width = 1f;
    /** Height along the decal's own y axis, in metres. */
    public float height = 1f;
    /** Multiplies the texture; alpha included. */
    public final Color color = new Color(Color.WHITE);
    /** Seconds the decal lasts; 0 keeps it until it is replaced or despawned. */
    public float lifetime;
    /** Seconds it fades out over at the end of its lifetime. */
    public float fadeSeconds = 1f;

    /** A one-metre white decal of this texture that lasts until replaced. */
    public DecalStyle(String texture) {
        this.texture = texture;
    }

    /** A one-metre decal drawn with this material, lit as the surfaces around it are (F3-160). */
    public static DecalStyle ofMaterial(String material) {
        DecalStyle style = new DecalStyle(null);
        style.material = material;
        return style;
    }

    /** Sets width and height, in metres. Returns this. */
    public DecalStyle setSize(float size) {
        return setSize(size, size);
    }

    /** Sets width and height, in metres. Returns this. */
    public DecalStyle setSize(float width, float height) {
        this.width = width;
        this.height = height;
        return this;
    }

    /** Sets how long decals of this style last and how long they fade at the end, in seconds. Returns this. */
    public DecalStyle setLifetime(float seconds, float fadeSeconds) {
        this.lifetime = seconds;
        this.fadeSeconds = fadeSeconds;
        return this;
    }
}
