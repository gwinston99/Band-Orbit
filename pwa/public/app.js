const RECENT_STORAGE_KEY = 'bandorbit_recent_explorations_v1';
const MAX_RECENT_EXPLORATIONS = 24;

function loadRecentExplorations() {
  try {
    const raw = localStorage.getItem(RECENT_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((item) => item && typeof item.name === 'string' && item.name.trim())
      .map((item) => ({
        id: typeof item.id === 'string' && /^\d{1,15}$/.test(item.id) ? item.id : null,
        name: item.name.trim().slice(0, 120),
        imageUrl: typeof item.imageUrl === 'string' && item.imageUrl.startsWith('https://') ? item.imageUrl : null,
        fanCount: Math.max(0, Number(item.fanCount || 0) | 0),
      }))
      .slice(0, MAX_RECENT_EXPLORATIONS);
  } catch {
    return [];
  }
}

function saveRecentExplorations(items) {
  try {
    localStorage.setItem(RECENT_STORAGE_KEY, JSON.stringify(items.slice(0, MAX_RECENT_EXPLORATIONS)));
  } catch {
    // ignore storage quota errors
  }
}

const state = {
  screen: 'home', // home | loading | loaded | empty | error
  query: '',
  loadingText: '',
  errorMessage: '',
  orbit: null,
  alternateMatches: [],
  viewMode: 'cards', // cards | orbit
  depthMode: 'simple', // simple | extended
  secondOrderData: null,
  isLoadingSecondOrder: false,
  secondOrderError: null,
  relatedFilter: '',
  selectedOrbitNodeId: null,
  trail: [],
  recentExplorations: loadRecentExplorations(),
  profile: { open: false, loading: false, artist: null, data: null, error: null, expandedBio: false },
  ytm: {
    open: false,
    loading: false,
    launching: false,
    title: '',
    seedArtistName: '',
    includesSecondOrder: false,
    entries: [],
    resolvedPlaylistUrl: null,
    shuffleOffset: 0,
    error: null,
    copied: false,
  },
  audio: {
    track: null,
    isPlaying: false,
    progress: 0,
  },
};

function recordRecentExploration(artist) {
  const name = String(artist?.name || '').trim();
  if (!name) return;
  const entry = {
    id: artist?.id ? String(artist.id) : null,
    name,
    imageUrl: typeof artist?.imageUrl === 'string' && artist.imageUrl.startsWith('https://') ? artist.imageUrl : null,
    fanCount: Math.max(0, Number(artist?.fanCount || 0) | 0),
  };
  state.recentExplorations = [
    entry,
    ...state.recentExplorations.filter(
      (existing) =>
        !(entry.id && existing.id === entry.id) &&
        existing.name.toLowerCase() !== name.toLowerCase()
    ),
  ].slice(0, MAX_RECENT_EXPLORATIONS);
  saveRecentExplorations(state.recentExplorations);
}

function removeRecentExploration(entry) {
  state.recentExplorations = state.recentExplorations.filter(
    (existing) =>
      !(entry.id && existing.id === entry.id) &&
      existing.name.toLowerCase() !== entry.name.toLowerCase()
  );
  saveRecentExplorations(state.recentExplorations);
  renderAll();
}

function clearRecentExplorations() {
  state.recentExplorations = [];
  saveRecentExplorations([]);
  renderAll();
}

function openRecentExploration(entry) {
  if (entry.id) {
    exploreArtist({
      id: entry.id,
      name: entry.name,
      imageUrl: entry.imageUrl,
      heroImageUrl: entry.imageUrl,
      fanCount: entry.fanCount,
      albumCount: 0,
      link: null,
    });
  } else {
    searchBand(entry.name);
  }
}

const audioEl = new Audio();
audioEl.preload = 'none';
let deferredInstallPrompt = null;

// --- Safe DOM & URL helpers (prevents XSS & unsafe schemes) ---
function safeUrl(url) {
  if (typeof url !== 'string') return null;
  if (url.startsWith('/') && !url.startsWith('//')) return url;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' ? u.toString() : null;
  } catch {
    return null;
  }
}

function el(tag, attrs = {}, children = []) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'className') node.className = v;
    else if (k === 'text') node.textContent = String(v);
    else if (k.startsWith('on') && typeof v === 'function') {
      node.addEventListener(k.slice(2).toLowerCase(), v);
    } else if (k === 'src' || k === 'href') {
      const checked = safeUrl(v);
      if (checked) node.setAttribute(k, checked);
    } else if (k === 'value') {
      node.value = String(v);
    } else if (k === 'checked') {
      node.checked = Boolean(v);
    } else if (k === 'disabled') {
      node.disabled = Boolean(v);
    } else {
      node.setAttribute(k, String(v));
    }
  }
  const list = Array.isArray(children) ? children : [children];
  for (const child of list) {
    if (child === null || child === undefined || child === false) continue;
    node.appendChild(typeof child === 'string' ? document.createTextNode(child) : child);
  }
  return node;
}

function formatFans(n) {
  const fans = Number(n || 0);
  if (fans >= 1_000_000) return `${(fans / 1_000_000).toFixed(1)}M`;
  if (fans >= 10_000) return `${Math.round(fans / 1_000)}K`;
  if (fans >= 1_000) return `${(fans / 1_000).toFixed(1)}K`;
  return String(fans);
}

function formatDuration(sec) {
  const s = Math.max(0, Number(sec || 0) | 0);
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}

// --- Audio Preview Controller ---
audioEl.addEventListener('timeupdate', () => {
  if (audioEl.duration > 0) {
    state.audio.progress = Math.min(1, audioEl.currentTime / audioEl.duration);
    updateMiniPlayerProgress();
  }
});
audioEl.addEventListener('ended', () => {
  state.audio.isPlaying = false;
  state.audio.progress = 1;
  renderMiniPlayer();
  renderAll();
});
audioEl.addEventListener('pause', () => {
  state.audio.isPlaying = false;
  renderMiniPlayer();
});
audioEl.addEventListener('play', () => {
  state.audio.isPlaying = true;
  renderMiniPlayer();
});

function toggleTrackPreview(track) {
  const url = safeUrl(track?.previewUrl);
  if (!url) return;

  if (state.audio.track?.id === track.id) {
    if (state.audio.isPlaying) {
      audioEl.pause();
    } else {
      audioEl.play().catch(() => {});
    }
    renderAll();
    return;
  }

  state.audio.track = track;
  state.audio.progress = 0;
  audioEl.src = url;
  audioEl.play().catch(() => {});
  renderMiniPlayer();
  renderAll();
}

function stopAudioPreview() {
  audioEl.pause();
  audioEl.removeAttribute('src');
  state.audio = { track: null, isPlaying: false, progress: 0 };
  renderMiniPlayer();
  renderAll();
}

