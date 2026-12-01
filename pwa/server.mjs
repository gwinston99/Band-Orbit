import http from 'node:http';
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PUBLIC_DIR = path.resolve(__dirname, 'public');
const PORT = Number(process.env.PORT || 3000);

const NUMERIC_ID_REGEX = /^\d{1,15}$/;
const VIDEO_ID_REGEX = /^[a-zA-Z0-9_-]{11}$/;
const LIST_ID_REGEX = /^[a-zA-Z0-9_-]+$/;
const VIDEO_RENDERER_REGEX = /"videoRenderer":\{"videoId":"([a-zA-Z0-9_-]{11})"/;
const VIDEO_FALLBACK_REGEX = /"videoId":"([a-zA-Z0-9_-]{11})"/;
const LIST_PARAM_REGEX = /[?&]list=([a-zA-Z0-9_-]+)/;
const VIDEO_PARAM_REGEX = /[?&]v=([a-zA-Z0-9_-]{11})/;

const ALLOWED_YOUTUBE_HOSTS = new Set([
  'www.youtube.com',
  'youtube.com',
  'm.youtube.com',
  'music.youtube.com',
]);

const MUSICBRAINZ_UA = 'BandOrbitPWA/1.0 (https://bandorbit.app)';
const BROWSER_UA =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36';

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
};

const MUSIC_BIO_HINTS = [
  'band', 'musician', 'singer', 'songwriter', 'rapper', 'producer',
  'duo', 'trio', 'quartet', 'rock', 'pop', 'jazz', 'hip hop', 'electronic',
  'album', 'music', 'composer', 'dj', 'vocalist', 'guitarist',
];

const MOOD_KEYWORDS = new Set([
  'melancholic', 'melancholy', 'atmospheric', 'dreamy', 'energetic', 'upbeat',
  'dark', 'gloomy', 'introspective', 'psychedelic', 'chill', 'relaxed',
  'aggressive', 'angry', 'intense', 'romantic', 'sensual', 'hypnotic',
  'nostalgic', 'bittersweet', 'somber', 'sad', 'happy', 'joyful',
  'uplifting', 'ethereal', 'lush', 'moody', 'brooding', 'haunting',
  'playful', 'quirky', 'whimsical', 'groovy', 'funky', 'warm',
  'raw', 'gritty', 'rebellious', 'anxious', 'eerie', 'cinematic',
  'peaceful', 'mellow', 'soothing', 'passionate', 'emotional', 'trippy',
  'epic', 'anthemic', 'ironic', 'cynical', 'laid-back', 'euphoric',
  'nocturnal', 'spacey', 'meditative', 'confident', 'driving',
]);

const NOISE_TAGS = new Set([
  'british', 'american', 'english', 'uk', 'usa', 'england', 'london',
  'california', 'new york', 'band', 'rock band', 'male vocalists',
  'female vocalists', 'favorite', 'favorites', 'awesome', 'love',
  'spotify', 'grammy', 'rock and roll hall of fame',
]);

// Bounded in-memory caches
const orbitCache = new Map();
const secondOrderCache = new Map();
const profileCache = new Map();
const videoIdCache = new Map();
const playlistUrlCache = new Map();

function putBounded(map, key, value, maxSize = 200) {
  if (map.size >= maxSize) {
    const oldest = map.keys().next().value;
    if (oldest !== undefined) map.delete(oldest);
  }
  map.set(key, value);
}

async function fetchJson(url, headers = {}, timeoutMs = 12000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { headers, signal: controller.signal });
    if (!res.ok) {
      throw new Error(`HTTP ${res.status}`);
    }
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function runWithConcurrency(items, limit, worker) {
  const results = new Array(items.length);
  let nextIdx = 0;
  async function runner() {
    while (nextIdx < items.length) {
      const idx = nextIdx++;
      results[idx] = await worker(items[idx], idx);
    }
  }
  const workers = Array.from({ length: Math.min(limit, items.length) }, () => runner());
  await Promise.all(workers);
  return results;
}

