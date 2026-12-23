// Ember3D internal post step (F3-153): one pixel with the exposure in stops, a step nearer to what the measured picture
// (u_source, 32 x 32) asks for. It depends on the picture before the exposure, so it cannot swing.

uniform sampler2D u_emberAdapted;       // the last one
uniform vec4 u_emberAdaptRange;         // least, most, and the most it goes down and up in this frame

void main()
{
	float sum = 0.0;
	for (int y = 0; y < 16; y++) {
		for (int x = 0; x < 16; x++) {
			sum += texture(u_source, (vec2(float(x), float(y)) + 0.5) / 16.0).r;
		}
	}
	float wanted = clamp(log2(0.18) - sum / 256.0, u_emberAdaptRange.x, u_emberAdaptRange.y);
	float last = texture(u_emberAdapted, vec2(0.5)).r;
	out_FragColor = vec4(last + clamp(wanted - last, -u_emberAdaptRange.z, u_emberAdaptRange.w), 0.0, 0.0, 1.0);
}