// --- API Actions ---
async function searchBand(rawName) {
  const trimmed = String(rawName || '').trim();
  if (!trimmed) return;

  state.query = trimmed;
  state.relatedFilter = '';
  state.selectedOrbitNodeId = null;
  state.secondOrderData = null;
  state.isLoadingSecondOrder = false;
  state.secondOrderError = null;
  state.screen = 'loading';
  state.loadingText = `Scanning catalog for ${trimmed}…`;
  renderAll();

  try {
    const res = await fetch(`/api/search?q=${encodeURIComponent(trimmed)}`);
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'Search failed');

    if (data.empty) {
      state.screen = 'empty';
      state.trail = [];
      renderAll();
      return;
    }

    state.orbit = data.orbit;
    state.alternateMatches = data.alternateMatches || [];
    state.query = data.orbit.artist.name;
    state.trail = [data.orbit.artist];
    recordRecentExploration(data.orbit.artist);
    state.screen = 'loaded';
    renderAll();

    if (state.depthMode === 'extended') {
      loadSecondOrderForCurrent();
    }
  } catch (err) {
    state.screen = 'error';
    state.errorMessage = err.message || 'Unable to reach music catalog.';
    renderAll();
  }
}

async function exploreArtist(artist, replaceLast = false) {
  state.query = artist.name;
  state.relatedFilter = '';
  state.selectedOrbitNodeId = null;
  state.secondOrderData = null;
  state.isLoadingSecondOrder = false;
  state.secondOrderError = null;
  closeProfileModal();
  closeYtmModal();

  const prevAlternates = replaceLast ? state.alternateMatches : [];
  const prevLoaded = state.trail[state.trail.length - 1];

  state.screen = 'loading';
  state.loadingText = `Mapping related artists for ${artist.name}…`;
  renderAll();

  try {
    const res = await fetch(`/api/artist/${encodeURIComponent(artist.id)}/orbit`);
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'Failed to load artist');

    const loaded = data.orbit.artist;
    recordRecentExploration(loaded);
    if (replaceLast && state.trail.length > 0) {
      state.trail = [...state.trail.slice(0, -1), loaded];
      state.alternateMatches = [
        ...prevAlternates.filter((a) => a.id !== loaded.id),
        ...(prevLoaded && prevLoaded.id !== loaded.id ? [prevLoaded] : []),
      ];
    } else {
      const idx = state.trail.findIndex((a) => a.id === loaded.id);
      state.trail = idx >= 0 ? state.trail.slice(0, idx + 1) : [...state.trail, loaded];
      state.alternateMatches = [];
    }

    state.orbit = data.orbit;
    state.query = loaded.name;
    state.screen = 'loaded';
    renderAll();

    if (state.depthMode === 'extended') {
      loadSecondOrderForCurrent();
    }
  } catch (err) {
    state.screen = 'error';
    state.errorMessage = err.message || `Failed to load ${artist.name}.`;
    renderAll();
  }
}

async function loadSecondOrderForCurrent() {
  const centerId = state.orbit?.artist?.id;
  if (!centerId) return;
  if (state.secondOrderData?.centerArtistId === centerId) return;

  state.isLoadingSecondOrder = true;
  state.secondOrderError = null;
  renderAll();

  try {
    const res = await fetch(`/api/artist/${encodeURIComponent(centerId)}/second-order`);
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'Failed to expand 2nd-order network');
    if (state.orbit?.artist?.id === centerId) {
      state.secondOrderData = data;
      state.isLoadingSecondOrder = false;
      renderAll();
    }
  } catch (err) {
    state.isLoadingSecondOrder = false;
    state.secondOrderError = err.message || 'Unable to load extended 2nd-order map.';
    renderAll();
  }
}

function setDepthMode(mode) {
  state.depthMode = mode;
  state.selectedOrbitNodeId = null;
  state.secondOrderError = null;
  renderAll();
  if (mode === 'extended' && state.screen === 'loaded') {
    loadSecondOrderForCurrent();
  }
}

function returnHome() {
  state.screen = 'home';
  state.query = '';
  state.orbit = null;
  state.trail = [];
  state.alternateMatches = [];
  state.secondOrderData = null;
  state.selectedOrbitNodeId = null;
  closeProfileModal();
  closeYtmModal();
  renderAll();
}

// --- Artist Brief Profile Modal ---
async function openArtistProfile(artist) {
  state.profile = {
    open: true,
    loading: true,
    artist,
    data: null,
    error: null,
    expandedBio: false,
  };
  renderProfileModal();

  try {
    const url = `/api/artist/profile?id=${encodeURIComponent(artist.id)}&name=${encodeURIComponent(artist.name)}`;
    const res = await fetch(url);
    const json = await res.json();
    if (!res.ok) throw new Error(json.error || 'Unable to load profile');
    if (state.profile.open && state.profile.artist?.id === artist.id) {
      state.profile.loading = false;
      state.profile.data = json.profile;
      renderProfileModal();
    }
  } catch (err) {
    if (state.profile.open && state.profile.artist?.id === artist.id) {
      state.profile.loading = false;
      state.profile.error = err.message || 'Could not load profile.';
      renderProfileModal();
    }
  }
}

function closeProfileModal() {
  state.profile.open = false;
  renderProfileModal();
}

// --- YouTube Music Playlist Builder Modal ---
async function openYtmPlaylistBuilder(shuffleOffset = 0) {
  const artist = state.orbit?.artist;
  if (!artist) return;

  const isExtended = state.depthMode === 'extended';
  const defaultTitle = isExtended
    ? `${artist.name} · Extended Orbit Mix`
    : `${artist.name} & Related Artists`;
  const keepTitle =
    state.ytm.seedArtistName === artist.name &&
    state.ytm.includesSecondOrder === isExtended &&
    state.ytm.title.trim();

  state.ytm = {
    open: true,
    loading: true,
    launching: false,
    title: keepTitle ? state.ytm.title : defaultTitle,
    seedArtistName: artist.name,
    includesSecondOrder: isExtended,
    entries: [],
    resolvedPlaylistUrl: null,
    shuffleOffset,
    error: null,
    copied: false,
  };
  renderYtmModal();

  try {
    const res = await fetch('/api/ytm/build', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        artistId: artist.id,
        offset: shuffleOffset,
        includeSecondOrder: isExtended,
      }),
    });
    const json = await res.json();
    if (!res.ok) throw new Error(json.error || 'Failed to build playlist');
    if (state.ytm.open && state.ytm.seedArtistName === artist.name) {
      state.ytm.loading = false;
      state.ytm.includesSecondOrder = Boolean(json.includesSecondOrder);
      state.ytm.entries = json.entries || [];
      state.ytm.resolvedPlaylistUrl = json.resolvedPlaylistUrl || null;
      renderYtmModal();
    }
  } catch (err) {
    state.ytm.loading = false;
    state.ytm.error = err.message || 'Could not build YouTube Music playlist.';
    renderYtmModal();
  }
}

function closeYtmModal() {
  state.ytm.open = false;
  renderYtmModal();
}

async function getActiveYtmPlaylistUrl() {
  if (state.ytm.resolvedPlaylistUrl) return state.ytm.resolvedPlaylistUrl;
  const videoIds = state.ytm.entries.filter((e) => e.isSelected && e.videoId).map((e) => e.videoId);
  const res = await fetch('/api/ytm/resolve-playlist', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      videoIds,
      fallbackArtistName: state.ytm.seedArtistName,
    }),
  });
  const json = await res.json();
  if (!res.ok) throw new Error(json.error || 'Could not resolve YouTube Music playlist');
  state.ytm.resolvedPlaylistUrl = json.url;
  return json.url;
}

