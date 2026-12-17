// Escena nocturna del valle: montes, niebla, la posada y la baliza del nivel.
import * as THREE from "./vendor/three.module.min.js";

const COLORES = { verde: 0x4f8a6b, amarillo: 0xe8c547, ambar: 0xf07a2e, rojo: 0xe5484d };
const PULSO = { verde: 0.35, amarillo: 0.8, ambar: 1.6, rojo: 3.2 };

// ruido de valor 2D sencillo y determinista
function ruido(seed) {
  const p = new Uint8Array(512);
  let s = seed;
  for (let i = 0; i < 256; i++) p[i] = i;
  for (let i = 255; i > 0; i--) { s = (s * 16807) % 2147483647; const j = s % (i + 1); [p[i], p[j]] = [p[j], p[i]]; }
  for (let i = 0; i < 256; i++) p[i + 256] = p[i];
  const f = t => t * t * (3 - 2 * t);
  const h = (x, y) => p[p[x & 255] + (y & 255)] / 255;
  return (x, y) => {
    const xi = Math.floor(x), yi = Math.floor(y), xf = x - xi, yf = y - yi;
    const a = h(xi, yi), b = h(xi + 1, yi), c = h(xi, yi + 1), d = h(xi + 1, yi + 1);
    const u = f(xf), v = f(yf);
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
  };
}

function texturaHalo(color = "255,255,255") {
  const c = document.createElement("canvas"); c.width = c.height = 128;
  const g = c.getContext("2d"), r = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  r.addColorStop(0, `rgba(${color},1)`); r.addColorStop(0.25, `rgba(${color},.45)`); r.addColorStop(1, `rgba(${color},0)`);
  g.fillStyle = r; g.fillRect(0, 0, 128, 128);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}

