// Ember3D built-in shader ember.scroll, fragment stage (F3-016): scrolling textures for lava, conveyors and rivers.
// The glTF material's textures and the shader's own texture move by speed UV units per second; a mesh without
// texture coordinates gets the texture projected from world space (textureScale metres per repeat). PBR (toon = 0)
// or cartoon (toon = 1) light; emissionStrength adds the textured colour as light of its own.
#ifdef textureFlag
#ifndef v_diffuseUV
#define v_diffuseUV (v_texCoord0 + u_speed * u_time)
#endif
#ifndef v_emissiveUV
#define v_emissiveUV (v_texCoord0 + u_speed * u_time)
#endif
#ifndef v_normalUV
#define v_normalUV (v_texCoord0 + u_speed * u_time)
#endif
#endif
#define EMBER_DIFFUSE_TERM(NdotL) mix((NdotL), ember_toonBands((NdotL), 3.0, 0.05), u_toon)
#define EMBER_SPECULAR_TERM(x) mix((x), ember_toonStep((x), 0.6), u_toon)
#define EMBER_SHADOW_TERM(s) mix((s), mix(0.35, 1.0, step(0.5, (s))), u_toon)
#include "ember/toon.glsl"
#include "ember/uv.glsl"

void main()
{
#ifdef textureFlag
	vec2 uv = v_texCoord0;
#else
#ifdef unlitFlag
	vec3 n = vec3(0.0, 1.0, 0.0);
#else
	vec3 n = getNormal();
#endif
	vec2 uv = ember_projectedUV(v_position, n) / max(u_textureScale, 0.001);
#endif
	// texture parameters keep their own wrap mode: fract() repeats the texture whatever it is
	vec4 baseColor = getBaseColor() * SRGBtoLINEAR(texture2D(u_texture, fract(ember_scrollUV(uv, u_speed))));
	vec3 color = ember_pbrColor(baseColor) + baseColor.rgb * u_emissionStrength;
	ember_writeColor(color, baseColor);
}
