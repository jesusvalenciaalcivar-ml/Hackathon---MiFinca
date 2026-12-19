// Service worker: guarda una copia del panel en el teléfono para que abra aunque no haya internet.
// Solo funciona desde https (el túnel) o desde localhost; en otros casos el panel funciona igual, pero sin esta copia.
//
// Siempre intenta primero la red: con conexión se ve lo más nuevo y la copia se actualiza.
// Sin conexión, entrega la copia guardada.
// Los datos (/api/) no pasan por aquí: el panel los guarda aparte, junto con su hora (ver index.html).
const CACHE = 'mi-finca';

// Al instalarse ya guarda el panel, así basta con haberlo abierto una vez con internet.
self.addEventListener('install', e => {
  self.skipWaiting();
  e.waitUntil(caches.open(CACHE).then(c => c.add('/')));
});

// Empieza a trabajar de inmediato, sin esperar a que se cierre la pestaña.
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  // Solo las páginas propias (panel, QR). Otros sitios, como Google Fonts, van directo a la red.
  if (e.request.method !== 'GET' || url.origin !== location.origin || url.pathname.startsWith('/api/')) return;
  // Se guarda por ruta, sin el ?finca=: la página es la misma para cualquier finca.
  e.respondWith(
    fetch(e.request)
      .then(async res => {
        if (res.ok) await (await caches.open(CACHE)).put(url.pathname, res.clone());
        return res;
      })
      .catch(async () => (await caches.match(url.pathname)) || Response.error())
  );
});
