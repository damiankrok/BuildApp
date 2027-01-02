#import "FilamentGpu.h"

#include <backend/PixelBufferDescriptor.h>
#include <filament/Box.h>
#include <filament/Camera.h>
#include <filament/ColorGrading.h>
#include <filament/Engine.h>
#include <filament/Fence.h>
#include <filament/IndexBuffer.h>
#include <filament/IndirectLight.h>
#include <filament/LightManager.h>
#include <filament/Material.h>
#include <filament/MaterialInstance.h>
#include <filament/RenderableManager.h>
#include <filament/Renderer.h>
#include <filament/Scene.h>
#include <filament/Skybox.h>
#include <filament/SwapChain.h>
#include <filament/Texture.h>
#include <filament/TextureSampler.h>
#include <filament/ToneMapper.h>
#include <filament/TransformManager.h>
#include <filament/VertexBuffer.h>
#include <filament/View.h>
#include <filament/Viewport.h>
#include <utils/Entity.h>
#include <utils/EntityManager.h>

#include <memory>
#include <stdlib.h>
#include <string.h>

using namespace filament;
using namespace filament::math;
using utils::Entity;
using utils::EntityManager;

namespace {

template<typename T> T* as(int64_t at) { return reinterpret_cast<T*>(at); }
int64_t number(void const* p) { return reinterpret_cast<int64_t>(p); }
Entity named(int32_t entity) { return Entity::import(entity); }
Box boxOf(void* six) { auto n = static_cast<float const*>(six); return Box{ { n[0], n[1], n[2] }, { n[3], n[4], n[5] } }; }
mat4f matrixOf(void const* sixteen) { mat4f m; memcpy(&m, sixteen, sizeof(m)); return m; }

/** What Kotlin lends for a call is kept until the phone's graphics have read it. */
void* kept(void const* data, size_t size) { void* copy = malloc(size); memcpy(copy, data, size); return copy; }
void drop(void* copy, size_t, void*) { free(copy); }

} // namespace

@implementation FilamentGpu

- (int64_t)engine { return number(Engine::create(Engine::Backend::METAL)); }
- (void)flushEngine:(int64_t)engine wait:(BOOL)wait { if (wait) as<Engine>(engine)->flushAndWait(); else as<Engine>(engine)->flush(); }

- (void)destroyEngine:(int64_t)at kind:(int32_t)kind thing:(int64_t)thing {
    Engine* engine = as<Engine>(at);
    switch (kind) {
        case 0: Engine::destroy(engine); break;
        case 1: engine->destroy(as<Renderer>(thing)); break;
        case 2: engine->destroy(as<Scene>(thing)); break;
        case 3: engine->destroy(as<View>(thing)); break;
        case 4: engine->destroy(as<SwapChain>(thing)); break;
        case 5: engine->destroy(as<Material>(thing)); break;
        case 6: engine->destroy(as<MaterialInstance>(thing)); break;
        case 7: engine->destroy(as<VertexBuffer>(thing)); break;
        case 8: engine->destroy(as<IndexBuffer>(thing)); break;
        case 9: engine->destroy(as<Texture>(thing)); break;
        case 10: engine->destroy(as<Skybox>(thing)); break;
        case 11: engine->destroy(as<IndirectLight>(thing)); break;
        case 12: engine->destroy(as<ColorGrading>(thing)); break;
        case 13: engine->destroyCameraComponent(named((int32_t)thing)); break;
    }
}

- (int64_t)makeEngine:(int64_t)engine kind:(int32_t)kind {
    switch (kind) {
        case 1: return number(as<Engine>(engine)->createRenderer());
        case 2: return number(as<Engine>(engine)->createScene());
        case 3: return number(as<Engine>(engine)->createView());
    }
    return 0;
}

- (int32_t)entity { return Entity::smuggle(EntityManager::get().create()); }
- (void)destroyEntityEntity:(int32_t)entity { EntityManager::get().destroy(named(entity)); }

