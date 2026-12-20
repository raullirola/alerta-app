// Caché de la app para uso sin conexión. Subir VERSION al publicar cambios.
const VERSION = "alerta-v8";
const SHELL = [
  "./",
  "index.html",
  "escena.js",
  "vendor/three.module.min.js",
  "fonts/bricolage-400.woff2",
  "fonts/bricolage-600.woff2",
  "fonts/bricolage-800.woff2",
  "manifest.webmanifest",
  "icon-192.png",
  "icon-512.png",
  "icon-maskable-512.png",
  "icon-verde-192.png",
  "icon-amarillo-192.png",
  "icon-ambar-192.png",
  "icon-rojo-192.png",
  "icon-verde-512.png",
  "icon-amarillo-512.png",
  "icon-ambar-512.png",
  "icon-rojo-512.png",
  "img/fieltro-fondo.jpg",
  "img/icono-posada.jpg",
  "img/cabecera-verde.jpg",
  "img/cabecera-amarillo.jpg",
  "img/cabecera-ambar.jpg",
  "img/cabecera-rojo.jpg",
  "img/actuar-verde.jpg",
  "img/actuar-amarillo.jpg",
  "img/actuar-ambar.jpg",
  "img/actuar-rojo.jpg",
  "img/parche-actuar.jpg",
  "img/parche-plan.jpg",
  "img/parche-registro.jpg",
  "img/posada-collage.jpg",
  "config.enc.json"
];
self.addEventListener("install", e => { e.waitUntil(caches.open(VERSION).then(c => c.addAll(SHELL))); self.skipWaiting(); });
self.addEventListener("activate", e => {
  e.waitUntil(caches.keys().then(k => Promise.all(k.filter(x => x !== VERSION).map(x => caches.delete(x)))));
  self.clients.claim();
});
self.addEventListener("fetch", e => {
  const u = new URL(e.request.url);
  if (e.request.method !== "GET" || u.origin !== location.origin) return; // GitHub y ntfy van directos
  // red primero (para recibir cambios), caché si no hay conexión
  e.respondWith(fetch(e.request).then(r => {
    if (r.ok) { const c = r.clone(); caches.open(VERSION).then(ca => ca.put(e.request, c)); }
    return r;
  }).catch(() => caches.match(e.request, { ignoreSearch: true }).then(r => r || caches.match("index.html"))));
});
