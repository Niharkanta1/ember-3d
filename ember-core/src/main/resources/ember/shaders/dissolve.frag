// Ember3D built-in shader ember.dissolve, fragment stage (F3-016): PBR (toon = 0) or cartoon (toon = 1) lighting;
// fragments whose noise value (in the model's own space) is below amount are discarded, and a band of edgeWidth
// above it glows in edgeColor * edgeStrength. amount 0 shows the whole model, 1 none of it.
#define EMBER_DIFFUSE_TERM(NdotL) mix((NdotL), ember_toonBands((NdotL), 3.0, 0.05), u_toon)
#define EMBER_SPECULAR_TERM(x) mix((x), ember_toonStep((x), 0.6), u_toon)
#define EMBER_SHADOW_TERM(s) mix((s), mix(0.35, 1.0, step(0.5, (s))), u_toon)
#include "ember/toon.glsl"
#include "ember/noise.glsl"

varying vec3 v_localPosition;

void main()
{
	vec3 q = v_localPosition * u_noiseScale;
	float n = (ember_valueNoise3(q) + 0.5 * ember_valueNoise3(q * 2.03 + vec3(17.0, 31.0, 7.0))) / 1.5;
	float amount = clamp(u_amount, 0.0, 1.0);
	if (n < amount) {
		discard;
	}
	float edge = step(0.0001, amount) * (1.0 - step(amount + u_edgeWidth, n));
	vec4 baseColor = getBaseColor();
	vec3 color = mix(ember_pbrColor(baseColor), u_edgeColor.rgb * u_edgeStrength, edge);
	ember_writeColor(color, baseColor);
}