// MARK: the camera

- (int64_t)cameraEngine:(int64_t)engine entity:(int32_t)entity { return number(as<Engine>(engine)->createCamera(named(entity))); }
- (void)lensCamera:(int64_t)camera fov:(double)fov aspect:(double)aspect near:(double)nearest far:(double)farthest vertical:(BOOL)vertical {
    as<Camera>(camera)->setProjection(fov, aspect, nearest, farthest, vertical ? Camera::Fov::VERTICAL : Camera::Fov::HORIZONTAL);
}
- (void)boxCamera:(int64_t)camera ortho:(BOOL)ortho sides:(void*)sides {
    auto n = static_cast<double const*>(sides);
    as<Camera>(camera)->setProjection(ortho ? Camera::Projection::ORTHO : Camera::Projection::PERSPECTIVE, n[0], n[1], n[2], n[3], n[4], n[5]);
}
- (void)lookCamera:(int64_t)camera nine:(void*)nine {
    auto n = static_cast<double const*>(nine);
    as<Camera>(camera)->lookAt(double3{ n[0], n[1], n[2] }, double3{ n[3], n[4], n[5] }, double3{ n[6], n[7], n[8] });
}
- (void)frameCamera:(int64_t)camera scaleX:(double)sx scaleY:(double)sy shiftX:(double)dx shiftY:(double)dy {
    as<Camera>(camera)->setScaling(double2{ sx, sy }); as<Camera>(camera)->setShift(double2{ dx, dy });
}
- (void)exposureCamera:(int64_t)camera aperture:(float)aperture shutter:(float)shutter iso:(float)iso { as<Camera>(camera)->setExposure(aperture, shutter, iso); }

// MARK: frames

- (int64_t)swapChainEngine:(int64_t)engine layer:(id)layer flags:(int64_t)flags { return number(as<Engine>(engine)->createSwapChain((__bridge void*)layer, (uint64_t)flags)); }
- (BOOL)beginRenderer:(int64_t)renderer chain:(int64_t)chain nanos:(int64_t)nanos { return as<Renderer>(renderer)->beginFrame(as<SwapChain>(chain), (uint64_t)nanos); }
- (void)renderRenderer:(int64_t)renderer view:(int64_t)view { as<Renderer>(renderer)->render(as<View>(view)); }
- (void)endRenderer:(int64_t)renderer { as<Renderer>(renderer)->endFrame(); }
- (void)clearRenderer:(int64_t)renderer rgba:(void*)rgba clear:(BOOL)clear discard:(BOOL)discard {
    auto c = static_cast<float const*>(rgba);
    Renderer::ClearOptions o; o.clearColor = { c[0], c[1], c[2], c[3] }; o.clear = clear; o.discard = discard;
    as<Renderer>(renderer)->setClearOptions(o);
}

// MARK: the view

- (void)viewOfView:(int64_t)view scene:(int64_t)scene camera:(int64_t)camera { as<View>(view)->setScene(as<Scene>(scene)); as<View>(view)->setCamera(as<Camera>(camera)); }
- (void)viewportView:(int64_t)view x:(int32_t)x y:(int32_t)y width:(int32_t)width height:(int32_t)height { as<View>(view)->setViewport(Viewport{ x, y, (uint32_t)width, (uint32_t)height }); }

