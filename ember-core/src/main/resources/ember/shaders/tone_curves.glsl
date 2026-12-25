// Ember3D shader chunk "ember/tone_curves.glsl" (F3-153): the curves that bring light into what a screen shows.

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

#ifdef emberToneFlag
uniform vec2 u_emberTone;   // how much of the neutral and of the film curve

// A colour as on the screen, with the curve that would come at the end of a bright picture (F3-167): LOW_POLY has it in
// each surface where nothing after it can hold more than white.
vec3 ember_toneHere(vec3 screen)
{
	vec3 light = pow(max(screen, vec3(0.0)), vec3(2.2));
	vec3 c = max(1.0 - u_emberTone.x - u_emberTone.y, 0.0) * min(light, vec3(1.0));
	if (u_emberTone.x > 0.0) {
		c += u_emberTone.x * ember_neutral(light);
	}
	if (u_emberTone.y > 0.0) {
		c += u_emberTone.y * ember_filmic(light);
	}
	return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}
#endif