async function launchYtmPlaylist() {
  state.ytm.launching = true;
  state.ytm.error = null;
  renderYtmModal();
  try {
    const url = await getActiveYtmPlaylistUrl();
    const checked = safeUrl(url);
    if (checked) window.open(checked, '_blank', 'noopener,noreferrer');
  } catch (err) {
    state.ytm.error = err.message || 'Unable to open YouTube Music playlist.';
  } finally {
    state.ytm.launching = false;
    renderYtmModal();
  }
}

function formatYtmShareText(queueUrl) {
  const selected = state.ytm.entries.filter((e) => e.isSelected);
  const lines = [state.ytm.title, ''];
  selected.forEach((entry, idx) => {
    const trackUrl = entry.videoId
      ? `https://music.youtube.com/watch?v=${entry.videoId}`
      : `https://music.youtube.com/search?q=${encodeURIComponent(`${entry.track.artistName} ${entry.track.title}`)}`;
    lines.push(`${idx + 1}. ${entry.track.artistName} — ${entry.track.title}`);
    lines.push(`   ${trackUrl}`);
  });
  lines.push('', `Play all in YouTube Music: ${queueUrl}`);
  return lines.join('\n');
}

// --- Renderers ---
function renderHeader() {
  const bandInput = document.getElementById('bandInput');
  const clearBtn = document.getElementById('clearSearchBtn');
  const backHomeBtn = document.getElementById('backHomeBtn');
  const trailBar = document.getElementById('trailBar');

  if (document.activeElement !== bandInput) {
    bandInput.value = state.query;
  }
  clearBtn.classList.toggle('hidden', !state.query);
  backHomeBtn.classList.toggle('hidden', state.screen === 'home');

  trailBar.replaceChildren();
  if (state.trail.length > 1) {
    trailBar.classList.remove('hidden');
    trailBar.appendChild(el('span', { className: 'trail-label', text: 'YOUR TRAIL' }));
    state.trail.forEach((artist, idx) => {
      const isCurrent = idx === state.trail.length - 1;
      trailBar.appendChild(
        el('button', {
          type: 'button',
          className: `trail-chip${isCurrent ? ' current' : ''}`,
          text: artist.name,
          onClick: () => {
            if (!isCurrent) exploreArtist(artist);
          },
        })
      );
      if (!isCurrent) {
        trailBar.appendChild(el('span', { className: 'trail-sep', text: '›' }));
      }
    });
  } else {
    trailBar.classList.add('hidden');
  }
}

function renderHome() {
  const hero = el('section', { className: 'hero-card' }, [
    el('div', { className: 'hero-art-wrap' }, [
      el('img', { src: '/images/hero-vinyl.jpg', alt: 'Vinyl record surrounded by glowing orbital rings' }),
    ]),
    el('div', { className: 'hero-copy' }, [
      el('h1', { text: "Map any band's sonic universe" }),
      el('p', {
        text: 'Enter a band name to uncover 1st and 2nd-order related artists, inspect genres, moods & styles, spin 30-second track previews, and build 25-track YouTube Music playlists.',
      }),
    ]),
  ]);

  const count = state.recentExplorations.length;
  const recentHeader = el('div', { className: 'recent-header' }, [
    el('div', { className: 'recent-title-group' }, [
      el('span', { className: 'section-kicker mint', text: '↺ RECENT EXPLORATIONS' }),
      count > 0 ? el('span', { className: 'recent-count-badge', text: `${count} saved` }) : null,
    ]),
    count > 0
      ? el('button', {
          type: 'button',
          className: 'text-link-btn',
          style: 'color:var(--text-muted);font-size:12px;',
          text: 'Clear',
          onClick: clearRecentExplorations,
        })
      : null,
  ]);

  const recentBody =
    count === 0
      ? el('div', { className: 'recent-empty-card' }, [
          el('div', { className: 'recent-empty-disc', text: '◎' }),
          el('div', { className: 'artist-meta' }, [
            el('div', { className: 'card-name', text: 'Your recent explorations will appear here' }),
            el('div', {
              className: 'modal-sub',
              text: 'Search any band above to build your personal history of artists, orbits, and quick replays.',
            }),
          ]),
        ])
      : el(
          'div',
          { className: 'recent-grid' },
          state.recentExplorations.map((entry) =>
            el(
              'div',
              {
                className: 'recent-card',
                role: 'button',
                tabindex: '0',
                onClick: () => openRecentExploration(entry),
                onKeydown: (e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    openRecentExploration(entry);
                  }
                },
              },
              [
                el('div', { className: 'recent-avatar' }, [
                  entry.imageUrl
                    ? el('img', { src: entry.imageUrl, alt: entry.name, loading: 'lazy' })
                    : el('span', { text: '♪' }),
                ]),
                el('div', { className: 'recent-meta' }, [
                  el('div', { className: 'card-name', text: entry.name }),
                  entry.fanCount > 0
                    ? el('div', { className: 'card-fans', text: `${formatFans(entry.fanCount)} fans` })
                    : null,
                ]),
                el('button', {
                  type: 'button',
                  className: 'recent-remove-btn',
                  'aria-label': `Remove ${entry.name} from recent explorations`,
                  text: '✕',
                  onClick: (e) => {
                    e.stopPropagation();
                    removeRecentExploration(entry);
                  },
                }),
              ]
            )
          )
        );

  const recentSection = el('section', { className: 'recent-section' }, [recentHeader, recentBody]);

  return el('div', { className: 'home-container' }, [hero, recentSection]);
}

function renderSpotlight(orbit) {
  const { artist, topTracks } = orbit;
  const colChildren = [];

  if (state.alternateMatches.length > 0) {
    colChildren.push(
      el('div', { className: 'alt-matches' }, [
        el('span', { className: 'trail-label', text: 'OTHER MATCHES' }),
        ...state.alternateMatches.map((alt) =>
          el(
            'button',
            {
              type: 'button',
              className: 'alt-chip',
              onClick: () => exploreArtist(alt, true),
            },
            [
              alt.imageUrl ? el('img', { src: alt.imageUrl, alt: alt.name }) : null,
              el('span', { text: alt.name }),
            ]
          )
        ),
      ])
    );
  }

  const avatar = el('div', { className: 'vinyl-avatar' }, [
    artist.imageUrl
      ? el('img', { src: artist.imageUrl, alt: `Photo of ${artist.name}` })
      : el('div', { className: 'vinyl-avatar-fallback', text: '◎' }),
  ]);

  const metrics = [
    el('span', { className: 'metric-pill', text: `${formatFans(artist.fanCount)} fans` }),
  ];
  if (artist.albumCount > 0) {
    metrics.push(el('span', { className: 'metric-pill', text: `${artist.albumCount} releases` }));
  }

  const headerBtn = el(
    'button',
    {
      type: 'button',
      className: 'artist-header-btn',
      onClick: () => openArtistProfile(artist),
    },
    [
      avatar,
      el('div', { className: 'artist-meta' }, [
        el('span', { className: 'section-kicker primary', text: 'CENTER OF ORBIT' }),
        el('h2', { className: 'artist-name', text: artist.name }),
        el('div', { className: 'metrics-row' }, metrics),
        el('span', { className: 'profile-hint', text: 'ⓘ Tap for profile · genres, moods & styles' }),
      ]),
    ]
  );

  const ytmBtn = el('button', {
    type: 'button',
    className: 'primary-btn',
    text: '▶ Create YouTube Music Playlist',
    onClick: () => openYtmPlaylistBuilder(0),
  });

  const contentChildren = [headerBtn, ytmBtn];

  if (topTracks.length > 0) {
    contentChildren.push(
      el('div', { className: 'tracks-header' }, [
        el('span', { className: 'section-kicker', text: 'TOP TRACKS' }),
        el('span', { className: 'track-sub', text: 'Tap for 30s preview' }),
      ]),
      el(
        'div',
        { className: 'tracks-strip' },
        topTracks.map((track) => {
          const isPlaying = state.audio.track?.id === track.id && state.audio.isPlaying;
          const isSelected = state.audio.track?.id === track.id;
          return el(
            'button',
            {
              type: 'button',
              className: `track-pill${isSelected ? ' playing' : ''}`,
              disabled: !track.previewUrl,
              onClick: () => toggleTrackPreview(track),
            },
            [
              el('div', { className: 'track-cover' }, [
                track.coverUrl ? el('img', { src: track.coverUrl, alt: track.albumTitle }) : null,
                el('div', { className: 'track-play-overlay', text: isPlaying ? '❚❚' : '▶' }),
              ]),
              el('div', { className: 'track-info' }, [
                el('div', { className: 'track-title', text: track.title }),
                el('div', {
                  className: 'track-sub',
                  text: track.previewUrl ? formatDuration(track.durationSeconds) : 'No preview',
                }),
              ]),
            ]
          );
        })
      )
    );
  }

  colChildren.push(
    el('section', { className: 'spotlight-card' }, [
      artist.heroImageUrl ? el('img', { className: 'spotlight-bg', src: artist.heroImageUrl, alt: '' }) : null,
      el('div', { className: 'spotlight-scrim' }),
      el('div', { className: 'spotlight-content' }, contentChildren),
    ])
  );

  return el('div', { className: 'spotlight-column' }, colChildren);
}

