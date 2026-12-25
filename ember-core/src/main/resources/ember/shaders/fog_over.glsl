// Ember3D shader chunk "ember/fog_over.glsl" (F3-167): lays the small picture of ember/screen_fog.frag over light. How
// much the fog hides is worked out again for each point, so that edges stay sharp; only its colour is from the small one.
#include "ember/screen_fog.glsl"

uniform sampler2D u_emberFogPicture;
uniform HIGH sampler2D u_emberFogBehind;   // the depth
uniform vec4 u_emberFogOver;               // a point of the small picture; whether there is one

vec3 ember_fogOver(vec3 light, vec2 uv)
{
	if (u_emberFogOver.z < 0.5) {
		return light;
	}
	// four reads between its points take in 4 x 4 of them, over which the grain of the steps evens out
	vec2 o = u_emberFogOver.xy;
	vec4 fog = 0.25 * (texture(u_emberFogPicture, uv + o) + texture(u_emberFogPicture, uv - o)
			+ texture(u_emberFogPicture, uv + vec2(o.x, -o.y)) + texture(u_emberFogPicture, uv + vec2(-o.x, o.y)));
	float hidden = ember_fogHidden(ember_fogWay(uv, texture(u_emberFogBehind, uv).r));
	return light * (1.0 - hidden) + fog.rgb * fog.rgb * min((hidden + 0.01) / (1.01 - fog.a), 4.0);
}
