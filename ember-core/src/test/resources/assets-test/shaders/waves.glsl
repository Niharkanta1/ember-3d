#include "ember/noise.glsl"
float waves(vec2 p)
{
	return ember_valueNoise(p + u_time * u_waveSpeed) - 0.5;
}
