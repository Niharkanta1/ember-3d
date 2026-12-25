// Ember3D "ember/focus_half.frag" (F3-158): first step of ember.focus: the picture at half size, with how blurred
// each point is in alpha; of four pixels the one before the sharp part counts.
#include "ember/focus.glsl"

varying vec2 v_uv;

void main()
{
	vec4 sum = vec4(0.0);
	float before = 1.0;
	float all = 0.0;
	for (int i = 0; i < 4; i++) {
		vec2 uv = v_uv + (vec2(i & 1, i >> 1) - 0.5) * u_texelSize;
		vec3 c = min(textureLod(u_source, uv, 0.0).rgb, vec3(1000.0));
		float w = ember_countsFor(c);
		float unsharp = ember_unsharp(textureLod(u_depth, uv, 0.0).r);
		sum += vec4(c, 1.0) * w;
		before = min(before, unsharp);
		all += unsharp * 0.25;
	}
	out_FragColor = vec4(sum.rgb / sum.a, before < 0.0 ? before : all);
}
