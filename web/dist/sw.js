const cacheName = "lingua-lessons-v7";
const files = [
  "./index.html", "./style.css?v=20261203-session", "./core.js?v=20261203-session", "./app.js?v=20261203-session", "./vocabulary.tsv",
  "./manifest.webmanifest", "./icons/lingua-192.png", "./icons/lingua-512.png",
];
const shell = new URL("./index.html", self.location).href;
const cachedPaths = new Set(files.map(file => new URL(file, self.location).href));

self.addEventListener("install", event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(files.map(file => new Request(file, { cache: "reload" })))).then(() => self.skipWaiting()));
});

self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(key => key.startsWith("lingua-lessons-") && key !== cacheName)
      .map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;

  const home = new URL("./", self.location).pathname;
  if (request.mode === "navigate" && (url.pathname === home || url.pathname === new URL(shell).pathname)) {
    event.respondWith((async () => {
      const cache = await caches.open(cacheName);
      try {
        const response = await fetch(request, { cache: "no-cache" });
        if (response.ok) {
          await cache.put(shell, response.clone());
          return response;
        }
        const cached = await cache.match(shell);
        return cached ?? response;
      } catch (error) {
        const cached = await cache.match(shell);
        if (cached) return cached;
        throw error;
      }
    })());
  } else if (cachedPaths.has(url.href)) {
    event.respondWith(caches.open(cacheName).then(cache => cache.match(request)).then(cached => cached ?? fetch(request)));
  }
});
