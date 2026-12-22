// Ember3D shader chunk "ember/terrain.glsl" (F3-113): the colour of a landscape, fragment stage. Up to four layers
// mixed by the vertex colour, each a colour times a texture laid over the ground from above, metres wide; steep ground
// takes one of them (u_steep: its number from 1, 0 for none; from and to, as 1 - cosine of the slope).
#include "ember/material.glsl"

vec3 ember_terrainColor(float up)
{
#ifdef colorFlag
	vec4 w = v_color;
#else
	vec4 w = vec4(1.0, 0.0, 0.0, 0.0);
#endif
	float k = u_steep.x > 0.5 ? smoothstep(u_steep.y, u_steep.z, 1.0 - up) : 0.0;
	vec4 one = vec4(1.0) - min(abs(vec4(1.0, 2.0, 3.0, 4.0) - vec4(u_steep.x)), vec4(1.0));
	w = mix(w, one, k);
	vec2 at = v_position.xz;
	vec3 c = pow(texture2D(u_layer0, at / u_metres.x).rgb * u_color0.rgb, vec3(2.2)) * w.x;
	c += pow(texture2D(u_layer1, at / u_metres.y).rgb * u_color1.rgb, vec3(2.2)) * w.y;
	c += pow(texture2D(u_layer2, at / u_metres.z).rgb * u_color2.rgb, vec3(2.2)) * w.z;
	c += pow(texture2D(u_layer3, at / u_metres.w).rgb * u_color3.rgb, vec3(2.2)) * w.w;
#ifndef GL_ES
	// An editor's help (u_guides: metres between lines of equal height; 1 - cosine from which ground is too steep).
	if (u_guides.y > 0.0) {
		c = mix(c, vec3(0.9, 0.12, 0.06), 0.55 * step(u_guides.y, 1.0 - up));
	}
	if (u_guides.x > 0.0) {
		float h = v_position.y / u_guides.x;
		float line = abs(fract(h - 0.5) - 0.5) / max(fwidth(h), 0.0001);
		c = mix(c, c * 0.25, 1.0 - smoothstep(0.6, 1.4, line));
	}
#endif
	return c;
}