- (void)settingView:(int64_t)at what:(int32_t)what numbers:(void*)numbers count:(int32_t)count {
    View* v = as<View>(at); auto n = static_cast<float const*>(numbers);
    auto level = [](float q) { return static_cast<View::QualityLevel>((int)q); };
    switch (what) {
        case 0: v->setPostProcessingEnabled(n[0] != 0); break;
        case 1: v->setAntiAliasing(n[0] != 0 ? View::AntiAliasing::FXAA : View::AntiAliasing::NONE); break;
        case 2: { View::MultiSampleAntiAliasingOptions o; o.enabled = n[0] != 0; o.sampleCount = (uint8_t)n[1]; v->setMultiSampleAntiAliasingOptions(o); break; }
        case 3: v->setShadowingEnabled(n[0] != 0); break;
        case 4: v->setShadowType(static_cast<View::ShadowType>((int)n[0])); break;
        case 5: { View::SoftShadowOptions o; o.penumbraScale = n[0]; o.penumbraRatioScale = n[1]; v->setSoftShadowOptions(o); break; }
        case 6: {
            View::DynamicResolutionOptions o; o.enabled = n[0] != 0; o.homogeneousScaling = n[1] != 0; o.minScale = { n[2], n[2] }; o.maxScale = { n[3], n[3] }; o.sharpness = n[4]; o.quality = level(n[5]);
            v->setDynamicResolutionOptions(o); break;
        }
        case 7: { View::RenderQuality o; o.hdrColorBuffer = level(n[0]); v->setRenderQuality(o); break; }
        case 8: {
            View::AmbientOcclusionOptions o; o.enabled = n[0] != 0; o.radius = n[1]; o.power = n[2]; o.bias = n[3]; o.resolution = n[4]; o.intensity = n[5]; o.bilateralThreshold = n[6];
            o.quality = level(n[7]); o.lowPassFilter = level(n[8]); o.upsampling = level(n[9]); o.bentNormals = n[10] != 0; o.minHorizonAngleRad = n[11];
            v->setAmbientOcclusionOptions(o); break;
        }
        case 9: {
            View::BloomOptions o; o.enabled = n[0] != 0; o.strength = n[1]; o.resolution = (uint32_t)n[2]; o.levels = (uint8_t)n[3]; o.blendMode = n[4] != 0 ? View::BloomOptions::BlendMode::INTERPOLATE : View::BloomOptions::BlendMode::ADD;
            o.threshold = n[5] != 0; o.highlight = n[6]; o.quality = level(n[7]);
            v->setBloomOptions(o); break;
        }
        case 10: { View::VignetteOptions o; o.enabled = n[0] != 0; o.midPoint = n[1]; o.roundness = n[2]; o.feather = n[3]; o.color = { n[4], n[5], n[6], n[7] }; v->setVignetteOptions(o); break; }
        case 11: {
            View::FogOptions o; o.enabled = n[0] != 0; o.distance = n[1]; o.cutOffDistance = n[2]; o.maximumOpacity = n[3]; o.height = n[4]; o.heightFalloff = n[5]; o.color = { n[6], n[7], n[8] };
            o.density = n[9]; o.inScatteringStart = n[10]; o.inScatteringSize = n[11]; o.fogColorFromIbl = n[12] != 0;
            v->setFogOptions(o); break;
        }
        case 12: v->setBlendMode(n[0] != 0 ? View::BlendMode::OPAQUE : View::BlendMode::TRANSLUCENT); break;
        case 13: v->setDithering(n[0] != 0 ? View::Dithering::TEMPORAL : View::Dithering::NONE); break;
        case 14: v->setVisibleLayers((uint8_t)n[0], (uint8_t)n[1]); break;
    }
}
- (void)gradingView:(int64_t)view grading:(int64_t)grading { as<View>(view)->setColorGrading(as<ColorGrading>(grading)); }
- (void)pickView:(int64_t)view x:(int32_t)x y:(int32_t)y heard:(id<SharedPicked>)heard {
    View::PickingQuery& q = as<View>(view)->pick((uint32_t)x, (uint32_t)y, nullptr, [](View::PickingQueryResult const& r, View::PickingQuery* q) {
        id<SharedPicked> to = CFBridgingRelease(q->storage[0]);
        [to heardEntity:Entity::smuggle(r.renderable) depth:r.depth x:r.fragCoords.x y:r.fragCoords.y z:r.fragCoords.z];
    });
    q.storage[0] = const_cast<void*>(CFBridgingRetain(heard));
}

