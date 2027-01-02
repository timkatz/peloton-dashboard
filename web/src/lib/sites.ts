// Websites that open inside the dashboard, with its own Close button on top.
export const SITES: Record<string, { name: string; url: string }> = {
  "site:youtube": { name: "YouTube", url: "https://www.youtube.com/" },
  "site:plex": { name: "Plex", url: "https://app.plex.tv/desktop/" },
  "site:audible": { name: "Audible", url: "https://www.audible.com/library/titles" },
  "site:spotify": { name: "Spotify", url: "https://open.spotify.com/" },
};

// Keep the synced dock ID stable across tablets with different installed apps.
export const PLEZY = "com.edde746.plezy";
export const LANDSCAPE = "dev.local.viewtubelandscape";
export const MOBILE_VIEWTUBE = "io.github.aleixrodriala.arc";
export const YOUTUBE = "site:youtube";

export function dockTarget(id: string, apps: { id: string }[]) {
  const player = id === YOUTUBE ? LANDSCAPE : id === "site:plex" ? PLEZY : undefined;
  return player && apps.some(app => app.id === player) ? player : id;
}

// Old profiles may have pinned the package as well as the website.
export function normalizeDock(ids: string[]) {
  if (!ids.some(id => id === MOBILE_VIEWTUBE || id === LANDSCAPE)) return ids;
  return [...new Set(ids.map(id => id === MOBILE_VIEWTUBE || id === LANDSCAPE ? YOUTUBE : id))];
}
