// Ember3D shader chunk "ember/sky.frag" (F3-072): draws the sky with the sun's disc and glow, and the gamma correction
// of every other material (ember/output.glsl).
#include "ember/sky.glsl"

varying vec3 v_direction;

void main()
{
	vec3 dir = normalize(v_direction);
	vec3 c = ember_skyBehindSun(dir);
	if (u_emberSunShape.y > 0.0) {
		c += ember_sunGlow(dir);
	}
	// the disc; the distance between two directions is close to their angle, and exact enough where a cosine is not
	float away = length(dir - u_emberToSun);
	float edge = max(fwidth(away), 1e-5);
	float disc = u_emberSunShape.x > 0.0 ? 1.0 - smoothstep(u_emberSunShape.x - edge, u_emberSunShape.x + edge, away)
			: 0.0;
	disc *= smoothstep(-0.004, 0.004, dir.y);   // sets behind the horizon
	c += u_emberSunColor * disc;   // on top of the glow, so it is never darker than the sky around it
	out_FragColor = vec4(pow(max(c, vec3(0.0)), vec3(1.0 / GAMMA_CORRECTION)), 1.0);
}
