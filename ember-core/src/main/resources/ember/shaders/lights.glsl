// Ember3D shader chunk "ember/lights.glsl" (F3-011).
// Vendored from gdx-gltf 2.3.0 (net/mgsx/gltf/shaders/pbr/lights.glsl), Copyright mgsx-dev, Apache License 2.0;
// see NOTICE in this folder. Changes: includes its dependencies; shading hooks EMBER_DIFFUSE_TERM and EMBER_SPECULAR_TERM; ember_diffuseLight is new, its ambient light from EMBER_AMBIENT (F3-072) or the surroundings (F3-154).
#include "ember/material.glsl"
#include "ember/env.glsl"
#include "ember/occlusion.glsl"
#include "ember/shadows.glsl"
#include "ember/surroundings.glsl"

// Shading hooks (Ember3D): a shading model defines these before including this chunk (see ember/toon.glsl).
// EMBER_DIFFUSE_TERM(NdotL): the light's cosine term; EMBER_SPECULAR_TERM(x): the specular BRDF term.
#ifndef EMBER_DIFFUSE_TERM
#define EMBER_DIFFUSE_TERM(NdotL) (NdotL)
#endif
#ifndef EMBER_SPECULAR_TERM
#define EMBER_SPECULAR_TERM(x) (x)
#endif

// The lamps of the semirealistic tier (F3-156); numPointLights and numSpotLights are 0 there.
#ifdef emberLampsFlag
#include "ember/lamps.glsl"
#endif


#ifdef emberCloudShadowFlag
#include "ember/clouds.glsl"
#endif

#if numDirectionalLights > 0
struct DirectionalLight
{
	vec3 color;
	vec3 direction;
};
uniform DirectionalLight u_dirLights[numDirectionalLights];
#endif // numDirectionalLights


#if numPointLights > 0
struct PointLight
{
	vec3 color;
	vec3 position;
};
uniform PointLight u_pointLights[numPointLights];
#endif // numPointLights

#if numSpotLights > 0
struct SpotLight
{
	vec3 color;
	vec3 position;
	vec3 direction;
	float cutoffAngle;
	float exponent;
};
uniform SpotLight u_spotLights[numSpotLights];
#endif // numSpotLights


struct PBRLightInfo
{
    float NdotL;                  // cos angle between normal and light direction
    float NdotH;                  // cos angle between normal and half vector
    float LdotH;                  // cos angle between light direction and half vector
    float VdotH;                  // cos angle between view direction and half vector
};

struct PBRLightContribs
{
	vec3 diffuse;
	vec3 specular;
	vec3 transmission;
};


// Basic Lambertian diffuse
// Implementation from Lambert's Photometria https://archive.org/details/lambertsphotome00lambgoog
// See also [1], Equation 1
vec3 diffuse(PBRSurfaceInfo pbrSurface)
{
    return pbrSurface.diffuseColor / M_PI;
}

// The following equation models the Fresnel reflectance term of the spec equation (aka F())
// Implementation of fresnel from [4], Equation 15
vec3 specularReflection(PBRSurfaceInfo pbrSurface, PBRLightInfo pbrLight)
{
    return pbrSurface.reflectance0 + (pbrSurface.reflectance90 - pbrSurface.reflectance0) * pow(clamp(1.0 - pbrLight.VdotH, 0.0, 1.0), 5.0);
}

// This calculates the specular geometric attenuation (aka G()),
// where rougher material will reflect less light back to the viewer.
// This implementation is based on [1] Equation 4, and we adopt their modifications to
// alphaRoughness as input as originally proposed in [2].
float geometricOcclusion(PBRSurfaceInfo pbrSurface, PBRLightInfo pbrLight, float alphaRoughness)
{
    float NdotL = pbrLight.NdotL;
    float NdotV = pbrSurface.NdotV;
    float r = alphaRoughness;

    float attenuationL = 2.0 * NdotL / (NdotL + sqrt(r * r + (1.0 - r * r) * (NdotL * NdotL)));
    float attenuationV = 2.0 * NdotV / (NdotV + sqrt(r * r + (1.0 - r * r) * (NdotV * NdotV)));
    return attenuationL * attenuationV;
}