export function iniciarEscena(lienzo) {
  const quieto = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const renderer = new THREE.WebGLRenderer({ canvas: lienzo, antialias: true, powerPreference: "low-power" });
  renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.15;

  const escena = new THREE.Scene();
  const cielo = new THREE.Color(0x0f1c27);
  escena.background = cielo;
  escena.fog = new THREE.FogExp2(0x16283a, 0.045);

  const camara = new THREE.PerspectiveCamera(42, 1, 0.1, 200);

  // luces
  escena.add(new THREE.HemisphereLight(0x5b7a99, 0x0b1218, 0.55));
  const luna = new THREE.DirectionalLight(0xbcd2e8, 0.9);
  luna.position.set(-18, 22, -12); escena.add(luna);

  // terreno: valle del Pisueña entre dos sierras
  const n = ruido(1987);
  const CASA = { x: -1.2, z: 2 };
  function altura(x, z) {
    const ladera = Math.pow(Math.min(Math.abs(x) / 22, 1.6), 1.8) * 9;
    const relieve = n(x * 0.09 + 40, z * 0.09 + 40) * 4 + n(x * 0.25, z * 0.25) * 1.2;
    const fondo = z < -10 ? (-10 - z) * 0.28 : 0;
    const d = Math.hypot(x - CASA.x, z - CASA.z), llano = Math.min(Math.max((d - 2.5) / 5, 0), 1);
    const base = 0.9;
    return Math.max(0, base + (ladera + relieve - 1.6 + fondo - base) * (0.25 + 0.75 * llano));
  }
  const geo = new THREE.PlaneGeometry(90, 90, 90, 90).toNonIndexed();
  geo.rotateX(-Math.PI / 2);
  const pos = geo.attributes.position, colores = [];
  const cBajo = new THREE.Color(0x24413a), cAlto = new THREE.Color(0x3d5566), cCima = new THREE.Color(0x8fa3b3), tmp = new THREE.Color();
  for (let i = 0; i < pos.count; i++) {
    const x = pos.getX(i), z = pos.getZ(i);
    const y = altura(x, z);
    pos.setY(i, y);
    const k = Math.min(y / 14, 1);
    tmp.copy(cBajo).lerp(cAlto, Math.min(k * 1.6, 1));
    if (k > 0.72) tmp.lerp(cCima, (k - 0.72) * 2.4);
    colores.push(tmp.r, tmp.g, tmp.b);
  }
  geo.setAttribute("color", new THREE.Float32BufferAttribute(colores, 3));
  geo.computeVertexNormals();
  escena.add(new THREE.Mesh(geo, new THREE.MeshStandardMaterial({ vertexColors: true, flatShading: true, roughness: 0.95 })));

  // río
  const rio = new THREE.Mesh(new THREE.PlaneGeometry(1.1, 90, 1, 30),
    new THREE.MeshStandardMaterial({ color: 0x5f8fb0, roughness: 0.2, metalness: 0.3, transparent: true, opacity: 0.55 }));
  rio.rotation.x = -Math.PI / 2; rio.position.set(3.2, 0.92, 0); escena.add(rio);

  // la posada
  const posada = new THREE.Group();
  const muro = new THREE.Mesh(new THREE.BoxGeometry(2.4, 1.3, 1.6), new THREE.MeshStandardMaterial({ color: 0xd9d2c3, roughness: 0.9, flatShading: true }));
  muro.position.y = 0.65; posada.add(muro);
  const tejado = new THREE.Mesh(new THREE.ConeGeometry(1.75, 0.9, 4), new THREE.MeshStandardMaterial({ color: 0x8a3b2c, roughness: 0.8, flatShading: true }));
  tejado.rotation.y = Math.PI / 4; tejado.scale.set(1, 1, 0.75); tejado.position.y = 1.75; posada.add(tejado);
  const ventanaMat = new THREE.MeshBasicMaterial({ color: 0xffc46b });
  for (const x of [-0.6, 0.6]) {
    const v = new THREE.Mesh(new THREE.PlaneGeometry(0.32, 0.36), ventanaMat);
    v.position.set(x, 0.75, 0.81); posada.add(v);
  }
  const calido = new THREE.PointLight(0xffb357, 2.2, 7, 1.6); calido.position.set(0, 0.9, 1.6); posada.add(calido);
  posada.position.set(CASA.x, altura(CASA.x, CASA.z) - 0.05, CASA.z); escena.add(posada);

  // árboles (pinos de perfil bajo)
  const pinoMat = new THREE.MeshStandardMaterial({ color: 0x1d3a30, flatShading: true });
  const pinoGeo = new THREE.ConeGeometry(0.45, 1.5, 5);
  for (let i = 0; i < 70; i++) {
    const lado = Math.random() < 0.5 ? -1 : 1;
    const x = lado * (5 + Math.random() * 12), z = -18 + Math.random() * 22;
    const p = new THREE.Mesh(pinoGeo, pinoMat);
    const y = altura(x, z);
    const s = 0.6 + Math.random() * 0.9;
    p.scale.setScalar(s); p.position.set(x, y + 0.7 * s, z); escena.add(p);
  }

  // baliza del nivel
  const mastil = new THREE.Mesh(new THREE.CylinderGeometry(0.05, 0.07, 3.2, 6), new THREE.MeshStandardMaterial({ color: 0x9aa9b4 }));
  const yb = altura(1.4, 1.4); mastil.position.set(1.4, yb + 1.6, 1.4); escena.add(mastil);
  const faroMat = new THREE.MeshBasicMaterial({ color: COLORES.verde });
  const faro = new THREE.Mesh(new THREE.IcosahedronGeometry(0.2, 1), faroMat);
  faro.position.set(1.4, yb + 3.3, 1.4); escena.add(faro);
  const luzFaro = new THREE.PointLight(COLORES.verde, 6, 16, 1.4); luzFaro.position.copy(faro.position); escena.add(luzFaro);
  const halo = new THREE.Sprite(new THREE.SpriteMaterial({ map: texturaHalo(), color: COLORES.verde, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending }));
  halo.position.copy(faro.position); halo.scale.setScalar(3.2); escena.add(halo);
  const haz = new THREE.Mesh(new THREE.ConeGeometry(1.6, 9, 24, 1, true),
    new THREE.MeshBasicMaterial({ color: COLORES.verde, transparent: true, opacity: 0.07, depthWrite: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide }));
  haz.geometry.translate(0, -4.5, 0); haz.rotation.z = Math.PI / 2.3; haz.position.copy(faro.position); escena.add(haz);

  // luna y estrellas
  const lunaHalo = new THREE.Sprite(new THREE.SpriteMaterial({ map: texturaHalo("214,228,240"), transparent: true, depthWrite: false, fog: false }));
  lunaHalo.position.set(-22, 20, -60); lunaHalo.scale.setScalar(16); escena.add(lunaHalo);
  const disco = new THREE.Mesh(new THREE.CircleGeometry(1.6, 32), new THREE.MeshBasicMaterial({ color: 0xe9f0f6, fog: false }));
  disco.position.copy(lunaHalo.position); disco.lookAt(0, 0, 0); escena.add(disco);
  const est = []; for (let i = 0; i < 700; i++) { const a = Math.random() * Math.PI * 2, b = Math.random() * 0.5 + 0.08, r = 90; est.push(Math.cos(a) * Math.cos(b) * r, Math.sin(b) * r, Math.sin(a) * Math.cos(b) * r); }
  const geoE = new THREE.BufferGeometry(); geoE.setAttribute("position", new THREE.Float32BufferAttribute(est, 3));
  escena.add(new THREE.Points(geoE, new THREE.PointsMaterial({ color: 0xdfe8f0, size: 0.35, sizeAttenuation: true, fog: false, transparent: true, opacity: 0.85 })));

  // bancos de niebla
  const niebla = [], texN = texturaHalo("190,206,220");
  for (let i = 0; i < 14; i++) {
    const s = new THREE.Sprite(new THREE.SpriteMaterial({ map: texN, transparent: true, opacity: 0.16, depthWrite: false }));
    s.position.set((Math.random() - 0.5) * 30, 0.6 + Math.random() * 1.6, (Math.random() - 0.5) * 30);
    s.scale.set(10 + Math.random() * 8, 2.5 + Math.random() * 2, 1); s.userData.v = 0.15 + Math.random() * 0.25;
    niebla.push(s); escena.add(s);
  }

  // estado
  let nivel = "verde", color = new THREE.Color(COLORES.verde), destino = new THREE.Color(COLORES.verde);
  let px = 0, py = 0, t0 = performance.now(), activo = true, compacto = false, alturaCam = 7.4;
  addEventListener("pointermove", e => { px = e.clientX / innerWidth - 0.5; py = e.clientY / innerHeight - 0.5; }, { passive: true });

  function tamano() {
    const w = lienzo.clientWidth, h = lienzo.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false); camara.aspect = w / h; camara.updateProjectionMatrix();
  }
  new ResizeObserver(tamano).observe(lienzo); tamano();

  function frame(ahora) {
    if (!activo) return;
    const t = (ahora - t0) / 1000;
    color.lerp(destino, 0.06);
    faroMat.color.copy(color); luzFaro.color.copy(color); halo.material.color.copy(color); haz.material.color.copy(color);
    const pulso = 0.5 + 0.5 * Math.sin(t * Math.PI * PULSO[nivel]);
    const fuerte = nivel === "rojo" ? 0.35 + 0.65 * (pulso > 0.5 ? 1 : 0.15) : 0.55 + 0.45 * pulso;
    luzFaro.intensity = 3 + 9 * fuerte; halo.scale.setScalar(2.2 + 2.4 * fuerte);
    haz.rotation.y = quieto ? 0.6 : t * (0.25 + PULSO[nivel] * 0.25);
    haz.material.opacity = nivel === "verde" ? 0.03 : 0.05 + 0.06 * fuerte;
    // cámara: descenso inicial entre la niebla y órbita lenta
    const entrada = quieto ? 1 : Math.min(t / 3.2, 1), suave = 1 - Math.pow(1 - entrada, 3);
    const ang = (quieto ? 0.18 : 0.18 + Math.sin(t * 0.05) * 0.32) + px * 0.2;
    const r = 16 - suave * 3, objetivoY = compacto ? 8 : alturaCam;
    camara.position.set(Math.sin(ang) * r - 0.4, 24 - (24 - objetivoY) * suave - py * 1.2, Math.cos(ang) * r + 2);
    camara.lookAt(-0.4, compacto ? 3.4 : 0.6, -0.5);
    for (const s of niebla) { s.position.x += s.userData.v * 0.016; if (s.position.x > 16) s.position.x = -16; }
    renderer.render(escena, camara);
    if (!quieto || entrada < 1 || !destino.equals(color)) requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
  document.addEventListener("visibilitychange", () => {
    activo = !document.hidden;
    if (activo) { t0 = performance.now() - 3300; requestAnimationFrame(frame); }
  });

  return {
    setNivel(n2) { if (!COLORES[n2]) return; nivel = n2; destino = new THREE.Color(COLORES[n2]); if (quieto) requestAnimationFrame(frame); },
    setCompacto(c) { compacto = c; if (quieto) requestAnimationFrame(frame); },
  };
}