function buildArtistCard(artist, rank, viaLabel = null) {
  const isSecond = Boolean(viaLabel);
  const badgeClass = isSecond ? 'rank-badge second' : rank <= 3 ? 'rank-badge top3' : 'rank-badge';

  return el(
    'article',
    {
      className: `artist-card${isSecond ? ' second-order' : ''}`,
      onClick: () => openArtistProfile(artist),
    },
    [
      el('div', { className: 'card-media' }, [
        artist.imageUrl ? el('img', { src: artist.imageUrl, alt: `Photo of ${artist.name}`, loading: 'lazy' }) : null,
        el('span', { className: badgeClass, text: isSecond ? '2ND' : `#${rank}` }),
        el('button', {
          type: 'button',
          className: 'pivot-btn',
          'aria-label': `Explore ${artist.name}'s orbit`,
          text: '→',
          onClick: (e) => {
            e.stopPropagation();
            exploreArtist(artist);
          },
        }),
      ]),
      el('div', { className: 'card-body' }, [
        el('div', { className: 'card-name', text: artist.name }),
        viaLabel ? el('div', { className: 'card-via', text: `via ${viaLabel}` }) : null,
        el('div', { className: 'card-fans', text: `${formatFans(artist.fanCount)} fans` }),
      ]),
    ]
  );
}

function computeOrbitPlacements(orbit) {
  const isExtended =
    state.depthMode === 'extended' &&
    state.secondOrderData &&
    state.secondOrderData.centerArtistId === orbit.artist.id &&
    state.secondOrderData.secondOrderArtists.length > 0;

  if (!isExtended) {
    const mapped = orbit.relatedArtists.slice(0, 12);
    const innerCount = Math.min(5, mapped.length);
    const outer = mapped.slice(innerCount);
    const list = [];
    for (let i = 0; i < innerCount; i++) {
      list.push({
        artist: mapped[i],
        order: 1,
        isInner: true,
        angle: -Math.PI / 2 + (2 * Math.PI * i) / Math.max(1, innerCount),
        connectedVia: [],
      });
    }
    outer.forEach((artist, idx) => {
      list.push({
        artist,
        order: 1,
        isInner: false,
        angle: -Math.PI / 2 + Math.PI / Math.max(1, outer.length) + (2 * Math.PI * idx) / Math.max(1, outer.length),
        connectedVia: [],
      });
    });
    return { isExtended: false, placements: list };
  }

  const parents = state.secondOrderData.innerParents.slice(0, 6);
  const sectorStep = (2 * Math.PI) / Math.max(1, parents.length);
  const parentAngles = new Map();
  const childrenByParent = new Map();
  const placements = [];

  parents.forEach((parent, idx) => {
    const angle = -Math.PI / 2 + sectorStep * idx;
    parentAngles.set(parent.id, angle);
    childrenByParent.set(parent.id, []);
    placements.push({ artist: parent, order: 1, isInner: true, angle, connectedVia: [] });
  });

  const usedIds = new Set();
  for (const item of state.secondOrderData.secondOrderArtists) {
    if (usedIds.size >= 12) break;
    const targetParent = item.connectedVia.find((p) => {
      const bucket = childrenByParent.get(p.id);
      return bucket && bucket.length < 2;
    });
    if (targetParent && !usedIds.has(item.artist.id)) {
      usedIds.add(item.artist.id);
      childrenByParent.get(targetParent.id).push(item);
    }
  }

  for (const parent of parents) {
    const baseAngle = parentAngles.get(parent.id);
    const children = childrenByParent.get(parent.id) || [];
    if (children.length === 1) {
      placements.push({
        artist: children[0].artist,
        order: 2,
        isInner: false,
        angle: baseAngle,
        connectedVia: children[0].connectedVia,
      });
    } else if (children.length === 2) {
      const delta = sectorStep * 0.24;
      placements.push({
        artist: children[0].artist,
        order: 2,
        isInner: false,
        angle: baseAngle - delta,
        connectedVia: children[0].connectedVia,
      });
      placements.push({
        artist: children[1].artist,
        order: 2,
        isInner: false,
        angle: baseAngle + delta,
        connectedVia: children[1].connectedVia,
      });
    }
  }

  return { isExtended: true, placements };
}

