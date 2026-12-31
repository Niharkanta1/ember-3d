// Ember3D shader chunk "ember/see_through.glsl" (F3-081), fragment stage: the see-through window of
// renderer.seeThrough(), for shaders that list the feature "seeThrough". Call seeThroughAlpha() first in main() and
// multiply the base colour's alpha by it. The engine defines emberSeeThroughFlag only while the window is on and the
// material turns "seeThrough" on, so everything else keeps shaders without discard, which phones draw faster.
#ifdef emberSeeThroughFlag
uniform vec4 u_emberWindow;        // the focus on the screen (0-1), the radius in screen heights, the depth in metres
uniform float u_emberWindowStyle;  // 0 dithered, 1 cut, 2 smooth
uniform sampler2D u_emberWindowMask;
#ifdef emberWindowsFlag
uniform vec4 u_emberWindows[3];    // further points, as u_emberWindow; a depth of 0 is none
#endif

// How open the window round one point is at this fragment, 0 to 1.
float ember_windowAt(vec4 window)
{
	if (1.0 / gl_FragCoord.w >= window.w) {
		return 0.0;   // not between the camera and the focus
	}
	vec2 off = gl_FragCoord.xy / u_screenSize - window.xy;
	off *= vec2(u_screenSize.x / u_screenSize.y, 1.0) / window.z;
	if (dot(off, off) >= 1.0) {
		return 0.0;
	}
	return texture2DLodEXT(u_emberWindowMask, vec2(off.x, -off.y) * 0.5 + 0.5, 0.0).r;
}

float ember_windowOpen()
{
	float open = ember_windowAt(u_emberWindow);
#ifdef emberWindowsFlag
	for (int i = 0; i < 3; i++) {
		open = max(open, ember_windowAt(u_emberWindows[i]));
	}
#endif
	return open;
}

// 0 to 15/16 in a fixed pattern of 4 x 4 pixels.
float ember_windowPattern()
{
	vec2 p = mod(floor(gl_FragCoord.xy), 4.0);
	vec2 h = floor(p * 0.5);
	return fract(h.x * 0.5 + h.y * h.y * 0.75) * 0.25 + fract(p.x * 0.5 + p.y * p.y * 0.75);
}
#endif

// 1 closed to 0 open. Dithered and cut windows discard the open part; a smooth one returns the share to blend by,
// and is dithered where the material does not blend.
float seeThroughAlpha()
{
#ifdef emberSeeThroughFlag
	float open = ember_windowOpen();
	if (u_emberWindowStyle > 0.5 && u_emberWindowStyle < 1.5) {
		if (open > 0.5) {
			discard;
		}
		return 1.0;
	}
#ifdef blendedFlag
	if (u_emberWindowStyle > 1.5) {
		if (open > 0.98) {
			discard;
		}
		return 1.0 - open;
	}
#endif
	if (open > ember_windowPattern() + 0.03125) {
		discard;
	}
#endif
	return 1.0;
}
