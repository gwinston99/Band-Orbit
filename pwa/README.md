# BandOrbit PWA

Standalone Progressive Web App version of **BandOrbit** with full feature parity:
- Live band search & related artists discovery (Deezer catalog)
- **Cards** grid & interactive **Sonic Orbit Map**
- **Simple · 1st** (direct related artists) and **Extended · 2nd** (2nd-order related network with parent-child path highlighting) toggle
- Tap any artist for a brief profile with **Genres**, **Moods**, **Styles**, origin/era, concise biography, and top track previews (TheAudioDB + MusicBrainz + Wikipedia + Deezer)
- Built-in **YouTube Music Playlist Builder** resolving real YouTube video IDs and `music.youtube.com` playlist URLs, with copy & share export
- Live 30-second audio track preview mini-player & installable PWA manifest + service worker

## Run Locally (No `npm install` needed)

Requires Node.js 18+:

```bash
cd pwa
node server.mjs
```

Then open `http://localhost:3000` in your browser (or deploy the `pwa/` folder directly to Cloud Run, Render, Fly.io, or any Node.js host).