// MARK: the scene and its sky

- (void)sceneEntityScene:(int64_t)scene entity:(int32_t)entity present:(BOOL)present { if (present) as<Scene>(scene)->addEntity(named(entity)); else as<Scene>(scene)->remove(named(entity)); }
- (void)skyScene:(int64_t)scene skybox:(int64_t)skybox light:(int64_t)light { as<Scene>(scene)->setSkybox(as<Skybox>(skybox)); as<Scene>(scene)->setIndirectLight(as<IndirectLight>(light)); }
- (int64_t)skyboxEngine:(int64_t)engine texture:(int64_t)texture sun:(BOOL)sun colour:(void*)colour {
    Skybox::Builder b; auto c = static_cast<float const*>(colour);
    if (texture) b.environment(as<Texture>(texture)); else b.color({ c[0], c[1], c[2], c[3] });
    return number(b.showSun(sun).build(*as<Engine>(engine)));
}
- (void)skyColourSkybox:(int64_t)skybox colour:(void*)colour { auto c = static_cast<float const*>(colour); as<Skybox>(skybox)->setColor({ c[0], c[1], c[2], c[3] }); }
- (int64_t)ambientEngine:(int64_t)engine reflections:(int64_t)reflections bands:(int32_t)bands harmonics:(void*)harmonics intensity:(float)intensity rotation:(void*)rotation {
    IndirectLight::Builder b;
    if (reflections) b.reflections(as<Texture>(reflections));
    if (harmonics) b.irradiance((uint8_t)bands, static_cast<float3 const*>(harmonics));
    if (rotation) { mat3f m; memcpy(&m, rotation, sizeof(m)); b.rotation(m); }
    return number(b.intensity(intensity).build(*as<Engine>(engine)));
}
- (void)ambientStrengthLight:(int64_t)light intensity:(float)intensity { as<IndirectLight>(light)->setIntensity(intensity); }

- (int64_t)coloursEngine:(int64_t)engine curve:(int32_t)curve quality:(int32_t)quality steps:(void*)steps count:(int32_t)count {
    std::unique_ptr<ToneMapper> tone;
    switch (curve) {
        case 0: tone = std::make_unique<LinearToneMapper>(); break;
        case 1: tone = std::make_unique<ACESLegacyToneMapper>(); break;
        case 2: tone = std::make_unique<ACESToneMapper>(); break;
        case 3: tone = std::make_unique<FilmicToneMapper>(); break;
        default: tone = std::make_unique<AgxToneMapper>(static_cast<AgxToneMapper::AgxLook>(curve - 4)); break;
    }
    ColorGrading::Builder b;
    b.quality(static_cast<ColorGrading::QualityLevel>(quality)).toneMapper(tone.get());
    auto s = static_cast<float const*>(steps);
    for (int i = 0; i + 1 < count;) {
        int const what = (int)s[i]; float const* n = s + i + 2; i += 2 + (int)s[i + 1];
        auto three = [n](int at) { return float3{ n[at], n[at + 1], n[at + 2] }; };
        auto four = [n](int at) { return float4{ n[at], n[at + 1], n[at + 2], n[at + 3] }; };
        switch (what) {
            case 0: b.exposure(n[0]); break;
            case 1: b.nightAdaptation(n[0]); break;
            case 2: b.whiteBalance(n[0], n[1]); break;
            case 3: b.contrast(n[0]); break;
            case 4: b.vibrance(n[0]); break;
            case 5: b.saturation(n[0]); break;
            case 6: b.shadowsMidtonesHighlights(four(0), four(4), four(8), four(12)); break;
            case 7: b.slopeOffsetPower(three(0), three(3), three(6)); break;
            case 8: b.curves(three(0), three(3), three(6)); break;
            case 9: b.luminanceScaling(n[0] != 0); break;
            case 10: b.gamutMapping(n[0] != 0); break;
            case 11: b.channelMixer(three(0), three(3), three(6)); break;
        }
    }
    return number(b.build(*as<Engine>(engine)));
}

