// Ember3D built-in post effect "ember.fxaa" (F3-158): smooths the stairs of edges in the finished picture, after the
// idea of FXAA (Timothy Lottes, 2009): find an edge by its contrast, walk along it to both of its ends, and take the
// colour from as far across the edge as the pixel's place between the ends says. u_soften, 0 to 1, is how much single
// points and thin lines are softened.

varying vec2 v_uv;

const int EMBER_WALK = 10;

float ember_bright(vec2 uv)
{
	return dot(textureLod(u_source, uv, 0.0).rgb, vec3(0.299, 0.587, 0.114));
}

void main()
{
	vec2 t = u_texelSize;
	vec3 color = textureLod(u_source, v_uv, 0.0).rgb;
	out_FragColor = vec4(color, 1.0);
	float m = dot(color, vec3(0.299, 0.587, 0.114));
	float n = ember_bright(v_uv + vec2(0.0, t.y));
	float s = ember_bright(v_uv - vec2(0.0, t.y));
	float e = ember_bright(v_uv + vec2(t.x, 0.0));
	float w = ember_bright(v_uv - vec2(t.x, 0.0));
	float high = max(m, max(max(n, s), max(e, w)));
	float low = min(m, min(min(n, s), min(e, w)));
	float contrast = high - low;
	if (contrast < max(0.04, high * 0.125)) {
		return;
	}
	float ne = ember_bright(v_uv + t);
	float sw = ember_bright(v_uv - t);
	float nw = ember_bright(v_uv + vec2(-t.x, t.y));
	float se = ember_bright(v_uv + vec2(t.x, -t.y));

	// a point that differs from all around it is softened by itself
	float mean = (2.0 * (n + s + e + w) + ne + nw + se + sw) / 12.0;
	float alone = smoothstep(0.0, 1.0, clamp(abs(mean - m) / contrast, 0.0, 1.0));
	float soft = alone * alone * u_soften;

	float across = abs(n + s - 2.0 * m) * 2.0 + abs(ne + se - 2.0 * e) + abs(nw + sw - 2.0 * w);
	float along = abs(e + w - 2.0 * m) * 2.0 + abs(ne + nw - 2.0 * n) + abs(se + sw - 2.0 * s);
	bool level = across >= along;      // the edge runs from left to right
	float one = level ? n : e;
	float other = level ? s : w;
	float slopeOne = abs(one - m);
	float slopeOther = abs(other - m);
	vec2 side = (level ? vec2(0.0, t.y) : vec2(t.x, 0.0)) * (slopeOne >= slopeOther ? 1.0 : -1.0);
	float edge = 0.5 * (m + (slopeOne >= slopeOther ? one : other));
	float enough = 0.25 * max(slopeOne, slopeOther);

	vec2 step = level ? vec2(t.x, 0.0) : vec2(0.0, t.y);
	vec2 at = v_uv + side * 0.5;
	float ahead = 0.0;
	float back = 0.0;
	float endAhead = 0.0;
	float endBack = 0.0;
	bool foundAhead = false;
	bool foundBack = false;
	for (int i = 0; i < EMBER_WALK; i++) {
		float stride = i < 4 ? 1.0 : i < 7 ? 2.0 : 4.0;
		if (!foundAhead) {
			ahead += stride;
			endAhead = ember_bright(at + step * ahead) - edge;
			foundAhead = abs(endAhead) >= enough;
		}
		if (!foundBack) {
			back += stride;
			endBack = ember_bright(at - step * back) - edge;
			foundBack = abs(endBack) >= enough;
		}
		if (foundAhead && foundBack) {
			break;
		}
	}
	bool nearer = ahead < back;
	float end = nearer ? endAhead : endBack;
	bool right = (m - edge < 0.0) != (end < 0.0);     // the nearer end turns to this pixel's side
	float shift = right ? 0.5 - min(ahead, back) / (ahead + back) : 0.0;
	out_FragColor.rgb = textureLod(u_source, v_uv + side * max(shift, soft), 0.0).rgb;
}