function renderOrbitMap(orbit) {
  const { isExtended, placements } = computeOrbitPlacements(orbit);
  const selectedPlacement = placements.find((p) => p.artist.id === state.selectedOrbitNodeId) || null;
  const selectedParentIds = new Set((selectedPlacement?.connectedVia || []).map((p) => p.id));

  const cx = 50;
  const cy = 50;
  const rInner = isExtended ? 23 : 25;
  const rOuter = isExtended ? 42 : 41;

  const posById = new Map();
  placements.forEach((p) => {
    const r = p.isInner ? rInner : rOuter;
    posById.set(p.artist.id, {
      x: cx + r * Math.cos(p.angle),
      y: cy + r * Math.sin(p.angle),
    });
  });

  // Build SVG connecting lines & orbital rings safely via SVG DOM APIs
  const svgNS = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(svgNS, 'svg');
  svg.setAttribute('viewBox', '0 0 100 100');
  svg.setAttribute('preserveAspectRatio', 'xMidYMid meet');
  svg.setAttribute('class', 'orbit-svg');

  const addSvg = (tag, attrs) => {
    const node = document.createElementNS(svgNS, tag);
    for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, String(v));
    svg.appendChild(node);
  };

  addSvg('circle', {
    cx, cy, r: rInner, fill: 'none',
    stroke: 'rgba(245, 166, 35, 0.32)', 'stroke-width': '0.35', 'stroke-dasharray': '1.6 1.4',
  });
  addSvg('circle', {
    cx, cy, r: rOuter, fill: 'none',
    stroke: isExtended ? 'rgba(44, 229, 167, 0.36)' : 'rgba(120, 105, 138, 0.42)',
    'stroke-width': '0.35',
    ...(isExtended ? { 'stroke-dasharray': '1.2 1.4' } : {}),
  });

  for (const p of placements) {
    const pos = posById.get(p.artist.id);
    if (p.order === 1) {
      const highlighted = state.selectedOrbitNodeId === p.artist.id || selectedParentIds.has(p.artist.id);
      const dimmed = state.selectedOrbitNodeId && !highlighted;
      addSvg('line', {
        x1: cx, y1: cy, x2: pos.x, y2: pos.y,
        stroke: highlighted ? '#FF5733' : dimmed ? 'rgba(245,166,35,0.12)' : 'rgba(245,166,35,0.38)',
        'stroke-width': highlighted ? '0.65' : '0.3',
      });
    } else {
      for (const parent of p.connectedVia) {
        const parentPos = posById.get(parent.id);
        if (!parentPos) continue;
        const highlighted = state.selectedOrbitNodeId === p.artist.id || state.selectedOrbitNodeId === parent.id;
        const dimmed = state.selectedOrbitNodeId && !highlighted;
        addSvg('line', {
          x1: parentPos.x, y1: parentPos.y, x2: pos.x, y2: pos.y,
          stroke: highlighted ? '#2CE5A7' : dimmed ? 'rgba(44,229,167,0.08)' : 'rgba(44,229,167,0.34)',
          'stroke-width': highlighted ? '0.6' : '0.28',
        });
      }
    }
  }

  const square = el(
    'div',
    {
      className: 'orbit-square',
      onClick: (e) => {
        if (e.target === square) {
          state.selectedOrbitNodeId = null;
          renderAll();
        }
      },
    },
    [svg]
  );

  const stage = el(
    'div',
    {
      className: `orbit-stage${state.depthMode === 'extended' ? ' extended' : ''}`,
      onClick: (e) => {
        if (e.target === stage) {
          state.selectedOrbitNodeId = null;
          renderAll();
        }
      },
    },
    [square]
  );

  // Center artist hub
  const centerSize = isExtended ? 64 : 74;
  square.appendChild(
    el(
      'button',
      {
        type: 'button',
        className: 'orbit-node center',
        style: 'left:50%;top:50%;',
        onClick: () => openArtistProfile(orbit.artist),
      },
      [
        el('img', {
          className: 'orbit-avatar',
          src: orbit.artist.imageUrl || '/icons/icon-192.png',
          alt: orbit.artist.name,
          style: `width:${centerSize}px;height:${centerSize}px;`,
        }),
      ]
    )
  );

  for (const p of placements) {
    const pos = posById.get(p.artist.id);
    const isSelected = state.selectedOrbitNodeId === p.artist.id;
    const size = isSelected ? 48 : isExtended && p.order === 2 ? 36 : isExtended ? 44 : p.isInner ? 48 : 42;
    square.appendChild(
      el(
        'button',
        {
          type: 'button',
          className: `orbit-node order-${p.order}${isSelected ? ' selected' : ''}`,
          style: `left:${pos.x.toFixed(2)}%;top:${pos.y.toFixed(2)}%;`,
          onClick: () => {
            if (isSelected) exploreArtist(p.artist);
            else {
              state.selectedOrbitNodeId = p.artist.id;
              renderAll();
            }
          },
        },
        [
          el('img', {
            className: 'orbit-avatar',
            src: p.artist.imageUrl || '/icons/icon-192.png',
            alt: p.artist.name,
            style: `width:${size}px;height:${size}px;`,
          }),
          el('span', { className: 'orbit-label', text: p.artist.name }),
        ]
      )
    );
  }

  const legendItems = [
    el('span', { className: 'legend-item' }, [el('span', { className: 'dot primary' }), 'Center']),
    el('span', { className: 'legend-item' }, [el('span', { className: 'dot secondary' }), '1st order']),
  ];
  if (state.depthMode === 'extended') {
    legendItems.push(
      el('span', { className: 'legend-item' }, [el('span', { className: 'dot tertiary' }), '2nd order'])
    );
  }

  const mapCard = el('div', { className: `orbit-map-card${state.depthMode === 'extended' ? ' extended' : ''}` }, [
    el('div', { className: 'orbit-legend' }, [
      el('div', { className: 'legend-group' }, legendItems),
      state.depthMode === 'extended' && state.isLoadingSecondOrder
        ? el('span', { className: 'section-kicker mint', text: 'Expanding 2nd order…' })
        : null,
    ]),
    stage,
    el('div', {
      className: 'orbit-hint',
      text: 'Tap any orbiting artist to trace connections · Tap again or use buttons below',
    }),
  ]);

  const wrapper = el('div', {}, [mapCard]);

  if (selectedPlacement) {
    const artist = selectedPlacement.artist;
    const isSecond = selectedPlacement.order === 2;
    const viaNames = selectedPlacement.connectedVia.slice(0, 2).map((a) => a.name).join(', ');
    wrapper.appendChild(
      el('div', { className: `inspector-card${isSecond ? ' second-order' : ''}` }, [
        el('div', { className: 'inspector-top' }, [
          artist.imageUrl ? el('img', { src: artist.imageUrl, alt: artist.name }) : null,
          el('div', { className: 'artist-meta' }, [
            el('span', {
              className: `section-kicker${isSecond ? ' mint' : ''}`,
              text: isSecond && viaNames ? `2ND ORDER · VIA ${viaNames}` : '1ST ORDER · DIRECT MATCH',
            }),
            el('div', { className: 'card-name', text: artist.name }),
            el('div', { className: 'card-fans', text: `${formatFans(artist.fanCount)} fans` }),
          ]),
        ]),
        el('div', { className: 'inspector-actions' }, [
          el('button', {
            type: 'button',
            className: 'outline-btn',
            text: 'ⓘ Profile',
            onClick: () => openArtistProfile(artist),
          }),
          el('button', {
            type: 'button',
            className: 'primary-btn',
            text: 'Explore orbit →',
            onClick: () => exploreArtist(artist),
          }),
        ]),
      ])
    );
  }

  return wrapper;
}