// MARK: materials

- (int64_t)materialEngine:(int64_t)engine data:(void*)data size:(int32_t)size { return number(Material::Builder().package(data, (size_t)size).build(*as<Engine>(engine))); }
- (void)compileEngine:(int64_t)engine material:(int64_t)material high:(BOOL)high variants:(int32_t)variants heard:(id<SharedDone>)heard {
    as<Material>(material)->compile(high ? Material::CompilerPriorityQueue::HIGH : Material::CompilerPriorityQueue::LOW, static_cast<UserVariantFilterMask>(variants), nullptr, [heard](Material*) { [heard done]; });
}
- (int64_t)instanceMaterial:(int64_t)material name:(NSString*)name { return number(as<Material>(material)->createInstance(name ? name.UTF8String : nullptr)); }
- (BOOL)hasParameterMaterial:(int64_t)material name:(NSString*)name { return as<Material>(material)->hasParameter(name.UTF8String); }

- (void)floatsInstance:(int64_t)instance name:(NSString*)name numbers:(void*)numbers width:(int32_t)width count:(int32_t)count {
    MaterialInstance* m = as<MaterialInstance>(instance); char const* k = name.UTF8String; auto n = static_cast<float const*>(numbers);
    bool const one = count == 1;
    switch (width) {
        case 1: if (one) m->setParameter(k, n[0]); else m->setParameter(k, n, (size_t)count); break;
        case 2: { auto v = reinterpret_cast<float2 const*>(n); if (one) m->setParameter(k, *v); else m->setParameter(k, v, (size_t)count); break; }
        case 3: { auto v = reinterpret_cast<float3 const*>(n); if (one) m->setParameter(k, *v); else m->setParameter(k, v, (size_t)count); break; }
        case 4: { auto v = reinterpret_cast<float4 const*>(n); if (one) m->setParameter(k, *v); else m->setParameter(k, v, (size_t)count); break; }
        case 9: { auto v = reinterpret_cast<mat3f const*>(n); if (one) m->setParameter(k, *v); else m->setParameter(k, v, (size_t)count); break; }
        case 16: { auto v = reinterpret_cast<mat4f const*>(n); if (one) m->setParameter(k, *v); else m->setParameter(k, v, (size_t)count); break; }
    }
}
- (void)intsInstance:(int64_t)instance name:(NSString*)name numbers:(void*)numbers width:(int32_t)width {
    MaterialInstance* m = as<MaterialInstance>(instance); auto n = static_cast<int32_t const*>(numbers);
    switch (width) {
        case 1: m->setParameter(name.UTF8String, n[0]); break;
        case 2: m->setParameter(name.UTF8String, int2{ n[0], n[1] }); break;
        case 3: m->setParameter(name.UTF8String, int3{ n[0], n[1], n[2] }); break;
        case 4: m->setParameter(name.UTF8String, int4{ n[0], n[1], n[2], n[3] }); break;
    }
}
- (void)flagInstance:(int64_t)instance name:(NSString*)name value:(BOOL)value { as<MaterialInstance>(instance)->setParameter(name.UTF8String, (bool)value); }
- (void)pictureInstance:(int64_t)instance name:(NSString*)name texture:(int64_t)texture sampler:(int32_t)p {
    using Min = TextureSampler::MinFilter; using Mag = TextureSampler::MagFilter; using Wrap = TextureSampler::WrapMode;
    TextureSampler s(static_cast<Min>(p & 15), static_cast<Mag>(p >> 4 & 15), static_cast<Wrap>(p >> 8 & 15), static_cast<Wrap>(p >> 12 & 15), static_cast<Wrap>(p >> 16 & 15));
    s.setAnisotropy((float)(1 << (p >> 20 & 7)));
    as<MaterialInstance>(instance)->setParameter(name.UTF8String, as<Texture>(texture), s);
}
- (void)stateInstance:(int64_t)instance what:(int32_t)what a:(float)a b:(float)b {
    MaterialInstance* m = as<MaterialInstance>(instance); using Culling = MaterialInstance::CullingMode;
    switch (what) {
        case 0: m->setPolygonOffset(a, b); break;
        case 1: m->setDepthWrite(a != 0); break;
        case 2: m->setDepthCulling(a != 0); break;
        case 3: m->setCullingMode(static_cast<Culling>((int)a), static_cast<Culling>((int)b)); break;
        case 4: m->setDoubleSided(a != 0); break;
        case 5: m->setColorWrite(a != 0); break;
        case 6: m->setMaskThreshold(a); break;
    }
}

