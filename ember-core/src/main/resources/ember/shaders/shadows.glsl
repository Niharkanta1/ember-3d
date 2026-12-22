// Ember3D shader chunk "ember/shadows.glsl" (F3-011).
// Vendored from gdx-gltf 2.3.0 (net/mgsx/gltf/shaders/pbr/shadows.glsl), Copyright mgsx-dev, Apache License 2.0;
// see NOTICE in this folder. Changes: the fragment part; the vertex part (ember_shadowVertex) is new;
// soft edges and the fade at the map's edge (F3-073).
#ifdef EMBER_VERTEX
#ifdef shadowMapFlag
uniform mat4 u_shadowMapProjViewTrans;
varying vec3 v_shadowMapUv;
#ifdef numCSM
uniform mat4 u_csmTransforms[numCSM];
varying vec3 v_csmUVs[numCSM];
#endif
#endif
// Shadow map coordinates of a world position, for the fragment stage.
void ember_shadowVertex(vec4 pos) {
#ifdef shadowMapFlag
	vec4 spos = u_shadowMapProjViewTrans * pos;
	v_shadowMapUv.xyz = (spos.xyz / spos.w) * 0.5 + 0.5;
	v_shadowMapUv.z = min(v_shadowMapUv.z, 0.998);
	#ifdef numCSM
	for(int i=0 ; i<numCSM ; i++){
		vec4 csmPos = u_csmTransforms[i] * pos;
		v_csmUVs[i].xyz = (csmPos.xyz / csmPos.w) * 0.5 + 0.5;
	}
	#endif
#endif
}
#else
#ifdef shadowMapFlag
uniform mat4 u_shadowMapProjViewTrans;
uniform float u_shadowBias;
uniform sampler2D u_shadowTexture;
uniform float u_shadowPCFOffset;
varying vec3 v_shadowMapUv;

#ifdef numCSM

// arrays of samplers don't seem to work well with ANGLE/DXD11 on Windows so use invididual uniforms instead
uniform sampler2D u_csmSamplers0;
uniform sampler2D u_csmSamplers1;
uniform sampler2D u_csmSamplers2;
uniform sampler2D u_csmSamplers3;
uniform sampler2D u_csmSamplers4;
uniform sampler2D u_csmSamplers5;
uniform sampler2D u_csmSamplers6;
uniform sampler2D u_csmSamplers7;
uniform vec2 u_csmPCFClip[numCSM];
varying vec3 v_csmUVs[numCSM];

float getCSMShadowness(sampler2D sampler, vec3 uv, vec2 offset){
    const vec4 bitShifts = vec4(1.0, 1.0 / 255.0, 1.0 / 65025.0, 1.0 / 16581375.0);
    return step(uv.z, dot(texture2D(sampler, uv.xy + offset), bitShifts) + u_shadowBias); // (1.0/255.0)
}

float getCSMShadow(sampler2D sampler, vec3 uv, float pcf){
	return (
			getCSMShadowness(sampler, uv, vec2(pcf,pcf)) +
			getCSMShadowness(sampler, uv, vec2(-pcf,pcf)) +
			getCSMShadowness(sampler, uv, vec2(pcf,-pcf)) +
			getCSMShadowness(sampler, uv, vec2(-pcf,-pcf)) ) * 0.25;
}
float getShadow()
{
	for(int i=0 ; i<numCSM ; i++){
		vec2 pcfClip = u_csmPCFClip[i];
		float pcf = pcfClip.x;
		float clip = pcfClip.y;
		vec3 uv = v_csmUVs[i];
		if(uv.x >= clip && uv.x <= 1.0 - clip &&
			uv.y >= clip && uv.y <= 1.0 - clip &&
			uv.z >= 0.0 && uv.z <= 1.0){
			
			#if numCSM > 0
			if(i == 0) return getCSMShadow(u_csmSamplers0, uv, pcf);
			#endif
			#if numCSM > 1
			if(i == 1) return getCSMShadow(u_csmSamplers1, uv, pcf);
			#endif
			#if numCSM > 2
			if(i == 2) return getCSMShadow(u_csmSamplers2, uv, pcf);
			#endif
			#if numCSM > 3
			if(i == 3) return getCSMShadow(u_csmSamplers3, uv, pcf);
			#endif
			#if numCSM > 4
			if(i == 4) return getCSMShadow(u_csmSamplers4, uv, pcf);
			#endif
			#if numCSM > 5
			if(i == 5) return getCSMShadow(u_csmSamplers5, uv, pcf);
			#endif
			#if numCSM > 6
			if(i == 6) return getCSMShadow(u_csmSamplers6, uv, pcf);
			#endif
			#if numCSM > 7
			if(i == 7) return getCSMShadow(u_csmSamplers7, uv, pcf);
			#endif
		}
	}
	// default map
	return getCSMShadow(u_shadowTexture, v_shadowMapUv, u_shadowPCFOffset);
}