// The following equation(s) model the distribution of microfacet normals across the area being drawn (aka D())
// Implementation from "Average Irregularity Representation of a Roughened Surface for Ray Reflection" by T. S. Trowbridge, and K. P. Reitz
// Follows the distribution function recommended in the SIGGRAPH 2013 course notes from EPIC Games [1], Equation 3.
float microfacetDistribution(PBRSurfaceInfo pbrSurface, PBRLightInfo pbrLight, float alphaRoughness)
{
    float roughnessSq = alphaRoughness * alphaRoughness;
    float f = (pbrLight.NdotH * roughnessSq - pbrLight.NdotH) * pbrLight.NdotH + 1.0;
    return roughnessSq / (M_PI * f * f);
}

#ifdef volumeFlag

// Compute attenuated light as it travels through a volume.
vec3 applyVolumeAttenuation(vec3 radiance, float transmissionDistance, PBRSurfaceInfo pbrSurface)
{
    if (u_attenuationDistance == 0.0)
    {
        // Attenuation distance is +∞ (which we indicate by zero), i.e. the transmitted color is not attenuated at all.
        return radiance;
    }
    else
    {
        // Compute light attenuation using Beer's law.
        vec3 attenuationCoefficient = -log(u_attenuationColor) / u_attenuationDistance;
        vec3 transmittance = exp(-attenuationCoefficient * transmissionDistance); // Beer's law
        return transmittance * radiance;
    }
}


vec3 getVolumeTransmissionRay(vec3 n, vec3 v, PBRSurfaceInfo pbrSurface)
{
    // Direction of refracted light.
    vec3 refractionVector = refract(-v, n, 1.0 / u_ior);

    // Compute rotation-independant scaling of the model matrix.
    vec3 modelScale;
    modelScale.x = length(vec3(u_worldTrans[0].xyz));
    modelScale.y = length(vec3(u_worldTrans[1].xyz));
    modelScale.z = length(vec3(u_worldTrans[2].xyz));

    // The thickness is specified in local space.
    return normalize(refractionVector) * pbrSurface.thickness * modelScale;
}

#endif

float applyIorToRoughness(float roughness)
{
    // Scale roughness with IOR so that an IOR of 1.0 results in no microfacet refraction and
    // an IOR of 1.5 results in the default amount of microfacet refraction.
    return roughness * clamp(u_ior * 2.0 - 2.0, 0.0, 1.0);
}

vec3 getLightTransmission(PBRSurfaceInfo pbrSurface, vec3 l)
{
	vec3 n = pbrSurface.n;
	vec3 v = pbrSurface.v;

	vec3 l_mirror = normalize(l + 2.0*n*dot(-l, n));     // Mirror light reflection vector on surface
	vec3 h = normalize(l_mirror+v);               // Half vector between both l_mirror and v

	float NdotV = pbrSurface.NdotV;
	float NdotL = clamp(dot(n, l_mirror), 0.001, 1.0);
	float NdotH = clamp(dot(n, h), 0.0, 1.0);
	float LdotH = clamp(dot(l_mirror, h), 0.0, 1.0);
	float VdotH = clamp(dot(v, h), 0.0, 1.0);

	PBRLightInfo pbrLight = PBRLightInfo(
		NdotL,
		NdotH,
		LdotH,
		VdotH
	);

#ifdef iorFlag
	float alphaRoughness = applyIorToRoughness(pbrSurface.alphaRoughness);
#else
	float alphaRoughness = pbrSurface.alphaRoughness;
#endif

	// Calculate the shading terms for the microfacet specular shading model
	vec3 F = specularReflection(pbrSurface, pbrLight);
	float G = geometricOcclusion(pbrSurface, pbrLight, alphaRoughness);
	float D = microfacetDistribution(pbrSurface, pbrLight, alphaRoughness);

	// Calculation of analytical lighting contribution
	return (1.0 - F) * diffuse(pbrSurface) * D * G  / (4.0 * NdotL * NdotV);
}

