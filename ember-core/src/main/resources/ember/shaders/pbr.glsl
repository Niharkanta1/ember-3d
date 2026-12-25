// Ember3D shader chunk "ember/pbr.glsl" (F3-011): glTF metal-rough PBR lighting, fragment stage.
// Vendored from gdx-gltf 2.3.0 (pbr.fs.glsl), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
// Changes: main() became ember_pbrColor(baseColor); the shadow goes through the hook EMBER_SHADOW_TERM;
// light from the surroundings (F3-154); ambient light comes from EMBER_AMBIENT (F3-072); EMBER_SHADOW_FADE (F3-073).
#include "ember/functions.glsl"

// force unlitFlag when there is no lighting, and in the first pass (F3-157), which has no colours
#if !defined(lightingFlag) || defined(emberFirstPassFlag)
#ifndef unlitFlag
#define unlitFlag
#endif
#endif

#include "ember/material.glsl"
#include "ember/env.glsl"
#include "ember/output.glsl"
#ifndef unlitFlag
#include "ember/lights.glsl"
#endif
#ifdef USE_IBL
#include "ember/ibl.glsl"
#endif

// Shading hook: the shadow factor of the first directional light (see ember/toon.glsl).
// What a shader may put in place of the model's own values (F3-119): each gets the value it replaces.
#ifndef EMBER_ROUGHNESS
#define EMBER_ROUGHNESS(r) (r)
#endif
#ifndef EMBER_METAL
#define EMBER_METAL(m) (m)
#endif
#ifndef EMBER_NORMAL
#define EMBER_NORMAL(n) (n)
#endif
#ifndef EMBER_SHADOW_TERM
#define EMBER_SHADOW_TERM(s) (s)
#endif

