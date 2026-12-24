// Ember3D shader chunk "ember/surroundings_sky.frag" (F3-154): one side of the sky's cube, as light, without the sun's
// disc: the sun is a light of its own.
#include "ember/sky.glsl"

uniform vec3 u_emberSkyRight;
uniform vec3 u_emberSkyUp;
uniform float u_emberPoint;   // half of a point of the cube, in v_direction
varying vec3 v_direction;

void main()
{
	vec3 c = vec3(0.0);
#if EMBER_SKY_PICTURES > 0
	// a picture is finer than the cube: 16 places in each point, so that no small lamp is missed
	for (int i = 0; i < 16; i++) {
		vec2 at = (vec2(float(i & 3), float(i >> 2)) - 1.5) * 0.5 * u_emberPoint;
		vec3 dir = normalize(v_direction + u_emberSkyRight * at.x + u_emberSkyUp * at.y);
		c += ember_skyBehindSun(dir) / 16.0;
	}
#else
	c = ember_skyBehindSun(normalize(v_direction));
#endif
	if (u_emberSunShape.y > 0.0) {
		c += ember_sunGlow(normalize(v_direction));
	}
	out_FragColor = vec4(clamp(c, 0.0, 60000.0), 1.0);
}
