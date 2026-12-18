import * as T from 'three'
import { mergeGeometries } from 'three/examples/jsm/utils/BufferGeometryUtils.js'
const { meshes, materials } = HOUSE_MODEL
import { installLighting, precipitation } from './lighting.js'

export function createScene(canvasHost, showPins, choose) {
  const scene = new T.Scene(),
    render = new T.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'low-power' })
  canvasHost.append(render.domElement)
  render.shadowMap.autoUpdate = false
  render.shadowMap.enabled = true
  render.shadowMap.type = T.PCFSoftShadowMap
  const cam = new T.OrthographicCamera(-12, 12, 10.5, -10.5, 0.1, 180)
  cam.position.set(30, 26, 43)
  cam.lookAt(0, 1.8, 0)
  const sky = new T.HemisphereLight('#f0f8ff', '#fcebd8', 1.6)
  scene.add(sky)
  const sun = new T.DirectionalLight('#fff0d6', 2.45)
  sun.position.set(-12, 19, 12)
  sun.castShadow = true
  sun.shadow.mapSize.set(1024, 1024)
  Object.assign(sun.shadow.camera, { left: -19, right: 19, top: 17, bottom: -17, near: 0.1, far: 60 })
  sun.shadow.bias = -0.0002
  sun.shadow.normalBias = 0.018
  scene.add(sun)
  let seed = 5193
  function rand() {
    return (seed = (16807 * seed) % 2147483647) / 2147483647
  }
  const group = new T.Group()
  scene.add(group)
  function add(geo, color, x = 0, y = 0, z = 0, par = scene) {
    const m = new T.Mesh(geo, new T.MeshLambertMaterial({ color, side: T.DoubleSide }))
    m.position.set(x, y, z)
    m.castShadow = true
    m.receiveShadow = true
    par.add(m)
    return m
  }
  const color = Object.fromEntries(materials.map((m) => [m.id, m.color]))
  Object.assign(color, {
    'mat-glass': '#77a4b9',
    'mat-roof': '#42536a',
    'mat-gate': '#3e4c54',
    'mat-render-dark': '#35434b',
    'mat-timber': '#b97945',
    'mat-wall': '#faf6ee',
    'mat-chimney': '#928b83',
  })
  for (let s of meshes) {
    let { part, materialId, positions } = s,
      geo = new T.BufferGeometry()
    let c = color[materialId] || '#e3d6c6'
    if (part.includes('FRAME') || part.includes('MULLION')) c = '#3b4751'
    if (part.includes('GLASS') || part === 'RAILING_INFILL') c = '#82aac3'
    if (part === 'ROOF_TRIM' || part === 'ROOF_FLASHING') c = '#344357'
    if (part === 'DOOR_PANEL') c = '#323d44'
    const a = []
    for (let i = 0; i < positions.length; i += 9)
      for (let j of [0, 6, 3])
        a.push(positions[i + j] - 5.4, positions[i + j + 1], 6.9 - positions[i + j + 2])
    geo.setAttribute('position', new T.Float32BufferAttribute(a, 3))
    geo.computeVertexNormals()
    let m = add(geo, c, 0, 0, 0, group)
    m.userData = { part, id: s.objectId, level: s.levelId }
  }
  const land = new T.Group()
  scene.add(land)
  add(new T.CylinderGeometry(11, 10.9, 0.26, 96), '#96785d', 0, -0.52, 0, land)
  add(new T.CylinderGeometry(11, 11, 0.16, 96), '#93aa76', 0, -0.32, 0, land)
  const box = (x, y, z, a, b, c, col) => add(new T.BoxGeometry(a, b, c), col, x, y, z, land)
  box(4.32, -0.215, 7.15, 3.98, 0.09, 3.75, '#d7d2c2')
  for (let i = 0; i < 6; i++) box(-3.22, -0.202, 7.16 + i * 0.62, 1.29, 0.1, 0.475, '#ede5d5')
  function tree(x, z, h) {
    add(new T.CylinderGeometry(0.065, 0.11, h * 0.52, 7), '#80634a', x, h * 0.26 - 0.18, z, land)
    for (let i = 0; i < 4; i++) {
      let a = i * 2.1,
        r = i ? h * 0.164 : 0,
        m = add(
          new T.IcosahedronGeometry(h * (0.227 + rand() * 0.07), 1),
          ['#759941', '#598043', '#96a942', '#628947'][i],
          x + Math.cos(a) * r,
          h * (i ? 0.54 : 0.73),
          z + Math.sin(a) * r,
          land,
        )
      m.scale.y = 1.27
    }
  }
  for (const [x, z, h] of [
    [-8.1, -3, 3.8],
    [-8, -5.3, 2.4],
    [7.55, -4.75, 4.4],
    [8.95, -3.3, 2.6],
    [8.27, 3, 2.3],
    [-6.3, 6.41, 1.6],
    [-5.7, -8, 3.8],
    [0.8, -9.6, 2.9],
  ])
    tree(x, z, h)
  for (let i = 0; i < 27; i++) {
    let a = rand() * 6.28,
      x = Math.sin(a) * 10,
      z = Math.cos(a) * 10
    if (z > 6) continue
    add(
      new T.DodecahedronGeometry(0.2 + rand() * 0.39, 0),
      ['#86a14b', '#5b8847', '#92ae60'][i % 3],
      x,
      -0.065,
      z,
      land,
    )
  }
  const materialsByRole = ['glass', 'roof', 'solid', 'garden'].map((role) => [
    role,
    new T.MeshLambertMaterial({ vertexColors: true, side: T.DoubleSide }),
  ])
  const lighting = installLighting(materialsByRole, scene, land, box)
  const precip = precipitation(scene, rand)
  const rooms = [0, 1].map((level) =>
    group.children
      .filter((m) => m.userData.part === 'ROOM_FLOOR' && m.userData.level === 'lvl-' + level)
      .sort((a, b) => a.userData.id.localeCompare(b.userData.id)),
  )
  const anchors = [
    [
      [326, 284],
      [76, 350],
      [156, 362],
      [221, 347],
      [140, 120],
      [76, 265],
      [218, 189],
    ],
    [
      [141, 350],
      [84, 275],
      [160, 206],
      [84, 201],
      [202, 98],
      [84, 90],
    ],
  ].map((row, level) =>
    row.map(([x, y]) => new T.Vector3((x - 15) / 32 - 5.4, level * 3.05 + 0.025, 6.9 - (443 - y) / 32)),
  )
  const film = new T.Group()
  scene.add(film)
  function batch(list, role) {
    const geometries = list.map((m) => {
      m.updateMatrix()
      const g = m.geometry.index ? m.geometry.toNonIndexed() : m.geometry.clone()
      g.applyMatrix4(m.matrix)
      g.deleteAttribute('uv')
      const rgb = new Float32Array(g.attributes.position.count * 3)
      for (let i = 0; i < rgb.length; i += 3) m.material.color.toArray(rgb, i)
      g.setAttribute('color', new T.BufferAttribute(rgb, 3))
      return g
    })
    const result = new T.Mesh(mergeGeometries(geometries), new Map(materialsByRole).get(role))
    result.castShadow = true
    result.receiveShadow = true
    result.userData.original = result.geometry.attributes.color.array.slice()
    return result
  }
  function role(m) {
    const part = m.userData.part
    return part.includes('GLASS') ? 'glass' : part.startsWith('ROOF') ? 'roof' : 'solid'
  }
  for (const name of ['roof', 'solid', 'glass'])
    film.add(
      batch(
        group.children.filter((m) => role(m) === name),
        name,
      ),
    )
  const garden = batch(land.children, 'garden')
  land.clear()
  land.add(garden)
  // The contact shadow follows the plot, including when zooming or changing tilt.
  const grounding = new T.Mesh(
    new T.PlaneGeometry(27, 27),
    new T.ShaderMaterial({
      transparent: true,
      depthWrite: false,
      vertexShader:
        'varying vec2 coords; void main(){coords=uv; gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
      fragmentShader:
        'varying vec2 coords; void main(){gl_FragColor=vec4(.02,.08,.105,.52*(1.-smoothstep(.34,.495,length(coords-.5))));}',
    }),
  )
  grounding.rotation.x = -Math.PI / 2
  grounding.position.y = -1.05
  scene.add(grounding)
  const smoke = new T.Group()
  scene.add(smoke)
  const puff = new T.IcosahedronGeometry(0.15)
  for (let i = 0; i < 12; i++)
    smoke.add(
      new T.Mesh(puff, new T.MeshBasicMaterial({ transparent: true, depthWrite: false, color: '#dce3e8' })),
    )
  const reduced = matchMedia('(prefers-reduced-motion: reduce)')
  let width,
    height,
    scope = 0,
    index = -1,
    weather = 'clear',
    moving = true,
    dirty = true,
    last = -100,
    frame,
    clock = 0
  let yaw = 0.57,
    pitch = 0.48,
    zoom = 1,
    aim,
    pose,
    startPose,
    started = 0
  const clamp = (x, a, b) => Math.max(a, Math.min(x, b))
  function schedule() {
    if (!frame && !document.hidden) frame = requestAnimationFrame(draw)
  }
  function invalidate() {
    dirty = true
    schedule()
  }
  function resize() {
    if (width === canvasHost.clientWidth && height === canvasHost.clientHeight) return
    width = canvasHost.clientWidth
    height = canvasHost.clientHeight
    render.setPixelRatio(Math.min(window.devicePixelRatio, 2, Math.sqrt(1500000 / (width * height))))
    render.setSize(width, height)
  }
  function updateCamera(pose) {
    const { x, y, z, angle, elevation, scale, cy } = pose
    const h = height / scale,
      w = width / scale
    Object.assign(cam, { left: -w / 2, right: w / 2, top: cy / scale, bottom: cy / scale - h })
    cam.position.set(
      x + Math.sin(angle) * Math.cos(elevation) * 50,
      y + Math.sin(elevation) * 50,
      z + Math.cos(angle) * Math.cos(elevation) * 50,
    )
    cam.lookAt(x, y, z)
    cam.updateProjectionMatrix()
    cam.updateMatrixWorld()
  }
  function place(view, animate) {
    const { top, bottom } = view,
      h = Math.max(100, bottom - top),
      cy = (bottom + top) / 2
    const a = index >= 0 ? anchors[scope - 1][index] : null
    const span = a
      ? [
          [5.9, 4.6, 3.05, 3.05, 10, 2.4, 1.95],
          [3.5, 4, 2.38, 3.24, 5.3, 5.3],
        ][scope - 1][index]
      : 0
    const scale = scope
      ? a
        ? Math.min(width / span, (h / span) * 1.26)
        : Math.min(width / (scope === 1 ? 13.25 : 9), h / 13.55)
      : Math.min(width / 19.4, h / 16.75) * zoom
    aim = {
      x: a ? a.x : scope === 2 ? -1.48 : scope ? 0.65 : 0,
      y: a ? a.y : scope === 2 ? 3.05 : scope ? 0 : 2.55,
      z: a ? a.z : scope ? -0.37 : 0,
      cy,
      scale,
      angle: scope ? 0 : yaw,
      elevation: scope ? Math.PI / 2 - 0.00001 : pitch,
    }
    transition(animate)
  }
  function transition(animate) {
    startPose = animate && !reduced.matches ? { ...pose } : null
    if (startPose)
      startPose.angle += Math.round((aim.angle - startPose.angle) / (2 * Math.PI)) * Math.PI * 2
    started = performance.now()
    if (!startPose) pose = { ...aim }
    invalidate()
  }
  function setView({ level, room, mode, period, condition, motion }, view, animate = false) {
    resize()
    scope = level
    index = room
    moving = motion
    const cinematic = !scope && mode === 'film',
      clay = !scope && mode === 'clay'
    const phase = cinematic ? period : 'day'
    weather = cinematic ? condition : 'clear'
    const cloudy = weather !== 'clear',
      day = phase === 'day',
      night = phase === 'night'
    grounding.visible = land.visible = film.visible = !scope
    group.visible = !!scope
    const lit = day ? 0 : night ? 1 : 0.92
    lighting(lit, weather, day)
    sky.color.set(
      scope ? '#ffffff' : day ? (cloudy ? '#cfdef3' : '#f0f8ff') : night ? '#8aa5df' : '#afcfff',
    )
    sky.groundColor.set(day ? '#fcebd8' : night ? '#495782' : '#957d8d')
    sky.intensity = scope ? 2.45 : day ? (cloudy ? 1.87 : 1.52) : night ? 0.79 : 1.23
    sun.intensity = scope ? 0.65 : day ? (cloudy ? 0.77 : 2.52) : night ? 0.74 : cloudy ? 0.73 : 1.23
    sun.color.set(day ? (cloudy ? '#f5f8ff' : '#fff0d6') : night ? '#95b8ff' : '#ffce99')
    sun.position.set(-12, day ? 19 : 13, day ? 12 : -12)
    render.shadowMap.needsUpdate = true
    for (const m of film.children) {
      const c = m.geometry.attributes.color
      if (!clay) c.array.set(m.userData.original)
      else {
        const col = new T.Color(m === film.children[2] ? '#899fab' : '#e5e3db')
        for (let i = 0; i < c.count; i++) c.setXYZ(i, col.r, col.g, col.b)
      }
      c.needsUpdate = true
    }
    if (scope)
      for (const m of group.children) {
        const { part, level } = m.userData
        m.visible =
          level === 'lvl-' + (scope - 1) &&
          /^(WALL|WALL_REVEAL|WINDOW_FRAME|DOOR_FRAME|STAIR_STEP|ROOM_FLOOR)$/.test(part)
        if (!m.visible) continue
        const floor = part === 'ROOM_FLOOR'
        m.material.color.set(
          floor
            ? m === rooms[scope - 1][index]
              ? '#93d9c5'
              : '#f4e3cd'
            : part === 'STAIR_STEP'
              ? '#ad9074'
              : part === 'WINDOW_FRAME'
                ? '#9ccdd3'
                : '#536268',
        )
        if (floor)
          m.material.onBeforeCompile = (shader) => {
            shader.vertexShader =
              'varying vec3 plank;\n' +
              shader.vertexShader.replace(
                '#include <begin_vertex>',
                '#include <begin_vertex>\nplank=position;',
              )
            shader.fragmentShader =
              'varying vec3 plank;\n' +
              shader.fragmentShader.replace(
                '#include <opaque_fragment>',
                `
       float y=plank.z*4.2;
       float width=clamp(fwidth(y),.03,.22);
       float seam=1.-smoothstep(0.,width,abs(fract(y)-.5));
       float n=floor(y+.5);
       float end=fract(plank.x*.47+n*.43);
       outgoingLight*=.99-.092*seam-.054*(1.-smoothstep(0.,width*.15,abs(end-.5)))+.017*sin(n*19.);
       #include <opaque_fragment>
     `,
              )
          }
        m.castShadow = !floor
      }
    place(view, animate)
  }
  function draw(now) {
    frame = 0
    const dt = now - last,
      live = moving && !reduced.matches && !scope
    if (!dirty && !startPose && dt < (weather === 'rain' ? 30 : 46)) {
      if (live) schedule()
      return
    }
    dirty = false
    last = now
    if (startPose) {
      const v = clamp((now - started) / 340, 0, 1),
        t = 1 - (1 - v) ** 3
      pose = Object.fromEntries(
        Object.keys(aim).map((k) => [k, startPose[k] + (aim[k] - startPose[k]) * t]),
      )
      if (v === 1) startPose = null
    }
    updateCamera(pose)
    if (live) clock += Math.min(dt, 100) / 1000
    precip(scope ? '' : weather, clock)
    smoke.visible = !scope
    if (!scope)
      smoke.children.forEach((m, i) => {
        const u = (clock * 0.29 + (i % 6) / 6) % 1
        m.position.set(
          0.32 + 0.6 * u + 0.07 * Math.sin(i + clock),
          7.97 + u * 1.65,
          (i < 6 ? 2.37 : -1.9) - 0.35 * u,
        )
        m.scale.setScalar(0.6 + u * 1.6)
        m.material.opacity = (1 - u) * 0.3
      })
    render.render(scene, cam)
    if (scope) {
      const xy = anchors[scope - 1].map((p) => {
        const v = p.clone().project(cam)
        return [(width * (1 + v.x)) / 2, (height * (1 - v.y)) / 2]
      })
      showPins(xy, !startPose)
    }
    if (live || startPose) schedule()
  }
  const contacts = new Map(),
    canvas = render.domElement
  let origin, distance
  function spread() {
    const [a, b] = contacts.values()
    return a && b ? Math.hypot(a.x - b.x, a.y - b.y) : 0
  }
  function adjust(k) {
    const old = zoom
    zoom = clamp(zoom * k, 0.69, 2.6)
    aim = { ...aim, angle: yaw, elevation: pitch, scale: (aim.scale * zoom) / old }
    transition(false)
  }
  canvas.onpointerdown = (e) => {
    canvas.setPointerCapture(e.pointerId)
    contacts.set(e.pointerId, e)
    distance = spread()
    origin = contacts.size === 1 ? e : null
  }
  canvas.onpointermove = (e) => {
    const prev = contacts.get(e.pointerId)
    if (!prev) return
    contacts.set(e.pointerId, e)
    if (scope) return
    if (contacts.size > 1) {
      const d = spread()
      if (distance > 5 && d > 5) adjust(d / distance)
      distance = d
    } else {
      yaw -= (e.x - prev.x) * 0.009
      pitch = clamp(pitch + (e.y - prev.y) * 0.006, 0.17, 1.36)
      adjust(1)
    }
  }
  canvas.onpointerup = (e) => {
    contacts.delete(e.pointerId)
    if (scope && origin && Math.hypot(origin.x - e.x, origin.y - e.y) < 9 && !startPose) {
      const rect = canvas.getBoundingClientRect(),
        ray = new T.Raycaster()
      ray.setFromCamera(
        new T.Vector2(((e.x - rect.left) / width) * 2 - 1, 1 - ((e.y - rect.top) / height) * 2),
        cam,
      )
      const hit = ray.intersectObjects(rooms[scope - 1])[0]
      if (hit) choose(rooms[scope - 1].indexOf(hit.object))
    }
    origin = null
  }
  canvas.onpointercancel = (e) => {
    contacts.delete(e.pointerId)
    origin = null
  }
  canvas.onwheel = (e) => {
    if (!scope) {
      e.preventDefault()
      adjust(Math.exp(-e.deltaY * 0.001))
    }
  }
  document.addEventListener('visibilitychange', () => {
    last = -100
    if (!document.hidden) invalidate()
  })
  reduced.onchange = invalidate
  return {
    setView,
    reframe: (view) => place(view, false),
    fit: (view) => {
      yaw = 0.57
      pitch = 0.48
      zoom = 1
      place(view, true)
    },
  }
}
