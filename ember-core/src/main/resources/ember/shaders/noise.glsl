// Ember3D shader chunk "ember/noise.glsl" (F3-011): value and gradient noise, any stage.

// A pseudo-random number in [0, 1) for a 2D point.
float ember_hash(vec2 p)
{
	p = fract(p * vec2(123.34, 456.21));
	p += dot(p, p + 45.32);
	return fract(p.x * p.y);
}

// Smooth value noise in [0, 1).
float ember_valueNoise(vec2 p)
{
	vec2 i = floor(p);
	vec2 f = fract(p);
	vec2 u = f * f * (3.0 - 2.0 * f);
	return mix(mix(ember_hash(i), ember_hash(i + vec2(1.0, 0.0)), u.x),
			mix(ember_hash(i + vec2(0.0, 1.0)), ember_hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

// Gradient (Perlin-style) noise in about [-0.7, 0.7].
float ember_gradientNoise(vec2 p)
{
	vec2 i = floor(p);
	vec2 f = fract(p);
	vec2 u = f * f * (3.0 - 2.0 * f);
	float a = ember_hash(i) * 6.2831853;
	float b = ember_hash(i + vec2(1.0, 0.0)) * 6.2831853;
	float c = ember_hash(i + vec2(0.0, 1.0)) * 6.2831853;
	float d = ember_hash(i + vec2(1.0, 1.0)) * 6.2831853;
	return mix(mix(dot(vec2(cos(a), sin(a)), f), dot(vec2(cos(b), sin(b)), f - vec2(1.0, 0.0)), u.x),
			mix(dot(vec2(cos(c), sin(c)), f - vec2(0.0, 1.0)), dot(vec2(cos(d), sin(d)), f - vec2(1.0, 1.0)), u.x), u.y);
}

// Four octaves of value noise, in [0, 1).
float ember_fbm(vec2 p)
{
	float sum = 0.0;
	float amplitude = 0.5;
	for (int i = 0; i < 4; i++) {
		sum += amplitude * ember_valueNoise(p);
		p = p * 2.03 + vec2(17.0, 31.0);
		amplitude *= 0.5;
	}
	return sum / 0.9375;
}

// A pseudo-random number in [0, 1) for a 3D point.
float ember_hash3(vec3 p)
{
	p = fract(p * vec3(123.34, 456.21, 789.53));
	p += dot(p, p.yzx + 45.32);
	return fract((p.x + p.y) * p.z);
}

// Smooth value noise in [0, 1) for a 3D point (F3-016).
float ember_valueNoise3(vec3 p)
{
	vec3 i = floor(p);
	vec3 f = fract(p);
	vec3 u = f * f * (3.0 - 2.0 * f);
	float a = mix(ember_hash3(i), ember_hash3(i + vec3(1.0, 0.0, 0.0)), u.x);
	float b = mix(ember_hash3(i + vec3(0.0, 1.0, 0.0)), ember_hash3(i + vec3(1.0, 1.0, 0.0)), u.x);
	float c = mix(ember_hash3(i + vec3(0.0, 0.0, 1.0)), ember_hash3(i + vec3(1.0, 0.0, 1.0)), u.x);
	float d = mix(ember_hash3(i + vec3(0.0, 1.0, 1.0)), ember_hash3(i + vec3(1.0, 1.0, 1.0)), u.x);
	return mix(mix(a, b, u.y), mix(c, d, u.y), u.z);
}