#else

// Whether the light reaches the surface at the middle of a texel of the map. The surface goes on flat to there (slope:
// its depth's change along u and v), so that lit ground gets no
// stripes with a small bias: a large one lets light in under things, and their shadows start away from them.
float ember_shadowSample(vec2 texel, float size, vec2 slope, float bias)
{
    const vec4 bitShifts = vec4(1.0, 1.0 / 255.0, 1.0 / 65025.0, 1.0 / 16581375.0);
    vec2 uv = (texel + 0.5) / size;
    float z = v_shadowMapUv.z + clamp(dot(slope, uv - v_shadowMapUv.xy), -0.01, 0.01);
    return step(z, dot(texture2D(u_shadowTexture, uv), bitShifts) + bias);
}

vec2 ember_shadowSlope()
{
    vec3 dx = dFdx(v_shadowMapUv);
    vec3 dy = dFdy(v_shadowMapUv);
    float det = dx.x * dy.y - dx.y * dy.x;
    return abs(det) < 1e-14 ? vec2(0.0) : vec2(dy.y * dx.z - dx.y * dy.z, dx.x * dy.z - dy.x * dx.z) / det;
}

// The bias where the light only grazes the surface: there a curved one strays from "flat to the texel" by more, and
// would get stripes. Up to a tangent of 2 (light from 27 degrees above it) it is the plain bias, then up to 6 times it.
float ember_shadowBias(vec2 slope)
{
    mat4 m = u_shadowMapProjViewTrans;
    float across = length(vec3(m[0][0], m[1][0], m[2][0]));
    float along = length(vec3(m[0][2], m[1][2], m[2][2]));
    return u_shadowBias * clamp(length(slope) * across / along - 1.0, 1.0, 6.0);
}

#ifdef EMBER_SHADOW_SOFTNESS

float getShadow()
{
    float size = 0.5 / u_shadowPCFOffset;
    vec2 slope = ember_shadowSlope();
    float bias = ember_shadowBias(slope);
    float lit = 0.0;
#if EMBER_SHADOW_SOFTNESS == 1 || defined(EMBER_SHADOW_STEPPED)
    // nine samples: the part of a square of 2 x 2 texels that is lit
    vec2 p = v_shadowMapUv.xy * size - 1.0;
    vec2 base = floor(p);
    vec2 part = p - base;
    for (int y = 0; y < 3; y++) {
        float wy = y == 0 ? 1.0 - part.y : y == 1 ? 1.0 : part.y;
        for (int x = 0; x < 3; x++) {
            float wx = x == 0 ? 1.0 - part.x : x == 1 ? 1.0 : part.x;
            lit += wx * wy * ember_shadowSample(base + vec2(float(x), float(y)), size, slope, bias);
        }
    }
    return lit * 0.25;
#else
    // sixteen samples in a circle of 4 texels, turned by a pattern of 4 x 4 pixels
    vec2 at = mod(floor(gl_FragCoord.xy), 4.0);
    float turn = mod(at.x * 5.0 + at.y * 11.0, 16.0) * 0.39269908;
    for (int i = 0; i < 16; i++) {
        float angle = float(i) * 2.39996323 + turn;
        float r = sqrt((float(i) + 0.5) / 16.0) * 2.0;
        lit += ember_shadowSample(floor(v_shadowMapUv.xy * size + vec2(cos(angle), sin(angle)) * r), size, slope, bias);
    }
    return lit / 16.0;
#endif
}

#else

// four samples, half a texel to each side
float getShadow()
{
	float size = 0.5 / u_shadowPCFOffset;
	vec2 slope = ember_shadowSlope();
	float bias = ember_shadowBias(slope);
	vec2 low = floor(v_shadowMapUv.xy * size - 0.5);
	return (ember_shadowSample(low, size, slope, bias) +
			ember_shadowSample(low + vec2(1.0, 0.0), size, slope, bias) +
			ember_shadowSample(low + vec2(0.0, 1.0), size, slope, bias) +
			ember_shadowSample(low + vec2(1.0, 1.0), size, slope, bias)) * 0.25;
}

#endif // EMBER_SHADOW_SOFTNESS

#endif

// EMBER_SHADOW_FADE(s): the shadow s (0 dark, 1 lit) with its strength, going to light over the last tenth of the map.
#ifdef emberShadowFadeFlag
uniform float u_emberShadowStrength;
float ember_shadowFade(float s)
{
	vec2 d = abs(v_shadowMapUv.xy - 0.5) * 2.0;
	return mix(1.0, s, (1.0 - smoothstep(0.9, 1.0, max(d.x, d.y))) * u_emberShadowStrength);
}
#define EMBER_SHADOW_FADE(s) ember_shadowFade(s)
#else
#define EMBER_SHADOW_FADE(s) (s)
#endif

#endif //shadowMapFlag

#endif // EMBER_VERTEX