function mapArtist(dto) {
  const imageUrl = dto.picture_big || dto.picture_medium || dto.picture_small || dto.picture || null;
  const heroImageUrl = dto.picture_xl || dto.picture_big || dto.picture_medium || dto.picture || null;
  return {
    id: String(dto.id),
    name: String(dto.name || ''),
    imageUrl: typeof imageUrl === 'string' && imageUrl.startsWith('https://') ? imageUrl : null,
    heroImageUrl: typeof heroImageUrl === 'string' && heroImageUrl.startsWith('https://') ? heroImageUrl : null,
    fanCount: Number(dto.nb_fan || 0),
    albumCount: Number(dto.nb_album || 0),
    link: typeof dto.link === 'string' && dto.link.startsWith('https://') ? dto.link : null,
  };
}

function mapTrack(dto, fallbackArtistName) {
  const coverUrl = dto.album?.cover_medium || dto.album?.cover_big || null;
  const previewUrl = dto.preview || null;
  return {
    id: String(dto.id),
    title: String(dto.title_short || dto.title || ''),
    artistName: String(dto.artist?.name || fallbackArtistName || ''),
    albumTitle: String(dto.album?.title || ''),
    coverUrl: typeof coverUrl === 'string' && coverUrl.startsWith('https://') ? coverUrl : null,
    durationSeconds: Number(dto.duration || 0),
    previewUrl: typeof previewUrl === 'string' && previewUrl.startsWith('https://') ? previewUrl : null,
  };
}

async function fetchArtistOrbit(artistId) {
  if (orbitCache.has(artistId)) return orbitCache.get(artistId);

  const [detailRes, relatedRes, topRes] = await Promise.all([
    fetchJson(`https://api.deezer.com/artist/${artistId}`),
    fetchJson(`https://api.deezer.com/artist/${artistId}/related?limit=24`),
    fetchJson(`https://api.deezer.com/artist/${artistId}/top?limit=6`).catch(() => ({ data: [] })),
  ]);

  if (!detailRes || !detailRes.id) {
    throw new Error('Artist not found');
  }

  const artist = mapArtist(detailRes);
  const seen = new Set([artist.id]);
  const relatedArtists = [];
  for (const raw of relatedRes?.data || []) {
    const mapped = mapArtist(raw);
    if (!seen.has(mapped.id)) {
      seen.add(mapped.id);
      relatedArtists.push(mapped);
    }
  }

  const topTracks = (topRes?.data || []).map((t) => mapTrack(t, artist.name));
  const orbit = { artist, relatedArtists, topTracks };
  putBounded(orbitCache, artistId, orbit);
  return orbit;
}

async function fetchSecondOrderOrbit(artistId) {
  if (secondOrderCache.has(artistId)) return secondOrderCache.get(artistId);

  const orbit = await fetchArtistOrbit(artistId);
  const innerParents = orbit.relatedArtists.slice(0, 6);
  if (innerParents.length === 0) {
    return { centerArtistId: artistId, innerParents: [], secondOrderArtists: [] };
  }

  const excludedIds = new Set([orbit.artist.id, ...orbit.relatedArtists.map((a) => a.id)]);

  const parentRelations = await runWithConcurrency(innerParents, 4, async (parent) => {
    try {
      const res = await fetchJson(`https://api.deezer.com/artist/${parent.id}/related?limit=12`);
      const children = [];
      const localSeen = new Set();
      for (const raw of res?.data || []) {
        const mapped = mapArtist(raw);
        if (!excludedIds.has(mapped.id) && !localSeen.has(mapped.id)) {
          localSeen.add(mapped.id);
          children.push(mapped);
        }
      }
      return { parent, children };
    } catch {
      return { parent, children: [] };
    }
  });

  const artistById = new Map();
  const parentsByChildId = new Map();

  for (const { parent, children } of parentRelations) {
    for (const child of children) {
      if (!artistById.has(child.id)) artistById.set(child.id, child);
      const list = parentsByChildId.get(child.id) || [];
      if (!list.some((p) => p.id === parent.id)) {
        list.push(parent);
      }
      parentsByChildId.set(child.id, list);
    }
  }

  const secondOrderArtists = Array.from(artistById.values())
    .map((artist) => ({
      artist,
      connectedVia: parentsByChildId.get(artist.id) || [],
    }))
    .sort((a, b) => {
      if (b.connectedVia.length !== a.connectedVia.length) {
        return b.connectedVia.length - a.connectedVia.length;
      }
      return b.artist.fanCount - a.artist.fanCount;
    })
    .slice(0, 24);

  const data = {
    centerArtistId: artistId,
    innerParents,
    secondOrderArtists,
  };
  putBounded(secondOrderCache, artistId, data);
  return data;
}

