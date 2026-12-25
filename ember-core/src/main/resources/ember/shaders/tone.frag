// Ember3D internal post effect "ember.tone" (F3-153): exposure, tone mapping and the table of colours. What comes
// in may be brighter than white, what goes out is a picture for the screen.

#include "ember/exposure.glsl"
#include "ember/tone_curves.glsl"

#ifdef EMBER_LOW_POLY
#include "ember/fog_over.glsl"
#endif

varying vec2 v_uv;

#ifdef EMBER_LOW_POLY
// Two reads, with the texture's own filter between red and green.
vec3 ember_lookUp(vec3 c)
{
	float b = c.b * 31.0;
	float slice = floor(b);
	vec2 at = vec2((c.r * 31.0 + 0.5) / 1024.0, (c.g * 31.0 + 0.5) / 32.0);
	return mix(texture(u_table, at + vec2(slice / 32.0, 0.0)).rgb,
			texture(u_table, at + vec2(min(slice + 1.0, 31.0) / 32.0, 0.0)).rgb, b - slice);
}
#else
vec3 ember_entry(ivec3 at)
{
	return texelFetch(u_table, ivec2(at.r + 32 * at.b, at.g), 0).rgb;
}

// Between the eight nearest entries of the table, whatever filter its texture has.
vec3 ember_lookUp(vec3 c)
{
	vec3 at = c * 31.0;
	ivec3 a = ivec3(floor(at));
	ivec3 b = min(a + 1, ivec3(31));
	vec3 t = at - floor(at);
	vec3 low = mix(mix(ember_entry(a), ember_entry(ivec3(b.r, a.gb)), t.r),
			mix(ember_entry(ivec3(a.r, b.g, a.b)), ember_entry(ivec3(b.rg, a.b)), t.r), t.g);
	vec3 high = mix(mix(ember_entry(ivec3(a.rg, b.b)), ember_entry(ivec3(b.r, a.g, b.b)), t.r),
			mix(ember_entry(ivec3(a.r, b.gb)), ember_entry(b), t.r), t.g);
	return mix(low, high, t.b);
}
#endif

void main()
{
	vec3 light = ember_toLight(texture(u_source, v_uv).rgb);
#ifdef EMBER_LOW_POLY
	light = ember_fogOver(light, v_uv);   // F3-167
#endif
	light = min(light * ember_exposure(), vec3(10000.0));
	vec3 c = max(1.0 - u_neutral - u_filmic, 0.0) * min(light, vec3(1.0));
	if (u_neutral > 0.0) {
		c += u_neutral * ember_neutral(light);
	}
	if (u_filmic > 0.0) {
		c += u_filmic * ember_filmic(light);
	}
	c = clamp(ember_toScreen(c), 0.0, 1.0);
	if (u_tableShare > 0.0) {
		c = mix(c, ember_lookUp(c), u_tableShare);
	}
	out_FragColor = vec4(c, 1.0);
}
