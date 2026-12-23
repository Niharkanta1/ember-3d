// Ember3D internal post effect "ember.tone" (F3-153): exposure, tone mapping and the table of colours. What comes
// in may be brighter than white, what goes out is a picture for the screen.

#include "ember/exposure.glsl"

varying vec2 v_uv;

// The neutral curve of the Khronos group: colours below 0.76 stay, brighter ones are brought below 1.
vec3 ember_neutral(vec3 c)
{
	float low = min(c.r, min(c.g, c.b));
	c -= low < 0.08 ? low - 6.25 * low * low : 0.04;
	float peak = max(c.r, max(c.g, c.b));
	if (peak < 0.76) {
		return c;
	}
	float to = 1.0 - 0.0576 / (peak - 0.52);
	c *= to / peak;
	return mix(c, vec3(to), 1.0 - 1.0 / (0.15 * (peak - to) + 1.0));
}

// The film curve after Krzysztof Narkowicz's fit of ACES.
vec3 ember_filmic(vec3 c)
{
	c *= 0.6;
	return clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0);
}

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

void main()
{
	vec3 light = min(ember_toLight(texture(u_source, v_uv).rgb) * ember_exposure(), vec3(10000.0));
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