// MARK: shapes

- (int64_t)verticesEngine:(int64_t)engine count:(int32_t)count slots:(int32_t)slots attributes:(void*)attributes numbers:(int32_t)numbers {
    VertexBuffer::Builder b; b.vertexCount((uint32_t)count).bufferCount((uint8_t)slots);
    auto n = static_cast<int32_t const*>(attributes);
    for (int i = 0; i < numbers; i += 6) {
        auto const a = static_cast<VertexAttribute>(n[i]);
        b.attribute(a, (uint8_t)n[i + 1], static_cast<VertexBuffer::AttributeType>(n[i + 2]), (uint32_t)n[i + 3], (uint8_t)n[i + 4]);
        if (n[i + 5]) b.normalized(a);
    }
    return number(b.build(*as<Engine>(engine)));
}
- (void)fillVerticesEngine:(int64_t)engine buffer:(int64_t)buffer slot:(int32_t)slot data:(void*)data size:(int32_t)size at:(int32_t)at {
    as<VertexBuffer>(buffer)->setBufferAt(*as<Engine>(engine), (uint8_t)slot, VertexBuffer::BufferDescriptor(kept(data, (size_t)size), (size_t)size, drop), (uint32_t)at);
}
- (int64_t)indicesEngine:(int64_t)engine count:(int32_t)count wide:(BOOL)wide {
    return number(IndexBuffer::Builder().indexCount((uint32_t)count).bufferType(wide ? IndexBuffer::IndexType::UINT : IndexBuffer::IndexType::USHORT).build(*as<Engine>(engine)));
}
- (void)fillIndicesEngine:(int64_t)engine buffer:(int64_t)buffer data:(void*)data size:(int32_t)size at:(int32_t)at {
    as<IndexBuffer>(buffer)->setBuffer(*as<Engine>(engine), IndexBuffer::BufferDescriptor(kept(data, (size_t)size), (size_t)size, drop), (uint32_t)at);
}
- (int64_t)textureEngine:(int64_t)engine seven:(void*)seven {
    static constexpr Texture::InternalFormat FORMATS[] = { Texture::InternalFormat::R8, Texture::InternalFormat::RG8, Texture::InternalFormat::RGBA8, Texture::InternalFormat::SRGB8_A8, Texture::InternalFormat::R16F,
        Texture::InternalFormat::RG16F, Texture::InternalFormat::RGBA16F, Texture::InternalFormat::R11F_G11F_B10F, Texture::InternalFormat::R32F, Texture::InternalFormat::RGBA32F };
    auto n = static_cast<int32_t const*>(seven);
    return number(Texture::Builder().width((uint32_t)n[0]).height((uint32_t)n[1]).depth((uint32_t)n[2]).levels((uint8_t)n[3]).sampler(static_cast<Texture::Sampler>(n[4])).format(FORMATS[n[5]])
            .usage(static_cast<Texture::Usage>(n[6])).build(*as<Engine>(engine)));
}
- (void)fillTextureEngine:(int64_t)engine texture:(int64_t)texture nine:(void*)nine data:(void*)data size:(int32_t)size {
    auto n = static_cast<int32_t const*>(nine);
    Texture::PixelBufferDescriptor pixels(kept(data, (size_t)size), (size_t)size, static_cast<Texture::Format>(n[7]), static_cast<Texture::Type>(n[8]), drop);
    as<Texture>(texture)->setImage(*as<Engine>(engine), (size_t)n[0], (uint32_t)n[1], (uint32_t)n[2], (uint32_t)n[3], (uint32_t)n[4], (uint32_t)n[5], (uint32_t)n[6], std::move(pixels));
}
- (void)mipmapsEngine:(int64_t)engine texture:(int64_t)texture { as<Texture>(texture)->generateMipmaps(*as<Engine>(engine)); }

