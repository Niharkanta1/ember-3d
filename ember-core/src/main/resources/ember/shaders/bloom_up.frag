// Ember3D internal post step of ember.glow on bright targets (F3-153): a smaller size, softened over 3 x 3 texels and
// added to the next larger one.

uniform vec2 u_blurStep;
varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb * 0.25;
	for (int y = -1; y <= 1; y++) {
		for (int x = -1; x <= 1; x++) {
			if (x != 0 || y != 0) {
				c += texture(u_source, v_uv + u_blurStep * vec2(float(x), float(y))).rgb
						* (x == 0 || y == 0 ? 0.125 : 0.0625);
			}
		}
	}
	out_FragColor = vec4(c, 1.0);
}
