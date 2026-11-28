/* Minimal PWA Service Worker for UM FindBack (enables Add to Home Screen & fullscreen launch) */
const CACHE_NAME = 'um-findback-shell-v1';

self.addEventListener('install', event => {
  self.skipWaiting();
});

self.addEventListener('activate', event => {
  event.waitUntil(self.clients.claim());
});

self.addEventListener('fetch', event => {
  // Always hit network directly for API calls and fresh UI preview updates
  event.respondWith(fetch(event.request));
});