- (void)shapeEngine:(int64_t)engine entity:(int32_t)entity parts:(void*)parts count:(int32_t)count options:(void*)options box:(void*)box {
    auto p = static_cast<int64_t const*>(parts); auto o = static_cast<int32_t const*>(options);
    RenderableManager::Builder b((size_t)count);
    for (int i = 0; i < count; i++, p += 7) {
        if (p[1] && p[2]) b.geometry((size_t)i, static_cast<RenderableManager::PrimitiveType>(p[0]), as<VertexBuffer>(p[1]), as<IndexBuffer>(p[2]), (size_t)p[3], (size_t)p[4]);
        if (p[5]) b.material((size_t)i, as<MaterialInstance>(p[5]));
        if (p[6]) b.blendOrder((size_t)i, (uint16_t)p[6]);
    }
    b.boundingBox(boxOf(box)).castShadows(o[0] != 0).receiveShadows(o[1] != 0).priority((uint8_t)o[2]).culling(o[3] != 0).fog(o[6] != 0);
    for (unsigned c = 0; c < 8; c++) b.lightChannel(c, (o[4] >> c & 1) != 0);
    if (o[5] > 1) b.instances((size_t)o[5]);
    b.build(*as<Engine>(engine), named(entity));
}
- (void)shapeMaterialEngine:(int64_t)engine entity:(int32_t)entity part:(int32_t)part instance:(int64_t)instance {
    auto& m = as<Engine>(engine)->getRenderableManager(); m.setMaterialInstanceAt(m.getInstance(named(entity)), (size_t)part, as<MaterialInstance>(instance));
}
- (void)shapeGeometryEngine:(int64_t)engine entity:(int32_t)entity part:(int32_t)part kind:(int32_t)kind vertices:(int64_t)vertices indices:(int64_t)indices from:(int32_t)from count:(int32_t)count {
    auto& m = as<Engine>(engine)->getRenderableManager();
    m.setGeometryAt(m.getInstance(named(entity)), (size_t)part, static_cast<RenderableManager::PrimitiveType>(kind), as<VertexBuffer>(vertices), as<IndexBuffer>(indices), (size_t)from, (size_t)count);
}
- (void)shapeBoxEngine:(int64_t)engine entity:(int32_t)entity box:(void*)box { auto& m = as<Engine>(engine)->getRenderableManager(); m.setAxisAlignedBoundingBox(m.getInstance(named(entity)), boxOf(box)); }
- (void)shapeOptionEngine:(int64_t)engine entity:(int32_t)entity what:(int32_t)what value:(int32_t)value {
    auto& m = as<Engine>(engine)->getRenderableManager(); auto const i = m.getInstance(named(entity));
    switch (what) {
        case 0: m.setCastShadows(i, value != 0); break;
        case 1: m.setReceiveShadows(i, value != 0); break;
        case 2: m.setPriority(i, (uint8_t)value); break;
        case 3: m.setCulling(i, value != 0); break;
    }
}
- (void)dropComponentsEngine:(int64_t)engine entity:(int32_t)entity { as<Engine>(engine)->destroy(named(entity)); }

// MARK: lights

