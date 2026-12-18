import * as T from 'three'

// In this scene all batches have world-space vertices. Evaluate the light
// pools in metres, so they stay on the building even when the camera orbits.
// No screen copies, postprocess bloom or additional shadow passes.
const pools = `
uniform float uLit, uSnow, uRain, uPaper;
varying vec3 vHouse;
varying float vUp;
float pool(vec3 p, vec3 centre, vec3 radius) {
  vec3 d = (p-centre)/radius;
  float t = max(0., 1.-dot(d,d));
  return t*t;
}
float lamp(vec3 p,vec2 xz){
  return pool(p,vec3(xz.x,.06,xz.y),vec3(1.53,1.08,1.53));
}
`
const shading = `
vec3 p=vHouse;
float up=smoothstep(.35,.8,vUp);
#ifdef TILE
  float ridge=fract(p.z*3.1);
  outgoingLight*=.86+.14*smoothstep(.04,.18,ridge)+.10*smoothstep(.8,1.,ridge);
  outgoingLight+=uRain*.035*up*vec3(.62,.85,1.);
#endif
#ifdef PANE
  float stripe=sin(15.*(p.x+p.z));
  vec3 hot=mix(vec3(1.,.39,.068),vec3(1.,.8,.415),smoothstep(.0,1.,fract(p.y*.325)));
  hot*=.91+.09*stripe;
  outgoingLight=mix(outgoingLight*.9+.07*vec3(.47,.68,.94),hot,uLit);
#else
  float warm=0.;
  #ifndef TILE
  if(uLit>.01) {
    // French doors, front gable, recessed entry, rear and side glazing
    warm+=pool(p,vec3(-.25,4.0,5.92),vec3(3.05,3.0,1.95));
    warm+=pool(p,vec3(-3.42,1.2,5.96),vec3(2.4,2.7,2.6));
    warm+=pool(p,vec3(-.89,1.1,5.95),vec3(1.75,2.55,3.7));
    warm+=pool(p,vec3(-1.5,2.,-6.64),vec3(5.6,5.9,3.0));
    warm+=pool(p,vec3(2.5,1.26,-4.4),vec3(2.5,2.8,3.4));
    warm+=pool(p,vec3(-5.3,1.2,-1.7),vec3(2.1,2.55,3.8));
    warm+=.94*(lamp(p,vec2(-4.42,7.23))+lamp(p,vec2(-2.01,8.96))
              +lamp(p,vec2(1.84,6.51))+lamp(p,vec2(6.91,5.87))
              +lamp(p,vec2(7.43,-3.45))+lamp(p,vec2(-7.12,-4.01)));
  }
  #endif
  outgoingLight=mix(outgoingLight,vec3(.92,.98,1.)*(.065+.73*uPaper+.23*length(outgoingLight)),uSnow*up*.92);
  outgoingLight+=vec3(1.,.46,.136)*warm*uLit*(.12+.78*diffuseColor.r+.08*uRain);
#endif
`
export function installLighting(materials, scene, land, box) {
  const values = { uLit: { value: 0 }, uRain: { value: 0 }, uSnow: { value: 0 }, uPaper: { value: 0 } }
  for (const [role, mat] of materials) {
    mat.defines = { ...(role === 'glass' ? { PANE: 1 } : {}), ...(role === 'roof' ? { TILE: 1 } : {}) }
    mat.onBeforeCompile = (s) => {
      Object.assign(s.uniforms, values)
      s.vertexShader =
        'varying vec3 vHouse; varying float vUp;\n' +
        s.vertexShader.replace(
          '#include <begin_vertex>',
          '#include <begin_vertex>\nvHouse=position;vUp=normal.y;',
        )
      s.fragmentShader =
        pools +
        s.fragmentShader.replace('#include <opaque_fragment>', shading + '\n#include <opaque_fragment>')
    }
  }
  const lens = document.createElement('canvas')
  lens.width = lens.height = 96
  const ctx = lens.getContext('2d'),
    g = ctx.createRadialGradient(48, 48, 0, 48, 48, 48)
  for (const [k, v] of [
    [0, 1],
    [0.08, 0.72],
    [0.23, 0.32],
    [0.56, 0.075],
    [1, 0],
  ])
    g.addColorStop(k, 'rgba(255,172,64,' + v + ')')
  ctx.fillStyle = g
  ctx.fillRect(0, 0, 96, 96)
  const flare = new T.SpriteMaterial({
    map: new T.CanvasTexture(lens),
    blending: T.AdditiveBlending,
    transparent: true,
    depthWrite: false,
  })
  const lights = new T.Group()
  scene.add(lights)
  for (const [x, z] of [
    [-4.42, 7.23],
    [-2.01, 8.96],
    [1.84, 6.51],
    [6.91, 5.87],
    [7.43, -3.45],
    [-7.12, -4.01],
  ]) {
    box(x, 0.02, z, 0.105, 0.52, 0.105, '#4e4b46')
    const glow = new T.Sprite(flare)
    glow.scale.set(2.2, 2.2, 1)
    glow.position.set(x, 0.35, z)
    lights.add(glow)
    const lamp = new T.Mesh(
      new T.BoxGeometry(0.145, 0.155, 0.145),
      new T.MeshBasicMaterial({ color: '#fff1bc' }),
    )
    lamp.position.set(x, 0.33, z)
    lights.add(lamp)
  }
  return (amount, weather, day) => {
    values.uLit.value = amount
    values.uRain.value = +(weather === 'rain')
    values.uSnow.value = +(weather === 'snow')
    values.uPaper.value = +day
    lights.visible = land.visible && amount > 0
    flare.opacity = amount * 0.85
  }
}

// A single draw call per precipitation type. No per-drop JS updates.
export function precipitation(scene, rand) {
  const t = { value: 0 }
  const create = (snow) => {
    const a = [],
      ends = []
    for (let i = 0; i < (snow ? 1100 : 900); i++) {
      const x = rand() * 32 - 16,
        y = rand() * 21,
        z = rand() * 32 - 16
      a.push(x, y, z)
      ends.push(0)
      if (!snow) {
        a.push(x, y, z)
        ends.push(1)
      }
    }
    const geo = new T.BufferGeometry()
    geo.setAttribute('position', new T.Float32BufferAttribute(a, 3))
    geo.setAttribute('tail', new T.Float32BufferAttribute(ends, 1))
    const material = new T.ShaderMaterial({
      transparent: true,
      depthWrite: false,
      uniforms: { t },
      vertexShader: `
      attribute float tail;
      uniform float t;
      varying float opacity;
      void main(){
        vec3 p=position;
        p.y=mod(p.y-t*${snow ? '1.45' : '13.'},21.)+tail*.54;
        p.x+=${snow ? 'sin(p.y*.53+p.z)*.58' : 'p.y*.20'};
        gl_Position=projectionMatrix*modelViewMatrix*vec4(p,1.);
        gl_PointSize=1.6+1.5*sin(p.z);
        opacity=smoothstep(0.,1.,p.y)*${snow ? '.75' : '.31-.29*tail'};
      }`,
      fragmentShader: 'varying float opacity; void main(){gl_FragColor=vec4(.8,.9,1.,opacity);}',
    })
    const flakes = snow ? new T.Points(geo, material) : new T.LineSegments(geo, material)
    flakes.frustumCulled = false
    flakes.visible = false
    scene.add(flakes)
    return flakes
  }
  const snow = create(true),
    rain = create(false)
  return (kind, time) => {
    t.value = time
    snow.visible = kind === 'snow'
    rain.visible = kind === 'rain'
  }
}