function normalizeTag(raw) {
  return String(raw || '')
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .map((word) => {
      if (word.length <= 3 && word === word.toUpperCase()) return word;
      return word.charAt(0).toUpperCase() + word.slice(1);
    })
    .join(' ');
}

function splitTags(raw) {
  return String(raw || '')
    .split(/[/,;|·]/)
    .map(normalizeTag)
    .filter((t) => t && t.toLowerCase() !== 'none' && t.toLowerCase() !== 'n/a');
}

function isMoodTag(lower) {
  for (const kw of MOOD_KEYWORDS) {
    if (lower === kw || lower.includes(kw)) return true;
  }
  return false;
}

function isNoiseTag(lower) {
  if (lower.length < 3) return true;
  if (/^\d+s?$/.test(lower)) return true;
  if (NOISE_TAGS.has(lower)) return true;
  return (
    lower.startsWith('seen live') ||
    lower.startsWith('english') ||
    lower.startsWith('american') ||
    lower.startsWith('british') ||
    lower === 'french' ||
    lower.startsWith('australian') ||
    lower.startsWith('canadian') ||
    lower.startsWith('uk ')
  );
}

function extractBriefBio(fullText) {
  const clean = String(fullText || '').replace(/\s+/g, ' ').trim();
  if (clean.length <= 320) return clean;
  const sentences = clean.match(/[^.!?]+[.!?]/g) || [];
  if (sentences.length === 0) return `${clean.slice(0, 300).trimEnd()}…`;
  let out = '';
  for (const s of sentences.slice(0, 3)) {
    const trimmed = s.trim();
    if (out && out.length + trimmed.length > 340) break;
    out = out ? `${out} ${trimmed}` : trimmed;
  }
  return out || `${clean.slice(0, 300).trimEnd()}…`;
}

async function fetchWikipediaMusicBio(artistName) {
  const candidates = [`${artistName} (band)`, `${artistName} (musician)`, artistName];
  for (const candidate of candidates) {
    try {
      const encoded = encodeURIComponent(candidate.replace(/\s+/g, '_'));
      const summary = await fetchJson(
        `https://en.wikipedia.org/api/rest_v1/page/summary/${encoded}`,
        { 'User-Agent': MUSICBRAINZ_UA },
        8000
      );
      if (summary?.type === 'disambiguation') continue;
      const extract = String(summary?.extract || '').trim();
      if (extract.length < 40) continue;
      const hintPool = `${summary?.description || ''} ${extract.slice(0, 220)}`.toLowerCase();
      if (MUSIC_BIO_HINTS.some((h) => hintPool.includes(h)) || candidate.includes('(')) {
        return extract;
      }
    } catch {
      // try next candidate
    }
  }
  return null;
}

