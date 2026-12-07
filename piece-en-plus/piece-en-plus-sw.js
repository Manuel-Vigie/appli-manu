// Ma pièce en plus : met en cache l'enveloppe de l'appli. Cotes et photos restent dans le téléphone, jamais ici.
const CACHE = 'piece-en-plus-app-v30';
const FILES = ['./piece-en-plus.html', './piece-en-plus-manifest.webmanifest',
  './piece-en-plus-icon-192.png', './piece-en-plus-icon-512.png', './piece-en-plus-icon-masque-512.png',
  './piece-en-plus-apple-touch-icon.png', './piece-3d.js'];
const DOSSIER = new URL('./', self.location).pathname;
self.addEventListener('install', e => {
  e.waitUntil((async () => {
    // cache: 'reload' : on prend toujours les fichiers du site, jamais une vieille copie du navigateur
    await (await caches.open(CACHE)).addAll(FILES.map(f => new Request(f, {cache: 'reload'})));
    await self.skipWaiting();
  })());
});
self.addEventListener('activate', e => {
  e.waitUntil((async () => {
    for (const k of await caches.keys()) if (k.startsWith('piece-en-plus-app-') && k !== CACHE) await caches.delete(k);
    await self.clients.claim();
  })());
});
self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  // On ne touche qu'aux fichiers de ce dossier : les autres applis passent toujours en direct.
  if (url.origin !== location.origin || !url.pathname.startsWith(DOSSIER)) return;
  if (url.pathname.endsWith('/version.json')) return;
  e.respondWith((async () => {
    try {
      const r = await fetch(req);
      if (r.ok && !url.search) (await caches.open(CACHE)).put(req, r.clone());
      return r;
    } catch (_) {
      return (await caches.match(req, {ignoreSearch: true})) || (await caches.match('./piece-en-plus.html'));
    }
  })());
});