function renderRelatedColumn(orbit) {
  const secondCount =
    state.secondOrderData?.centerArtistId === orbit.artist.id
      ? state.secondOrderData.secondOrderArtists.length
      : null;

  const headerRow = el('div', { className: 'related-header-row' }, [
    el('div', {}, [
      el('h2', { className: 'related-title', text: 'Related Artists' }),
      el('div', { className: 'related-count', text: `${orbit.relatedArtists.length} in orbit` }),
    ]),
    el('div', { className: 'segmented' }, [
      el('button', {
        type: 'button',
        className: `seg-btn${state.viewMode === 'cards' ? ' active' : ''}`,
        text: 'Cards',
        onClick: () => {
          state.viewMode = 'cards';
          state.selectedOrbitNodeId = null;
          renderAll();
        },
      }),
      el('button', {
        type: 'button',
        className: `seg-btn${state.viewMode === 'orbit' ? ' active' : ''}`,
        text: 'Orbit Map',
        onClick: () => {
          state.viewMode = 'orbit';
          renderAll();
        },
      }),
    ]),
  ]);

  const depthBar = el('div', { className: 'depth-toggle-bar' }, [
    el(
      'button',
      {
        type: 'button',
        className: `depth-btn simple${state.depthMode === 'simple' ? ' active' : ''}`,
        onClick: () => setDepthMode('simple'),
      },
      [
        el('span', { className: 'depth-title', text: 'Simple · 1st' }),
        el('span', { className: 'depth-sub', text: 'Direct related artists' }),
      ]
    ),
    el(
      'button',
      {
        type: 'button',
        className: `depth-btn extended${state.depthMode === 'extended' ? ' active' : ''}`,
        onClick: () => setDepthMode('extended'),
      },
      [
        el('span', { className: 'depth-title', text: 'Extended · 2nd' }),
        el('span', {
          className: 'depth-sub',
          text: state.isLoadingSecondOrder
            ? 'Expanding network…'
            : secondCount !== null && state.depthMode === 'extended'
            ? `${secondCount} extended`
            : '2nd-order related network',
        }),
      ]
    ),
  ]);

  const children = [headerRow, depthBar];

  if (state.viewMode === 'orbit') {
    if (state.secondOrderError && state.depthMode === 'extended') {
      children.push(el('div', { className: 'modal-sub', style: 'color:var(--error);', text: state.secondOrderError }));
    }
    if (orbit.relatedArtists.length === 0) {
      children.push(
        el('div', { className: 'center-state' }, [
          el('h3', { text: 'Quiet corner of the cosmos' }),
          el('p', { text: `No related artists are listed for ${orbit.artist.name} yet.` }),
        ])
      );
    } else {
      children.push(renderOrbitMap(orbit));
    }
  } else {
    if (orbit.relatedArtists.length > 6) {
      const filterInput = el('input', {
        type: 'search',
        className: 'filter-input',
        placeholder: 'Filter related artists…',
        value: state.relatedFilter,
        onInput: (e) => {
          state.relatedFilter = e.target.value;
          renderCardsContentOnly(orbit);
        },
      });
      children.push(filterInput);
    }
    children.push(el('div', { id: 'cardsContentSlot' }, buildCardsContentNodes(orbit)));
  }

  return el('div', { className: 'related-column' }, children);
}

function buildCardsContentNodes(orbit) {
  const q = state.relatedFilter.trim().toLowerCase();
  const filteredFirst = q
    ? orbit.relatedArtists.filter((a) => a.name.toLowerCase().includes(q))
    : orbit.relatedArtists;

  const rankById = new Map(orbit.relatedArtists.map((a, i) => [a.id, i + 1]));
  const secondList =
    state.depthMode === 'extended' && state.secondOrderData?.centerArtistId === orbit.artist.id
      ? state.secondOrderData.secondOrderArtists.filter(
          (item) =>
            !q ||
            item.artist.name.toLowerCase().includes(q) ||
            item.connectedVia.some((p) => p.name.toLowerCase().includes(q))
        )
      : [];

  const nodes = [];
  if (filteredFirst.length > 0) {
    nodes.push(
      el(
        'div',
        { className: 'cards-grid' },
        filteredFirst.map((artist) => buildArtistCard(artist, rankById.get(artist.id) || 1))
      )
    );
  } else if (secondList.length === 0) {
    nodes.push(
      el('div', { className: 'center-state' }, [
        el('p', {
          text: q ? `No related artists match "${state.relatedFilter}".` : `No related artists listed for ${orbit.artist.name}.`,
        }),
      ])
    );
  }

  if (state.depthMode === 'extended' && orbit.relatedArtists.length > 0) {
    nodes.push(
      el('div', { className: 'second-section-head' }, [
        el('h3', { text: '2nd-Order Discoveries' }),
        el('span', {
          className: 'modal-sub',
          text: state.isLoadingSecondOrder
            ? 'Expanding 2nd-order connections…'
            : state.secondOrderError || `${secondList.length} extended`,
        }),
      ])
    );
    if (!state.isLoadingSecondOrder && secondList.length > 0) {
      nodes.push(
        el(
          'div',
          { className: 'cards-grid', style: 'margin-top:10px;' },
          secondList.map((item, idx) =>
            buildArtistCard(
              item.artist,
              idx + 1,
              item.connectedVia.slice(0, 2).map((p) => p.name).join(', ')
            )
          )
        )
      );
    }
  }

  return nodes;
}

function renderCardsContentOnly(orbit) {
  const slot = document.getElementById('cardsContentSlot');
  if (!slot) return;
  slot.replaceChildren(...buildCardsContentNodes(orbit));
}

