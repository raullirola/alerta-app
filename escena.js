// Capa sutil de iluminación artesanal y motas de taller sobre el collage scrapbook (sin geometría 3D poligonal).
import * as THREE from "./vendor/three.module.min.js";

const COLORES = { verde: 0x4fd18b, amarillo: 0xffd24c, ambar: 0xff8533, rojo: 0xff4d57 };
const PULSO = { verde: 0.4, amarillo: 0.9, ambar: 1.7, rojo: 3.1 };

function texturaSuave() {
  const c = document.createElement("canvas");
  c.width = c.height = 128;
  const g = c.getContext("2d");
  const r = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  r.addColorStop(0, "rgba(255,250,235,1)");
  r.addColorStop(0.32, "rgba(255,245,220,.42)");
  r.addColorStop(1, "rgba(255,245,220,0)");
  g.fillStyle = r;
  g.fillRect(0, 0, 128, 128);
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}

export function iniciarEscena(lienzo) {
  const quieto = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const renderer = new THREE.WebGLRenderer({
    canvas: lienzo,
    alpha: true,
    antialias: true,
    powerPreference: "low-power",
  });
  renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
  renderer.setClearColor(0x000000, 0);

  const escena = new THREE.Scene();
  const camara = new THREE.OrthographicCamera(-1, 1, 1, -1, 0.1, 10);
  camara.position.z = 2;

  const tex = texturaSuave();

  // Halo cálido de lámpara sobre el collage de fieltro (reacciona suavemente al color del nivel)
  const haloMat = new THREE.SpriteMaterial({
    map: tex,
    color: COLORES.verde,
    transparent: true,
    opacity: 0.24,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
  });
  const halo = new THREE.Sprite(haloMat);
  halo.position.set(0.08, 0.12, 0);
  halo.scale.set(1.15, 0.95, 1);
  escena.add(halo);

  // Pequeñas motas cálidas flotando como pelusilla de lana iluminada en mesa de costura
  const numMotas = 20;
  const motas = [];
  for (let i = 0; i < numMotas; i++) {
    const m = new THREE.Sprite(
      new THREE.SpriteMaterial({
        map: tex,
        color: i % 3 === 0 ? 0xfff5dc : COLORES.verde,
        transparent: true,
        opacity: 0.2 + (i % 4) * 0.07,
        depthWrite: false,
        blending: THREE.AdditiveBlending,
      })
    );
    const s = 0.025 + (i % 4) * 0.012;
    m.scale.set(s, s, 1);
    m.position.set(((i * 0.37) % 1.8) - 0.9, ((i * 0.53) % 1.6) - 0.75, 0);
    m.userData = {
      vx: ((i % 2 ? 1 : -1) * (0.015 + (i % 5) * 0.004)),
      vy: 0.012 + (i % 3) * 0.006,
      fase: i * 1.1,
      esColor: i % 3 !== 0,
    };
    motas.push(m);
    escena.add(m);
  }

  let nivel = "verde";
  let color = new THREE.Color(COLORES.verde);
  let destino = new THREE.Color(COLORES.verde);
  let compacto = false;
  let activo = true;
  let t0 = performance.now();

  function tamano() {
    const w = lienzo.clientWidth, h = lienzo.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    const asp = w / h;
    camara.left = -asp;
    camara.right = asp;
    camara.top = 1;
    camara.bottom = -1;
    camara.updateProjectionMatrix();
  }
  new ResizeObserver(tamano).observe(lienzo);
  tamano();

  function frame(ahora) {
    if (!activo) return;
    const t = (ahora - t0) / 1000;
    color.lerp(destino, 0.08);
    haloMat.color.copy(color);

    const pulso = 0.5 + 0.5 * Math.sin(t * Math.PI * PULSO[nivel]);
    const intensidad = nivel === "rojo" ? 0.2 + 0.24 * pulso : 0.16 + 0.14 * pulso;
    haloMat.opacity = compacto ? intensidad * 0.65 : intensidad;
    const escalaBase = compacto ? 1.4 : 1.18;
    halo.scale.set(escalaBase + pulso * 0.16, (escalaBase + pulso * 0.16) * 0.85, 1);

    for (const m of motas) {
      if (m.userData.esColor) m.material.color.copy(color);
      if (!quieto) {
        m.position.x += Math.sin(t * 0.6 + m.userData.fase) * 0.0012 + m.userData.vx * 0.008;
        m.position.y += m.userData.vy * 0.008;
        if (m.position.y > 1.1) m.position.y = -1.1;
        if (m.position.x > 1.6) m.position.x = -1.6;
        if (m.position.x < -1.6) m.position.x = 1.6;
      }
    }

    renderer.render(escena, camara);
    if (!quieto || !destino.equals(color)) requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);

  document.addEventListener("visibilitychange", () => {
    activo = !document.hidden;
    if (activo) {
      t0 = performance.now();
      requestAnimationFrame(frame);
    }
  });

  return {
    setNivel(n2) {
      if (!COLORES[n2]) return;
      nivel = n2;
      destino = new THREE.Color(COLORES[n2]);
      if (quieto) requestAnimationFrame(frame);
    },
    setCompacto(c) {
      compacto = c;
      if (quieto) requestAnimationFrame(frame);
    },
  };
}
