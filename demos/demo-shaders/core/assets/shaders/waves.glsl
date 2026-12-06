// Demo water waves (F3-011): two layers of moving gradient noise, about -0.7 to 0.7. Uses the water shader's
// waveSpeed parameter and the engine's u_time.
#include "ember/noise.glsl"

float waves(vec2 p)
{
	float t = u_time * u_waveSpeed;
	return 0.6 * ember_gradientNoise(p + vec2(t, 0.3 * t)) + 0.4 * ember_gradientNoise(p * 2.1 - vec2(0.5 * t, t));
}
