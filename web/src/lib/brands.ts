import { VIEWTUBE } from "./catalog";
import { PLEZY } from "./sites";
import peloton from "./brands/peloton.png";
import firefox from "./brands/firefox.png";
import plex from "./brands/plex.png";
import audible from "./brands/audible.png";
import netflix from "./brands/netflix.png";
import spotify from "./brands/spotify.jpg";
import youtube from "./brands/youtube.png";

export const artwork = { peloton, firefox, plex, audible, netflix, spotify, youtube };
export type Brand = keyof typeof artwork;
const apps = new Map<string, Brand>([
  ["com.peloton.activity", "peloton"], ["com.onepeloton.callisto", "peloton"],
  ["org.mozilla.firefox", "firefox"], ["com.netflix.mediaclient", "netflix"],
  ["com.netflix.ninja", "netflix"], ["com.plexapp.android", "plex"], [PLEZY, "plex"],
  ["com.spotify.music", "spotify"], ["com.spotify.tv.android", "spotify"],
  ["com.audible.application", "audible"], ["com.google.android.youtube", "youtube"],
  [VIEWTUBE, "youtube"], ["com.google.android.youtube.tv", "youtube"], ["site:spotify", "spotify"],
  ["site:audible", "audible"], ["site:plex", "plex"], ["site:youtube", "youtube"],
]);
export const brandFor = (id: string) => apps.get(id);
