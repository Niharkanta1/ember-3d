// Ember3D built-in shader ember.emissive, fragment stage (F3-011): PBR (toon = 0) or cartoon (toon = 1) lighting plus
// an emission colour, texture and strength, which the glow post effect (I3-140) picks up.
#define EMBER_DIFFUSE_TERM(NdotL) mix((NdotL), ember_toonBands((NdotL), 3.0, 0.05), u_toon)
#define EMBER_SPECULAR_TERM(x) mix((x), ember_toonStep((x), 0.6), u_toon)
#define EMBER_SHADOW_TERM(s) mix((s), mix(0.35, 1.0, step(0.5, (s))), u_toon)
#include "ember/toon.glsl"

void main()
{
	vec4 baseColor = getBaseColor();
	vec3 color = ember_pbrColor(baseColor);
#ifdef textureFlag
	vec2 uv = v_texCoord0;
#else
	vec2 uv = vec2(0.5);
#endif
	color += u_emission.rgb * texture2D(u_emissionTexture, uv).rgb * u_emissionStrength;
	ember_writeColor(color, baseColor);
}