async function fetchArtistProfile(artistId, artistName) {
  if (profileCache.has(artistId)) return profileCache.get(artistId);

  const encodedName = encodeURIComponent(artistName);
  const [audioDb, mbDetail, deezerDetail, topTracksRes] = await Promise.all([
    fetchJson(`https://www.theaudiodb.com/api/v1/json/123/search.php?s=${encodedName}`, {}, 9000)
      .then((res) => {
        const list = res?.artists || [];
        return list.find((a) => String(a.strArtist || '').toLowerCase() === artistName.toLowerCase()) || list[0] || null;
      })
      .catch(() => null),
    (async () => {
      try {
        const escaped = artistName.replace(/"/g, '');
        const search = await fetchJson(
          `https://musicbrainz.org/ws/2/artist/?query=${encodeURIComponent(`artist:"${escaped}"`)}&limit=4&fmt=json`,
          { 'User-Agent': MUSICBRAINZ_UA },
          9000
        );
        const list = search?.artists || [];
        const best = list.find((a) => String(a.name || '').toLowerCase() === artistName.toLowerCase()) || list[0];
        if (!best?.id) return null;
        return await fetchJson(
          `https://musicbrainz.org/ws/2/artist/${encodeURIComponent(best.id)}?inc=genres+tags&fmt=json`,
          { 'User-Agent': MUSICBRAINZ_UA },
          9000
        );
      } catch {
        return null;
      }
    })(),
    fetchJson(`https://api.deezer.com/artist/${artistId}`).then(mapArtist).catch(() => ({
      id: artistId,
      name: artistName,
      imageUrl: null,
      heroImageUrl: null,
      fanCount: 0,
      albumCount: 0,
      link: null,
    })),
    fetchJson(`https://api.deezer.com/artist/${artistId}/top?limit=5`)
      .then((res) => (res?.data || []).map((t) => mapTrack(t, artistName)))
      .catch(() => []),
  ]);

  const rawAudioDbBio =
    typeof audioDb?.strBiographyEN === 'string' && audioDb.strBiographyEN.trim().length > 30
      ? audioDb.strBiographyEN.trim()
      : null;
  const wikiBio = rawAudioDbBio ? null : await fetchWikipediaMusicBio(artistName);
  const fullBio = rawAudioDbBio || wikiBio || null;
  const briefBio = fullBio ? extractBriefBio(fullBio) : null;

  const genresSet = new Set();
  const moodsSet = new Set();
  const stylesSet = new Set();

  if (audioDb?.strGenre) splitTags(audioDb.strGenre).forEach((t) => genresSet.add(t));
  if (audioDb?.strMood) splitTags(audioDb.strMood).forEach((t) => moodsSet.add(t));
  if (audioDb?.strStyle) splitTags(audioDb.strStyle).forEach((t) => stylesSet.add(t));

  const mbGenres = [...(mbDetail?.genres || [])].sort((a, b) => (b.count || 0) - (a.count || 0));
  for (const g of mbGenres.slice(0, 6)) {
    const clean = normalizeTag(g.name);
    if (clean) genresSet.add(clean);
  }

  const lowerGenres = new Set([...genresSet].map((g) => g.toLowerCase()));
  const mbTags = [...(mbDetail?.tags || [])]
    .filter((t) => (t.count ?? 0) >= 0)
    .sort((a, b) => (b.count || 0) - (a.count || 0));

  for (const t of mbTags) {
    const lower = String(t.name || '').trim().toLowerCase();
    if (!lower || isNoiseTag(lower)) continue;
    const formatted = normalizeTag(lower);
    if (isMoodTag(lower)) {
      moodsSet.add(formatted);
    } else if (!lowerGenres.has(lower) && stylesSet.size < 8) {
      stylesSet.add(formatted);
    }
  }

  const finalGenreLower = new Set([...genresSet].map((g) => g.toLowerCase()));
  const finalMoodLower = new Set([...moodsSet].map((m) => m.toLowerCase()));
  const dedupedStyles = [...stylesSet].filter((s) => {
    const l = s.toLowerCase();
    return !finalGenreLower.has(l) && !finalMoodLower.has(l);
  });

  const originParts = [];
  if (mbDetail?.['begin-area']?.name) originParts.push(mbDetail['begin-area'].name);
  const country = audioDb?.strCountry || mbDetail?.area?.name;
  if (country && !originParts.includes(country)) originParts.push(country);
  const origin = originParts.length > 0 ? originParts.join(', ') : null;

  const yearCandidate = String(audioDb?.intFormedYear || '').trim();
  const mbYear = String(mbDetail?.['life-span']?.begin || '').slice(0, 4);
  const formedYear =
    /^\d{4}$/.test(yearCandidate) && yearCandidate !== '0000'
      ? yearCandidate
      : /^\d{4}$/.test(mbYear)
      ? mbYear
      : null;

  const profile = {
    artist: deezerDetail,
    origin,
    formedYear,
    briefBio,
    fullBio,
    genres: [...genresSet].slice(0, 6),
    moods: [...moodsSet].slice(0, 6),
    styles: dedupedStyles.slice(0, 7),
    topTracks: topTracksRes,
  };

  putBounded(profileCache, artistId, profile);
  return profile;
}

async function resolveYouTubeVideoId(track) {
  const cacheKey = `${track.artistName.toLowerCase()}::${track.title.toLowerCase()}`;
  if (videoIdCache.has(cacheKey)) return videoIdCache.get(cacheKey);

  const q = encodeURIComponent(`${track.artistName} ${track.title} official audio`);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10000);
  try {
    const res = await fetch(`https://www.youtube.com/results?search_query=${q}`, {
      headers: { 'User-Agent': BROWSER_UA, 'Accept-Language': 'en-US,en;q=0.9' },
      signal: controller.signal,
    });
    if (!res.ok) return null;
    const html = await res.text();
    const candidate =
      html.match(VIDEO_RENDERER_REGEX)?.[1] || html.match(VIDEO_FALLBACK_REGEX)?.[1] || null;
    if (candidate && VIDEO_ID_REGEX.test(candidate)) {
      putBounded(videoIdCache, cacheKey, candidate, 500);
      return candidate;
    }
    return null;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function resolveYouTubeMusicPlaylistUrl(videoIds, fallbackArtistName) {
  const validIds = [...new Set(videoIds.filter((id) => typeof id === 'string' && VIDEO_ID_REGEX.test(id)))].slice(
    0,
    30
  );
  if (validIds.length === 0) {
    return `https://music.youtube.com/search?q=${encodeURIComponent(fallbackArtistName || '')}`;
  }

  const cacheKey = validIds.join(',');
  if (playlistUrlCache.has(cacheKey)) return playlistUrlCache.get(cacheKey);

  let currentUrl = `https://www.youtube.com/watch_videos?video_ids=${cacheKey}`;
  let foundVideoId = validIds[0];
  let resolvedUrl = null;

  for (let hop = 0; hop < 4; hop++) {
    let parsed;
    try {
      parsed = new URL(currentUrl);
    } catch {
      break;
    }
    if (parsed.protocol !== 'https:' || !ALLOWED_YOUTUBE_HOSTS.has(parsed.hostname)) {
      break;
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 9000);
    try {
      const res = await fetch(currentUrl, {
        redirect: 'manual',
        headers: { 'User-Agent': BROWSER_UA, 'Accept-Language': 'en-US,en;q=0.9' },
        signal: controller.signal,
      });

      const location = res.headers.get('location');
      const inspectUrl = location || currentUrl;
      const vMatch = inspectUrl.match(VIDEO_PARAM_REGEX)?.[1];
      if (vMatch && VIDEO_ID_REGEX.test(vMatch)) foundVideoId = vMatch;

      const listMatch = inspectUrl.match(LIST_PARAM_REGEX)?.[1];
      if (listMatch && LIST_ID_REGEX.test(listMatch)) {
        resolvedUrl = `https://music.youtube.com/watch?v=${foundVideoId}&list=${listMatch}`;
        break;
      }

      if (res.status >= 300 && res.status < 400 && location) {
        currentUrl = location.startsWith('http') ? location : `https://www.youtube.com${location}`;
      } else {
        const body = await res.text();
        const bodyList = body.match(LIST_PARAM_REGEX)?.[1];
        if (bodyList && LIST_ID_REGEX.test(bodyList)) {
          resolvedUrl = `https://music.youtube.com/watch?v=${foundVideoId}&list=${bodyList}`;
        }
        break;
      }
    } catch {
      break;
    } finally {
      clearTimeout(timer);
    }
  }

  const finalUrl = resolvedUrl || `https://music.youtube.com/watch_videos?video_ids=${cacheKey}`;
  putBounded(playlistUrlCache, cacheKey, finalUrl);
  return finalUrl;
}

function sendJson(res, status, payload) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    'Referrer-Policy': 'no-referrer',
  });
  res.end(JSON.stringify(payload));
}