- (void)lightEngine:(int64_t)engine entity:(int32_t)entity kind:(int32_t)kind numbers:(void*)numbers count:(int32_t)count {
    auto n = static_cast<float const*>(numbers); auto const type = static_cast<LightManager::Type>(kind);
    LightManager::ShadowOptions s;
    s.mapSize = (uint32_t)n[17]; s.shadowCascades = (uint8_t)n[18]; s.constantBias = n[19]; s.normalBias = n[20]; s.shadowFar = n[21]; s.shadowNearHint = n[22]; s.shadowFarHint = n[23];
    s.stable = n[24] != 0; s.lispsm = n[25] != 0; s.screenSpaceContactShadows = n[26] != 0; s.stepCount = (uint8_t)n[27]; s.maxShadowDistance = n[28]; s.shadowBulbRadius = n[29];
    for (int i = 0; i < 3; i++) s.cascadeSplitPositions[i] = n[30 + i];
    s.polygonOffsetConstant = n[33]; s.polygonOffsetSlope = n[34];
    LightManager::Builder b(type);
    b.castShadows(n[0] != 0).shadowOptions(s).position({ n[3], n[4], n[5] }).direction({ n[6], n[7], n[8] }).color({ n[9], n[10], n[11] }).falloff(n[14]);
    for (unsigned c = 0; c < 8; c++) b.lightChannel(c, ((int)n[1] >> c & 1) != 0);
    if (type == LightManager::Type::SUN) b.sunAngularRadius(n[2]);
    if (type == LightManager::Type::SPOT || type == LightManager::Type::FOCUSED_SPOT) b.spotLightCone(n[15], n[16]);
    if (n[13] != 0) b.intensityCandela(n[12]); else b.intensity(n[12]);
    b.build(*as<Engine>(engine), named(entity));
}
- (void)lightSetEngine:(int64_t)engine entity:(int32_t)entity what:(int32_t)what a:(float)a b:(float)b c:(float)c {
    auto& m = as<Engine>(engine)->getLightManager(); auto const i = m.getInstance(named(entity));
    if (!i) return;
    switch (what) {
        case 0: m.setDirection(i, { a, b, c }); break;
        case 1: m.setPosition(i, { a, b, c }); break;
        case 2: m.setColor(i, { a, b, c }); break;
        case 3: m.setIntensity(i, a); break;
        case 4: m.setIntensityCandela(i, a); break;
        case 5: m.setFalloff(i, a); break;
        case 6: m.setSpotLightCone(i, a, b); break;
        case 7: m.setShadowCaster(i, a != 0); break;
        case 8: m.setSunAngularRadius(i, a); break;
        case 9: m.setSunHaloSize(i, a); break;
        case 10: m.setSunHaloFalloff(i, a); break;
    }
}

// MARK: places

- (void)placeEngine:(int64_t)engine entity:(int32_t)entity matrix:(void*)matrix parent:(int32_t)parent {
    auto& m = as<Engine>(engine)->getTransformManager();
    m.create(named(entity), parent ? m.getInstance(named(parent)) : TransformManager::Instance{}, matrix ? matrixOf(matrix) : mat4f{});
}
- (void)moveEngine:(int64_t)engine entity:(int32_t)entity matrix:(void*)matrix {
    auto& m = as<Engine>(engine)->getTransformManager();
    if (auto const i = m.getInstance(named(entity))) m.setTransform(i, matrixOf(matrix));
}
- (void)placeUnderEngine:(int64_t)engine entity:(int32_t)entity parent:(int32_t)parent {
    auto& m = as<Engine>(engine)->getTransformManager(); m.setParent(m.getInstance(named(entity)), m.getInstance(named(parent)));
}
- (BOOL)placedEngine:(int64_t)engine entity:(int32_t)entity { return as<Engine>(engine)->getTransformManager().hasComponent(named(entity)); }
- (void)togetherEngine:(int64_t)engine open:(BOOL)open {
    auto& m = as<Engine>(engine)->getTransformManager();
    if (open) m.openLocalTransformTransaction(); else m.commitLocalTransformTransaction();
}

@end