// Light contribution calculation independent of light type
// l is a unit vector from surface point to light
PBRLightContribs getLightContribution(PBRSurfaceInfo pbrSurface, vec3 l, vec3 color)
{
	vec3 n = pbrSurface.n;
	vec3 v = pbrSurface.v;
	vec3 h = normalize(l+v);               // Half vector between both l and v

	float NdotV = pbrSurface.NdotV;
	float NdotL = clamp(dot(n, l), 0.001, 1.0);
	float NdotH = clamp(dot(n, h), 0.0, 1.0);
	float LdotH = clamp(dot(l, h), 0.0, 1.0);
	float VdotH = clamp(dot(v, h), 0.0, 1.0);

	PBRLightInfo pbrLight = PBRLightInfo(
		NdotL,
		NdotH,
		LdotH,
		VdotH
	);

	// Calculate the shading terms for the microfacet specular shading model
	vec3 F = specularReflection(pbrSurface, pbrLight) * pbrSurface.specularWeight;
	float G = geometricOcclusion(pbrSurface, pbrLight, pbrSurface.alphaRoughness);
	float D = microfacetDistribution(pbrSurface, pbrLight, pbrSurface.alphaRoughness);

	// Calculation of analytical lighting contribution
#ifdef iridescenceFlag
    vec3 iridescenceFresnelMax = vec3(max(max(pbrSurface.iridescenceFresnel.r, pbrSurface.iridescenceFresnel.g), pbrSurface.iridescenceFresnel.b));
    vec3 lam_F = mix(F, iridescenceFresnelMax * pbrSurface.specularWeight, pbrSurface.iridescenceFactor);
    vec3 diffuseContrib = (1.0 - lam_F) * diffuse(pbrSurface);

    vec3 ggx_F = mix(F, pbrSurface.iridescenceFresnel, pbrSurface.iridescenceFactor);
    vec3 specContrib = ggx_F * G * D / (4.0 * NdotL * NdotV);

#else
	vec3 diffuseContrib = (1.0 - F) * diffuse(pbrSurface);
	vec3 specContrib = F * EMBER_SPECULAR_TERM(G * D / (4.0 * NdotL * NdotV));
#endif

	// Obtain final intensity as reflectance (BRDF) scaled by the energy of the light (cosine law)
	vec3 factor = color * EMBER_DIFFUSE_TERM(NdotL);

	// transmission
#ifdef transmissionFlag
	vec3 transmittedLight = getLightTransmission(pbrSurface, l);

#ifdef volumeFlag
    vec3 transmissionRay = getVolumeTransmissionRay(n, v, pbrSurface);
    transmittedLight = applyVolumeAttenuation(transmittedLight, length(transmissionRay), pbrSurface);
#endif


#else
	vec3 transmittedLight = vec3(0.0);
#endif


	return PBRLightContribs(diffuseContrib * factor, specContrib * factor, transmittedLight * factor);
}

#if numDirectionalLights > 0
PBRLightContribs getDirectionalLightContribution(PBRSurfaceInfo pbrSurface, DirectionalLight light)
{
    vec3 l = normalize(-light.direction);  // Vector from surface point to light
    return getLightContribution(pbrSurface, l, light.color);
}
#endif

#if numPointLights > 0
PBRLightContribs getPointLightContribution(PBRSurfaceInfo pbrSurface, PointLight light)
{
	// light direction and distance
	vec3 d = light.position - v_position.xyz;
	float dist2 = dot(d, d);
	d *= inversesqrt(dist2);

	return getLightContribution(pbrSurface, d, light.color / (1.0 + dist2));
}
#endif