function renderProfileModal() {
  const modal = document.getElementById('profileModal');
  const body = document.getElementById('profileModalBody');

  if (!state.profile.open || !state.profile.artist) {
    modal.classList.add('hidden');
    return;
  }
  modal.classList.remove('hidden');

  const artist = state.profile.data?.artist || state.profile.artist;
  const data = state.profile.data;

  const subtitleParts = [];
  if (data?.origin) subtitleParts.push(data.origin);
  if (data?.formedYear) subtitleParts.push(`Est. ${data.formedYear}`);

  const header = el('div', { className: 'modal-header' }, [
    el('div', { className: 'vinyl-avatar', style: 'width:64px;height:64px;' }, [
      artist.imageUrl
        ? el('img', { src: artist.imageUrl, alt: artist.name })
        : el('div', { className: 'vinyl-avatar-fallback', text: '◎' }),
    ]),
    el('div', { className: 'modal-header-text' }, [
      el('h2', { id: 'profileModalTitle', text: artist.name }),
      subtitleParts.length > 0 ? el('div', { className: 'modal-sub', text: subtitleParts.join(' · ') }) : null,
      el('div', { className: 'modal-sub', text: `${formatFans(artist.fanCount)} fans` }),
    ]),
    el('button', {
      type: 'button',
      className: 'icon-btn',
      'aria-label': 'Close profile',
      text: '✕',
      onClick: closeProfileModal,
    }),
  ]);

  if (state.profile.loading) {
    body.replaceChildren(
      header,
      el('div', { className: 'center-state', style: 'margin:12px auto;' }, [
        el('div', { className: 'vinyl-spinner' }),
        el('p', { text: 'Gathering profile, genres, moods & styles…' }),
      ])
    );
    return;
  }

  if (state.profile.error) {
    body.replaceChildren(
      header,
      el('p', { style: 'color:var(--error);', text: state.profile.error }),
      el('button', {
        type: 'button',
        className: 'primary-btn',
        text: 'Try again',
        onClick: () => openArtistProfile(artist),
      })
    );
    return;
  }

  const makeTagGroup = (label, tags, cls) =>
    el('div', { className: 'tag-group' }, [
      el('div', { className: `section-kicker${cls === 'mood' ? ' mint' : cls === 'genre' ? ' primary' : ''}`, text: label }),
      tags.length > 0
        ? el('div', { className: 'chip-wrap' }, tags.map((t) => el('span', { className: `tag-pill ${cls}`, text: t })))
        : el('div', { className: 'modal-sub', text: 'Not listed in catalog' }),
    ]);

  const tagBox = el('div', { className: 'tag-box' }, [
    makeTagGroup('GENRES', data.genres || [], 'genre'),
    makeTagGroup('MOODS', data.moods || [], 'mood'),
    makeTagGroup('STYLES', data.styles || [], 'style'),
  ]);

  const hasLongerBio = data.fullBio && data.briefBio && data.fullBio.length > data.briefBio.length + 25;
  const bioSection = el('div', { style: 'display:flex;flex-direction:column;gap:6px;' }, [
    el('div', { className: 'section-kicker', text: 'BRIEF PROFILE' }),
    el('p', {
      className: 'bio-text',
      text: (state.profile.expandedBio ? data.fullBio : data.briefBio) ||
        `No biography is currently listed for ${artist.name} in public music archives.`,
    }),
    hasLongerBio
      ? el('button', {
          type: 'button',
          className: 'text-link-btn',
          text: state.profile.expandedBio ? 'Show brief' : 'Read full bio',
          onClick: () => {
            state.profile.expandedBio = !state.profile.expandedBio;
            renderProfileModal();
          },
        })
      : null,
  ]);

  const tracksSection =
    data.topTracks?.length > 0
      ? el('div', { style: 'display:flex;flex-direction:column;gap:8px;' }, [
          el('div', { className: 'section-kicker', text: 'TOP TRACKS · 30S PREVIEW' }),
          ...data.topTracks.slice(0, 4).map((track) => {
            const isPlaying = state.audio.track?.id === track.id && state.audio.isPlaying;
            return el(
              'button',
              {
                type: 'button',
                className: `track-pill${state.audio.track?.id === track.id ? ' playing' : ''}`,
                style: 'flex:none;width:100%;',
                disabled: !track.previewUrl,
                onClick: () => toggleTrackPreview(track),
              },
              [
                el('div', { className: 'track-cover' }, [
                  track.coverUrl ? el('img', { src: track.coverUrl, alt: track.albumTitle }) : null,
                  el('div', { className: 'track-play-overlay', text: isPlaying ? '❚❚' : '▶' }),
                ]),
                el('div', { className: 'track-info' }, [
                  el('div', { className: 'track-title', text: track.title }),
                  el('div', { className: 'track-sub', text: track.albumTitle || formatDuration(track.durationSeconds) }),
                ]),
                el('span', { className: 'track-sub', text: formatDuration(track.durationSeconds) }),
              ]
            );
          }),
        ])
      : null;

  const isAlreadyFocused = state.orbit?.artist?.id === artist.id;
  const actions = el('div', { className: 'modal-actions' }, [
    !isAlreadyFocused
      ? el('button', {
          type: 'button',
          className: 'primary-btn',
          text: 'Explore Related Artists',
          onClick: () => exploreArtist(artist),
        })
      : null,
    el('a', {
      className: 'outline-btn',
      style: 'text-decoration:none;',
      href: `https://music.youtube.com/search?q=${encodeURIComponent(artist.name)}`,
      target: '_blank',
      rel: 'noopener noreferrer',
      text: 'YouTube Music ↗',
    }),
  ]);

  body.replaceChildren(header, tagBox, bioSection, ...(tracksSection ? [tracksSection] : []), actions);
}

function renderYtmModal() {
  const modal = document.getElementById('ytmModal');
  const body = document.getElementById('ytmModalBody');

  if (!state.ytm.open) {
    modal.classList.add('hidden');
    return;
  }
  modal.classList.remove('hidden');

  const header = el('div', { className: 'modal-header' }, [
    el('div', { className: 'brand-disc', text: '▶' }),
    el('div', { className: 'modal-header-text' }, [
      el('h2', { id: 'ytmModalTitle', text: 'YouTube Music Playlist Builder' }),
      el('div', {
        className: 'modal-sub',
        style: state.ytm.includesSecondOrder ? 'color:var(--tertiary);' : null,
        text: state.ytm.includesSecondOrder
          ? `25-track extended mix · ${state.ytm.seedArtistName}, 1st & 2nd-order artists`
          : `25-track mix · ${state.ytm.seedArtistName} & 1st-order related artists`,
      }),
    ]),
    el('button', {
      type: 'button',
      className: 'icon-btn',
      'aria-label': 'Close playlist builder',
      text: '✕',
      onClick: closeYtmModal,
    }),
  ]);

  const titleRow = el('div', { className: 'ytm-title-row' }, [
    el('input', {
      type: 'text',
      className: 'ytm-title-input',
      value: state.ytm.title,
      'aria-label': 'Playlist title',
      onInput: (e) => {
        state.ytm.title = e.target.value;
      },
    }),
    el('button', {
      type: 'button',
      className: 'outline-btn',
      disabled: state.ytm.loading,
      text: '⇄ Fresh Mix',
      onClick: () => openYtmPlaylistBuilder(state.ytm.shuffleOffset + 7),
    }),
  ]);

  if (state.ytm.loading) {
    body.replaceChildren(
      header,
      titleRow,
      el('div', { className: 'center-state', style: 'margin:12px auto;' }, [
        el('div', { className: 'vinyl-spinner' }),
        el('p', {
          text: state.ytm.includesSecondOrder
            ? 'Collecting 25 tracks across 1st & 2nd-order orbits & matching YouTube Music IDs…'
            : 'Collecting 25 tracks & matching YouTube Music IDs…',
        }),
      ])
    );
    return;
  }

  if (state.ytm.error) {
    body.replaceChildren(header, titleRow, el('p', { style: 'color:var(--error);', text: state.ytm.error }));
    return;
  }

  const matched = state.ytm.entries.filter((e) => e.videoId).length;
  const selectedCount = state.ytm.entries.filter((e) => e.isSelected).length;

  const statsRow = el('div', { className: 'tracks-header' }, [
    el('span', { className: 'section-kicker mint', text: `Matched ${matched} of ${state.ytm.entries.length} tracks on YouTube Music` }),
    el('span', { className: 'track-sub', text: `${selectedCount} selected` }),
  ]);

  const listEl = el(
    'div',
    { className: 'ytm-list' },
    state.ytm.entries.map((entry) => {
      const isPlaying = state.audio.track?.id === entry.track.id && state.audio.isPlaying;
      const trackUrl = entry.videoId
        ? `https://music.youtube.com/watch?v=${entry.videoId}`
        : `https://music.youtube.com/search?q=${encodeURIComponent(`${entry.track.artistName} ${entry.track.title}`)}`;

      return el('div', { className: 'ytm-row' }, [
        el('input', {
          type: 'checkbox',
          checked: entry.isSelected,
          'aria-label': `Include ${entry.track.title}`,
          onChange: () => {
            entry.isSelected = !entry.isSelected;
            state.ytm.resolvedPlaylistUrl = null;
            renderYtmModal();
          },
        }),
        el(
          'button',
          {
            type: 'button',
            className: 'track-cover',
            style: 'border:none;cursor:pointer;padding:0;',
            disabled: !entry.track.previewUrl,
            onClick: () => toggleTrackPreview(entry.track),
          },
          [
            entry.track.coverUrl ? el('img', { src: entry.track.coverUrl, alt: entry.track.albumTitle }) : null,
            el('div', { className: 'track-play-overlay', text: isPlaying ? '❚❚' : '▶' }),
          ]
        ),
        el('div', { className: 'track-info' }, [
          el('div', { className: 'track-title', text: entry.track.title }),
          el('div', { className: 'track-sub' }, [
            entry.orbitOrder === 2 ? el('span', { className: 'ytm-order-badge', text: '2ND' }) : null,
            `${entry.track.artistName} · `,
            el('span', {
              className: entry.videoId ? 'ytm-badge-ready' : 'ytm-badge-fallback',
              text: entry.videoId ? 'YTM Ready' : 'Search link',
            }),
          ]),
        ]),
        el('a', {
          className: 'icon-btn',
          style: 'text-decoration:none;width:36px;height:36px;font-size:13px;',
          href: trackUrl,
          target: '_blank',
          rel: 'noopener noreferrer',
          'aria-label': `Open ${entry.track.title} in YouTube Music`,
          text: '↗',
        }),
      ]);
    })
  );

  const launchBtn = el('button', {
    type: 'button',
    className: 'primary-btn',
    disabled: selectedCount === 0 || state.ytm.launching,
    text: state.ytm.launching ? 'Opening YouTube Music…' : '▶ Open Playlist in YouTube Music',
    onClick: launchYtmPlaylist,
  });

  const exportRow = el('div', { className: 'modal-actions' }, [
    el('button', {
      type: 'button',
      className: 'outline-btn',
      disabled: selectedCount === 0,
      text: state.ytm.copied ? '✓ Playlist & YTM links copied' : 'Copy Tracklist',
      onClick: async () => {
        const url = await getActiveYtmPlaylistUrl();
        const text = formatYtmShareText(url);
        await navigator.clipboard?.writeText(text).catch(() => {});
        state.ytm.copied = true;
        renderYtmModal();
        setTimeout(() => {
          state.ytm.copied = false;
          renderYtmModal();
        }, 2200);
      },
    }),
    el('button', {
      type: 'button',
      className: 'outline-btn',
      disabled: selectedCount === 0,
      text: 'Share',
      onClick: async () => {
        const url = await getActiveYtmPlaylistUrl();
        const text = formatYtmShareText(url);
        if (navigator.share) {
          navigator.share({ title: state.ytm.title, text }).catch(() => {});
        } else {
          await navigator.clipboard?.writeText(text).catch(() => {});
          state.ytm.copied = true;
          renderYtmModal();
        }
      },
    }),
  ]);

  body.replaceChildren(header, titleRow, statsRow, listEl, launchBtn, exportRow);
}

