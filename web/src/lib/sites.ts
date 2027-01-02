// Websites that open inside the dashboard, with its own Close button on top.
export const SITES: Record<string, { name: string; url: string }> = {
  "site:youtube": { name: "YouTube", url: "https://www.youtube.com/" },
  "site:plex": { name: "Plex", url: "https://app.plex.tv/desktop/" },
  "site:audible": { name: "Audible", url: "https://www.audible.com/library/titles" },
  "site:spotify": { name: "Spotify", url: "https://open.spotify.com/" },
};

// Keep the synced dock ID stable across tablets with different installed apps.
export const PLEZY = "com.edde746.plezy";
export function plexTarget(id: string, apps: { id: string }[]) {
  return id === "site:plex" && apps.some(app => app.id === PLEZY) ? PLEZY : id;
}