async function readJsonBody(req, maxBytes = 16384) {
  const chunks = [];
  let total = 0;
  for await (const chunk of req) {
    total += chunk.length;
    if (total > maxBytes) {
      throw new Error('Request payload too large');
    }
    chunks.push(chunk);
  }
  const raw = Buffer.concat(chunks).toString('utf8');
  return raw ? JSON.parse(raw) : {};
}

async function serveStatic(res, pathname) {
  let decodedPath;
  try {
    decodedPath = decodeURIComponent(pathname);
  } catch {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Bad Request');
    return;
  }

  if (decodedPath.includes('\0')) {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Bad Request');
    return;
  }

  const cleanRel = decodedPath === '/' ? 'index.html' : decodedPath.replace(/^\/+/, '');
  const resolvedPath = path.resolve(PUBLIC_DIR, cleanRel);

  // Strict directory confinement preventing path traversal
  if (!resolvedPath.startsWith(PUBLIC_DIR + path.sep)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Forbidden');
    return;
  }

  try {
    const stat = await fs.stat(resolvedPath);
    if (!stat.isFile()) {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end('Not Found');
      return;
    }
    const ext = path.extname(resolvedPath).toLowerCase();
    const contentType = MIME_TYPES[ext] || 'application/octet-stream';
    const data = await fs.readFile(resolvedPath);
    const headers = {
      'Content-Type': contentType,
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
      'Cache-Control': ext === '.html' || ext === '.js' ? 'no-cache' : 'public, max-age=86400',
    };
    if (ext === '.html') {
      headers['Content-Security-Policy'] =
        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; img-src 'self' https: data:; media-src 'self' https:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'";
    }
    res.writeHead(200, headers);
    res.end(data);
  } catch {
    res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Not Found');
  }
}