// The lit colour of the surface in linear space: ambient or image-based light, every light (the first directional
// one with the shadow map), and the glTF material's emission. Without lights, the base colour.
vec3 ember_pbrColor(vec4 baseColor)
{
#ifdef unlitFlag
	return baseColor.rgb;
#else
    float perceptualRoughness = u_MetallicRoughnessValues.y;
    float metallic = u_MetallicRoughnessValues.x;
#ifdef metallicRoughnessTextureFlag
    // Roughness is stored in the 'g' channel, metallic is stored in the 'b' channel.
    // This layout intentionally reserves the 'r' channel for (optional) occlusion map data
    vec4 mrSample = texture2D(u_MetallicRoughnessSampler, v_metallicRoughnessUV);
    perceptualRoughness = mrSample.g * perceptualRoughness;
    metallic = mrSample.b * metallic;
#endif
    perceptualRoughness = clamp(EMBER_ROUGHNESS(perceptualRoughness), c_MinRoughness, 1.0);
    metallic = clamp(EMBER_METAL(metallic), 0.0, 1.0);
    // Roughness is authored as perceptual roughness; as is convention,
    // convert to material roughness by squaring the perceptual roughness [2].
    float alphaRoughness = perceptualRoughness * perceptualRoughness;

    
#ifdef iorFlag
    vec3 f0 = vec3(pow(( u_ior - 1.0) /  (u_ior + 1.0), 2.0));
#else
    vec3 f0 = vec3(0.04); // from ior 1.5 value
#endif

    // Specular
#ifdef specularFlag
    float specularFactor = u_specularFactor;
#ifdef specularFactorTextureFlag
    specularFactor *= texture2D(u_specularFactorSampler, v_specularFactorUV).a;
#endif
#ifdef specularColorFlag
    vec3 specularColorFactor = u_specularColorFactor;
#else
    vec3 specularColorFactor = vec3(1.0);
#endif
#ifdef specularTextureFlag
    specularColorFactor *= SRGBtoLINEAR(texture2D(u_specularColorSampler, v_specularColorUV)).rgb;
#endif
    // Compute specular
    vec3 dielectricSpecularF0 = min(f0 * specularColorFactor, vec3(1.0));
    f0 = mix(dielectricSpecularF0, baseColor.rgb, metallic);
    vec3 specularColor = f0;
    float specularWeight = specularFactor;
    vec3 diffuseColor = mix(baseColor.rgb, vec3(0), metallic);
#else
    float specularWeight = 1.0;
    vec3 diffuseColor = baseColor.rgb * (vec3(1.0) - f0);
    diffuseColor *= 1.0 - metallic;
    vec3 specularColor = mix(f0, baseColor.rgb, metallic);
#endif


    // Compute reflectance.
    float reflectance = max(max(specularColor.r, specularColor.g), specularColor.b);

    // For typical incident reflectance range (between 4% to 100%) set the grazing reflectance to 100% for typical fresnel effect.
    // For very low reflectance range on highly diffuse objects (below 4%), incrementally reduce grazing reflecance to 0%.
    float reflectance90 = clamp(reflectance * 25.0, 0.0, 1.0);
    vec3 specularEnvironmentR0 = specularColor.rgb;
    vec3 specularEnvironmentR90 = vec3(1.0, 1.0, 1.0) * reflectance90;

    vec3 surfaceToCamera = u_cameraPosition.xyz - v_position;
    float eyeDistance = length(surfaceToCamera);

    vec3 n = EMBER_NORMAL(getNormal());                             // normal at surface point
    vec3 v = surfaceToCamera / eyeDistance;        // Vector from surface point to camera
    vec3 reflection = -normalize(reflect(v, n));

    float NdotV = clamp(abs(dot(n, v)), 0.001, 1.0);

#ifdef EMBER_HDR
    // Where the surface turns a lot within a pixel its highlight is wider (F3-158): metal far away does not sparkle.
    // After "Geometric Specular Antialiasing" (Tokuyoshi, Kaplanyan 2019).
    vec3 emberTurnX = dFdx(n);
    vec3 emberTurnY = dFdy(n);
    float emberTurn = 0.25 * (dot(emberTurnX, emberTurnX) + dot(emberTurnY, emberTurnY));
    alphaRoughness = sqrt(clamp(alphaRoughness * alphaRoughness + min(2.0 * emberTurn, 0.18), 0.0, 1.0));
    perceptualRoughness = sqrt(alphaRoughness);
#endif

    PBRSurfaceInfo pbrSurface = PBRSurfaceInfo(
    	n,
		v,
		NdotV,
		perceptualRoughness,
		metallic,
		specularEnvironmentR0,
		specularEnvironmentR90,
		alphaRoughness,
		diffuseColor,
		specularColor,
		getThickness(),
		specularWeight
#ifdef iridescenceFlag
		, 0.0, 0.0, 0.0, vec3(0.0), vec3(0.0)
#endif
    );

#ifdef iridescenceFlag
    pbrSurface = getIridescenceInfo(pbrSurface);
#endif

    vec3 f_diffuse = vec3(0.0);
    vec3 f_specular = vec3(0.0);
    vec3 f_transmission = vec3(0.0);

    // Calculate lighting contribution from image based lighting source (IBL)

#if defined(emberSurroundingsFlag) && !defined(EMBER_DRAWN_LIGHT)
    vec2 emberReflectance = ember_reflectance(perceptualRoughness, NdotV);
    float emberAll = emberReflectance.x + emberReflectance.y;
    // what a rough surface's facets send to each other comes out after more bounces, each with the surface's colour
    vec3 emberMirror = (specularColor * emberReflectance.x + emberReflectance.y * reflectance90) * specularWeight
            / (1.0 - specularColor * (1.0 - emberAll));
    // the matt part gets what is not reflected; diffuseColor has 0.96 of it already
    float emberMatt = (1.0 - 0.04 * emberReflectance.x - emberReflectance.y) / 0.96;
    f_diffuse += ember_softLight(n) * diffuseColor * emberMatt;
    f_specular += ember_reflected(n, reflection, perceptualRoughness) * emberMirror;
    f_transmission += ember_reflected(-v, -v, perceptualRoughness) * diffuseColor;
    vec3 ambientColor = vec3(0.0, 0.0, 0.0);
#elif defined(USE_IBL) && defined(ambientLightFlag)
    PBRLightContribs contribIBL = getIBLContribution(pbrSurface, n, reflection);
    f_diffuse += contribIBL.diffuse * EMBER_AMBIENT(n);
    f_specular += contribIBL.specular * EMBER_AMBIENT(n);
    f_transmission += contribIBL.transmission * EMBER_AMBIENT(n);
    vec3 ambientColor = vec3(0.0, 0.0, 0.0);
#elif defined(USE_IBL)
    PBRLightContribs contribIBL = getIBLContribution(pbrSurface, n, reflection);
    f_diffuse += contribIBL.diffuse;
    f_specular += contribIBL.specular;
    f_transmission += contribIBL.transmission;
    vec3 ambientColor = vec3(0.0, 0.0, 0.0);
#elif defined(ambientLightFlag)
    vec3 ambientColor = EMBER_AMBIENT(n) * pbrSurface.diffuseColor;
#else
    vec3 ambientColor = vec3(0.0, 0.0, 0.0);
#endif

#if defined(emberCornersFlag) && defined(colorFlag) && !defined(occlusionTextureFlag) && !defined(EMBER_OPEN)
#define EMBER_OPEN EMBER_CORNERS   // F3-167
#endif
    // Apply ambient occlusion only to ambient light
#ifdef emberOcclusionFlag
    float open = ember_open();   // F3-157; of it and the material's own the darker one counts
#ifdef EMBER_OPEN
    open = min(open, EMBER_OPEN);   // F3-160
#endif
#ifdef occlusionTextureFlag
    open = min(open, mix(1.0, texture2D(u_OcclusionSampler, v_occlusionUV).r, u_OcclusionStrength));
#endif
    f_diffuse *= open;
    f_specular *= ember_openReflection(open, NdotV, alphaRoughness);
    ambientColor *= open;
#elif defined(EMBER_OPEN)
    f_diffuse *= EMBER_OPEN;
    f_specular *= EMBER_OPEN;
    ambientColor *= EMBER_OPEN;
#elif defined(occlusionTextureFlag)
    float ao = texture2D(u_OcclusionSampler, v_occlusionUV).r;
    f_diffuse = mix(f_diffuse, f_diffuse * ao, u_OcclusionStrength);
    f_specular = mix(f_specular, f_specular * ao, u_OcclusionStrength);
#endif


#if (numDirectionalLights > 0)
    // Directional lights calculation
    PBRLightContribs contrib0 = getDirectionalLightContribution(pbrSurface, u_dirLights[0]);
#ifdef emberCloudShadowFlag
    float clouds = ember_cloudShadow();   // F3-166
    contrib0.diffuse *= clouds;
    contrib0.specular *= clouds;
    contrib0.transmission *= clouds;
#endif
#ifdef shadowMapFlag
    float shadows = EMBER_SHADOW_FADE(EMBER_SHADOW_TERM(getShadow()));
    f_diffuse += contrib0.diffuse * shadows;
    f_specular += contrib0.specular * shadows;
    f_transmission += contrib0.transmission * shadows; // TODO does transmission affected by shadows ?
#else
    f_diffuse += contrib0.diffuse;
    f_specular += contrib0.specular;
    f_transmission += contrib0.transmission;
#endif

    for(int i=1 ; i<numDirectionalLights ; i++){
    	PBRLightContribs contrib = getDirectionalLightContribution(pbrSurface, u_dirLights[i]);
        f_diffuse += contrib.diffuse;
        f_specular += contrib.specular;
        f_transmission += contrib.transmission;
    }
#endif

#if (numPointLights > 0)
    // Point lights calculation
    for(int i=0 ; i<numPointLights ; i++){
    	PBRLightContribs contrib = getPointLightContribution(pbrSurface, u_pointLights[i]);
    	f_diffuse += contrib.diffuse;
    	f_specular += contrib.specular;
    	f_transmission += contrib.transmission;
    }
#endif // numPointLights

#if (numSpotLights > 0)
    // Spot lights calculation
#ifdef EMBER_SPOT_SHADOW
    ember_findSpotShadow();
#endif
    for(int i=0 ; i<numSpotLights ; i++){
    	PBRLightContribs contrib = getSpotLightContribution(pbrSurface, u_spotLights[i]);
    	f_diffuse += contrib.diffuse;
    	f_specular += contrib.specular;
    	f_transmission += contrib.transmission;
    }
#endif // numSpotLights

#ifdef emberLampsFlag
    // The lamps of this point's block (F3-156)
    vec3 lampDx = dFdx(v_position);
    vec3 lampDy = dFdy(v_position);
    uvec2 lampList = ember_lampList();
    for (uint i = 0u; i < lampList.y; i++) {
        vec3 l;
        vec3 lamp = ember_lamp(lampList.x + i, lampDx, lampDy, l);
        if (max(lamp.r, max(lamp.g, lamp.b)) > 0.0) {
            PBRLightContribs contrib = getLightContribution(pbrSurface, l, lamp);
            f_diffuse += contrib.diffuse;
            f_specular += contrib.specular;
            f_transmission += contrib.transmission;
        }
    }
#endif

    // mix diffuse with transmission
#ifdef transmissionFlag
    f_diffuse = mix(f_diffuse, f_transmission, getTransmissionFactor());
#endif

    vec3 color = ambientColor + f_diffuse + f_specular;
#ifdef EMBER_SUN_COLOUR
    color *= EMBER_SUN_COLOUR;
#endif

    // Add emissive
#if defined(emissiveTextureFlag) && defined(emissiveColorFlag)
    vec3 emissive = SRGBtoLINEAR(texture2D(u_emissiveTexture, v_emissiveUV)).rgb * u_emissiveColor.rgb;
#elif defined(emissiveTextureFlag)
    vec3 emissive = SRGBtoLINEAR(texture2D(u_emissiveTexture, v_emissiveUV)).rgb;
#elif defined(emissiveColorFlag)
    vec3 emissive = u_emissiveColor.rgb;
#endif

#if defined(emissiveTextureFlag) || defined(emissiveColorFlag)
    color += emissive;
#endif

    return color;
#endif
}
