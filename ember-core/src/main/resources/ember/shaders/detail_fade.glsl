// Ember3D shader chunk "ember/detail_fade.glsl" (F3-159), fragment stage: while DetailLevels changes from one model to
// another, both are drawn, each in the points that the other leaves out. Above 0 it is the share of the model that
// comes, below 0 that of the one it takes over from. "ember/output.glsl" calls it.
#ifdef emberFadeFlag
#ifdef instancedFlag
varying float v_emberFade;
#define EMBER_FADE v_emberFade
#else
uniform float u_emberFade;
#define EMBER_FADE u_emberFade
#endif

void ember_detailFade()
{
	vec2 p = floor(gl_FragCoord.xy);
	float point = fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
	if (EMBER_FADE > 0.0 ? point >= EMBER_FADE : point < -EMBER_FADE)
		discard;
}
#else
void ember_detailFade()   // no macro: some phones take none with empty brackets
{
}
#endif