const server = http.createServer(async (req, res) => {
  try {
    const reqUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
    const { pathname, searchParams } = reqUrl;

    if (req.method === 'GET' && pathname === '/api/search') {
      const q = String(searchParams.get('q') || '').trim().slice(0, 120);
      if (!q) return sendJson(res, 400, { error: 'Query is required' });

      const searchData = await fetchJson(
        `https://api.deezer.com/search/artist?q=${encodeURIComponent(q)}&limit=10`
      );
      const candidates = (searchData?.data || []).map(mapArtist);
      if (candidates.length === 0) {
        return sendJson(res, 200, { empty: true, query: q });
      }
      const exact = candidates.find((a) => a.name.toLowerCase() === q.toLowerCase());
      const primary = exact || candidates[0];
      const alternateMatches = candidates.filter((a) => a.id !== primary.id).slice(0, 5);
      const orbit = await fetchArtistOrbit(primary.id);
      return sendJson(res, 200, { empty: false, orbit, alternateMatches });
    }

    const orbitMatch = pathname.match(/^\/api\/artist\/(\d{1,15})\/orbit$/);
    if (req.method === 'GET' && orbitMatch) {
      const orbit = await fetchArtistOrbit(orbitMatch[1]);
      return sendJson(res, 200, { orbit });
    }

    const secondOrderMatch = pathname.match(/^\/api\/artist\/(\d{1,15})\/second-order$/);
    if (req.method === 'GET' && secondOrderMatch) {
      const data = await fetchSecondOrderOrbit(secondOrderMatch[1]);
      return sendJson(res, 200, data);
    }

    if (req.method === 'GET' && pathname === '/api/artist/profile') {
      const id = String(searchParams.get('id') || '').trim();
      const name = String(searchParams.get('name') || '').trim().slice(0, 120);
      if (!NUMERIC_ID_REGEX.test(id) || !name) {
        return sendJson(res, 400, { error: 'Valid artist id and name are required' });
      }
      const profile = await fetchArtistProfile(id, name);
      return sendJson(res, 200, { profile });
    }

    if (req.method === 'POST' && pathname === '/api/ytm/build') {
      const body = await readJsonBody(req);
      const artistId = String(body.artistId || '').trim();
      const offset = Math.max(0, Math.min(200, Number(body.offset || 0) | 0));
      const includeSecondOrder = Boolean(body.includeSecondOrder);
      const TARGET_TRACK_COUNT = 25;

      if (!NUMERIC_ID_REGEX.test(artistId)) {
        return sendJson(res, 400, { error: 'Valid artistId is required' });
      }

      const orbit = await fetchArtistOrbit(artistId);
      const secondOrderArtists = includeSecondOrder
        ? await fetchSecondOrderOrbit(artistId)
            .then((d) => (d.secondOrderArtists || []).map((item) => item.artist))
            .catch(() => [])
        : [];

      const seedEntries = [];
      const seenTrackIds = new Set();

      const addTrack = (track, sourceArtistId, orbitOrder) => {
        if (seedEntries.length >= TARGET_TRACK_COUNT) return false;
        if (!track?.id || seenTrackIds.has(track.id)) return false;
        seenTrackIds.add(track.id);
        seedEntries.push({
          track,
          artistId: sourceArtistId,
          orbitOrder,
          isSelected: true,
          videoId: null,
        });
        return true;
      };

      // 1. Seed with up to 3 top tracks from the center artist
      for (const track of orbit.topTracks.slice(0, 3)) {
        addTrack(track, orbit.artist.id, 0);
      }

      // 2. Rotate & interleave 1st-order (and 2nd-order when Extended mode is active)
      const rotate = (list, shiftBy) => {
        if (!list.length || shiftBy === 0) return list;
        const shift = shiftBy % list.length;
        return [...list.slice(shift), ...list.slice(0, shift)];
      };

      const hasSecond = secondOrderArtists.length > 0;
      const chosenFirst = rotate(orbit.relatedArtists, offset).slice(0, hasSecond ? 12 : 22);
      const chosenSecond = hasSecond ? rotate(secondOrderArtists, offset).slice(0, 12) : [];

      const candidates = [];
      const maxLen = Math.max(chosenFirst.length, chosenSecond.length);
      for (let i = 0; i < maxLen; i++) {
        if (i < chosenFirst.length) candidates.push({ artist: chosenFirst[i], order: 1 });
        if (i < chosenSecond.length) candidates.push({ artist: chosenSecond[i], order: 2 });
      }

      // 3. Fetch up to 4 top tracks concurrently per candidate artist
      const artistPools = await runWithConcurrency(candidates, 6, async ({ artist, order }) => {
        try {
          const top = await fetchJson(`https://api.deezer.com/artist/${artist.id}/top?limit=4`);
          const tracks = (top?.data || []).map((t) => mapTrack(t, artist.name));
          return { artist, order, tracks };
        } catch {
          return { artist, order, tracks: [] };
        }
      });

      // 4. Round-robin across pools until 25 unique tracks are assembled
      for (let pass = 0; pass < 4 && seedEntries.length < TARGET_TRACK_COUNT; pass++) {
        for (const pool of artistPools) {
          if (seedEntries.length >= TARGET_TRACK_COUNT) break;
          const track = pool.tracks[pass];
          if (track) addTrack(track, pool.artist.id, pool.order);
        }
        if (pass === 0 && seedEntries.length < TARGET_TRACK_COUNT) {
          for (const track of orbit.topTracks.slice(3)) {
            addTrack(track, orbit.artist.id, 0);
          }
        }
      }

      // 5. Resolve YouTube video IDs concurrently
      await runWithConcurrency(seedEntries, 6, async (entry) => {
        entry.videoId = await resolveYouTubeVideoId(entry.track);
      });

      const resolvedPlaylistUrl = await resolveYouTubeMusicPlaylistUrl(
        seedEntries.map((e) => e.videoId),
        orbit.artist.name
      );

      return sendJson(res, 200, {
        seedArtistName: orbit.artist.name,
        includesSecondOrder: includeSecondOrder,
        entries: seedEntries,
        resolvedPlaylistUrl,
      });
    }

    if (req.method === 'POST' && pathname === '/api/ytm/resolve-playlist') {
      const body = await readJsonBody(req);
      const videoIds = Array.isArray(body.videoIds) ? body.videoIds : [];
      const fallbackArtistName = String(body.fallbackArtistName || '').trim().slice(0, 120);
      const url = await resolveYouTubeMusicPlaylistUrl(videoIds, fallbackArtistName);
      return sendJson(res, 200, { url });
    }

    if (req.method === 'GET') {
      return await serveStatic(res, pathname);
    }

    res.writeHead(405, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Method Not Allowed');
  } catch (err) {
    if (err instanceof SyntaxError) {
      return sendJson(res, 400, { error: 'Invalid JSON request body' });
    }
    if (err?.message === 'Request payload too large') {
      return sendJson(res, 413, { error: 'Request payload too large' });
    }
    if (err?.message === 'Artist not found') {
      return sendJson(res, 404, { error: 'Artist not found' });
    }
    sendJson(res, 500, { error: 'Unable to complete request right now' });
  }
});

server.listen(PORT, () => {
  console.log(`BandOrbit PWA running at http://localhost:${PORT}`);
});