#if numSpotLights > 0
PBRLightContribs getSpotLightContribution(PBRSurfaceInfo pbrSurface, SpotLight light)
{
	// light distance
	vec3 d = light.position - v_position.xyz;
	float dist2 = dot(d, d);
	d *= inversesqrt(dist2);

	// light direction
	vec3 l = normalize(-light.direction);  // Vector from surface point to light

	// from https://github.com/KhronosGroup/glTF/blob/master/extensions/2.0/Khronos/KHR_lights_punctual/README.md#inner-and-outer-cone-angles
	float lightAngleOffset = light.cutoffAngle;
	float lightAngleScale = light.exponent;

	float cd = dot(l, d);
	float angularAttenuation = saturate(cd * lightAngleScale + lightAngleOffset);
	angularAttenuation *= angularAttenuation;

#ifdef EMBER_SPOT_SHADOW
	angularAttenuation *= EMBER_SPOT_SHADOW(light.position);   // F3-167
#endif

	return getLightContribution(pbrSurface, d, light.color * (angularAttenuation / (1.0 + dist2)));
}
#endif



// Ember3D: the diffuse light reaching a surface with world normal n at v_position: ambient plus every light, with
// the shadow map on the first directional light. For custom shaders that want lighting without PBR: multiply a colour
// by it. Scaled like the built-in shaders (the lights' Lambert term divided by pi, ambient as is), so a custom shader
// is as bright as ember.pbr next to it.
vec3 ember_diffuseLight(vec3 n)
{
	vec3 light = vec3(0.0);
#if numDirectionalLights > 0
	for(int i=0 ; i<numDirectionalLights ; i++){
		float d = EMBER_DIFFUSE_TERM(clamp(dot(n, normalize(-u_dirLights[i].direction)), 0.0, 1.0));
#ifdef shadowMapFlag
		if(i == 0) d *= EMBER_SHADOW_FADE(getShadow());
#endif
#ifdef emberCloudShadowFlag
		if(i == 0) d *= ember_cloudShadow();
#endif
		light += u_dirLights[i].color * d;
	}
#endif
#if numPointLights > 0
	for(int i=0 ; i<numPointLights ; i++){
		vec3 d = u_pointLights[i].position - v_position.xyz;
		float dist2 = dot(d, d);
		vec3 lamp = u_pointLights[i].color * (EMBER_DIFFUSE_TERM(clamp(dot(n, d * inversesqrt(dist2)), 0.0, 1.0)) / (1.0 + dist2));
		light += lamp;
	}
#endif
#if numSpotLights > 0
#ifdef EMBER_SPOT_SHADOW
	ember_findSpotShadow();
#endif
	for(int i=0 ; i<numSpotLights ; i++){
		vec3 d = u_spotLights[i].position - v_position.xyz;
		float dist2 = dot(d, d);
		d *= inversesqrt(dist2);
		float a = saturate(dot(normalize(-u_spotLights[i].direction), d) * u_spotLights[i].exponent + u_spotLights[i].cutoffAngle);
		vec3 lamp = u_spotLights[i].color * (EMBER_DIFFUSE_TERM(clamp(dot(n, d), 0.0, 1.0)) * a * a / (1.0 + dist2));
#ifdef EMBER_SPOT_SHADOW
		lamp *= EMBER_SPOT_SHADOW(u_spotLights[i].position);
#endif
		light += lamp;
	}
#endif
#ifdef emberLampsFlag
	light += ember_lampLight(n);
#endif
	light /= M_PI;
#if defined(emberSurroundingsFlag) && !defined(EMBER_DRAWN_LIGHT)
	light += ember_softLight(n) * ember_open();
#elif defined(ambientLightFlag)
	light += EMBER_AMBIENT(n) * ember_open();
#endif
#ifdef EMBER_SUN_COLOUR
	light *= EMBER_SUN_COLOUR;
#endif
	return light;
}