function renderMiniPlayer() {
  const bar = document.getElementById('miniPlayer');
  const track = state.audio.track;
  if (!track) {
    bar.classList.add('hidden');
    return;
  }
  bar.classList.remove('hidden');

  const artWrap = document.getElementById('miniArtWrap');
  artWrap.className = `mini-art${state.audio.isPlaying ? ' spinning' : ''}`;
  artWrap.replaceChildren(
    track.coverUrl ? el('img', { src: track.coverUrl, alt: track.albumTitle }) : el('span', { text: '◎' })
  );
  document.getElementById('miniTitle').textContent = track.title;
  document.getElementById('miniArtist').textContent = track.artistName;
  document.getElementById('miniToggleBtn').textContent = state.audio.isPlaying ? '❚❚' : '▶';
  updateMiniPlayerProgress();
}

function updateMiniPlayerProgress() {
  const bar = document.getElementById('miniProgressBar');
  if (bar) bar.style.width = `${Math.round(state.audio.progress * 100)}%`;
}

function renderAll() {
  renderHeader();
  const main = document.getElementById('mainContent');

  if (state.screen === 'home') {
    main.replaceChildren(renderHome());
  } else if (state.screen === 'loading') {
    main.replaceChildren(
      el('div', { className: 'center-state' }, [
        el('div', { className: 'vinyl-spinner' }),
        el('h2', { text: state.loadingText }),
      ])
    );
  } else if (state.screen === 'empty') {
    const emptyChildren = [
      el('h2', { text: `No bands matched "${state.query}"` }),
      el('p', {
        className: 'modal-sub',
        text: 'Check the spelling or try searching another band or artist name above.',
      }),
    ];
    if (state.recentExplorations.length > 0) {
      emptyChildren.push(
        el(
          'div',
          { className: 'chip-wrap', style: 'justify-content:center;margin-top:8px;' },
          state.recentExplorations.slice(0, 6).map((entry) =>
            el('button', {
              type: 'button',
              className: 'starter-chip',
              text: `↺ ${entry.name}`,
              onClick: () => openRecentExploration(entry),
            })
          )
        )
      );
    }
    main.replaceChildren(el('div', { className: 'center-state' }, emptyChildren));
  } else if (state.screen === 'error') {
    main.replaceChildren(
      el('div', { className: 'center-state' }, [
        el('h2', { text: 'Signal lost' }),
        el('p', { className: 'modal-sub', text: state.errorMessage }),
        el('button', {
          type: 'button',
          className: 'primary-btn',
          text: 'Try again',
          onClick: () => searchBand(state.query),
        }),
      ])
    );
  } else if (state.screen === 'loaded' && state.orbit) {
    main.replaceChildren(
      el('div', { className: 'orbit-layout' }, [
        renderSpotlight(state.orbit),
        renderRelatedColumn(state.orbit),
      ])
    );
  }

  renderProfileModal();
  renderYtmModal();
  renderMiniPlayer();
}

// --- Event Listeners & PWA Registration ---
document.getElementById('searchForm').addEventListener('submit', (e) => {
  e.preventDefault();
  searchBand(document.getElementById('bandInput').value);
});

document.getElementById('bandInput').addEventListener('input', (e) => {
  state.query = e.target.value;
  document.getElementById('clearSearchBtn').classList.toggle('hidden', !state.query);
});

document.getElementById('clearSearchBtn').addEventListener('click', () => {
  state.query = '';
  const input = document.getElementById('bandInput');
  input.value = '';
  input.focus();
  document.getElementById('clearSearchBtn').classList.add('hidden');
});

document.getElementById('brandHomeBtn').addEventListener('click', () => {
  if (state.screen !== 'home') returnHome();
});

document.getElementById('backHomeBtn').addEventListener('click', returnHome);

document.getElementById('miniToggleBtn').addEventListener('click', () => {
  if (state.audio.track) toggleTrackPreview(state.audio.track);
});

document.getElementById('miniStopBtn').addEventListener('click', stopAudioPreview);

document.getElementById('profileModal').addEventListener('click', (e) => {
  if (e.target.id === 'profileModal') closeProfileModal();
});

document.getElementById('ytmModal').addEventListener('click', (e) => {
  if (e.target.id === 'ytmModal') closeYtmModal();
});

window.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    if (state.ytm.open) closeYtmModal();
    else if (state.profile.open) closeProfileModal();
  }
});

// PWA Install Prompt
window.addEventListener('beforeinstallprompt', (e) => {
  e.preventDefault();
  deferredInstallPrompt = e;
  document.getElementById('installPwaBtn').classList.remove('hidden');
});

document.getElementById('installPwaBtn').addEventListener('click', async () => {
  if (!deferredInstallPrompt) return;
  deferredInstallPrompt.prompt();
  await deferredInstallPrompt.userChoice;
  deferredInstallPrompt = null;
  document.getElementById('installPwaBtn').classList.add('hidden');
});

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  });
}

renderAll();
