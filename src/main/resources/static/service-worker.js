const CACHE_NAME = 'bbibbiart-shell-v8';
const APP_SHELL = [
    './style.css?v=8',
    './app.js?v=8',
    './manifest.webmanifest',
    './icons/bb-icon.svg',
    './icons/bb-icon-192.png',
    './icons/bb-icon-512.png'
];

self.addEventListener('install', event => {
    event.waitUntil(
        caches.open(CACHE_NAME)
            .then(cache => cache.addAll(APP_SHELL))
            .catch(() => {})
    );
    self.skipWaiting();
});

self.addEventListener('activate', event => {
    event.waitUntil(
        caches.keys()
            .then(keys => Promise.all(
                keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))
            ))
            .then(() => self.clients.claim())
            .then(() => self.clients.matchAll({ type: 'window' }))
            .then(clients => {
                clients.forEach(client => {
                    if (client.url && new URL(client.url).origin === location.origin) {
                        client.navigate(client.url);
                    }
                });
            })
    );
});

self.addEventListener('fetch', event => {
    const request = event.request;
    if (request.method !== 'GET') return;

    const url = new URL(request.url);
    if (url.origin !== location.origin || ['/api/', '/oauth2/', '/login/', '/oauth-onboarding']
        .some(prefix => url.pathname.startsWith(prefix))) return;

    const acceptsHtml = request.mode === 'navigate'
        || request.destination === 'document'
        || (request.headers.get('accept') || '').includes('text/html');

    if (acceptsHtml) {
        event.respondWith(
            fetch(request).then(response => {
                if (response.ok && !response.redirected && !response.headers.get('Cache-Control')?.includes('no-store')) {
                    const copy = response.clone();
                    caches.open(CACHE_NAME).then(cache => cache.put(request, copy));
                }
                return response;
            }).catch(() => caches.match(request))
        );
        return;
    }

    event.respondWith(
        caches.match(request).then(cached => {
            if (cached) return cached;
            return fetch(request).then(response => {
                const copy = response.clone();
                caches.open(CACHE_NAME).then(cache => cache.put(request, copy));
                return response;
            });
        })
    );
});
