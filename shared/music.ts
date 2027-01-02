// Only these Spotify playback actions and display fields may cross the relay.
export const musicActions = ["previous", "play", "pause", "next"] as const;
export type MusicAction = typeof musicActions[number];
export type Song = { title: string; artist: string; url: string; image: string; playing: boolean };

export function song(value: unknown): Song | null {
  const v = value as Song;
  if (!v || typeof v.title !== "string" || !v.title || typeof v.artist !== "string" ||
      typeof v.playing !== "boolean" || typeof v.url !== "string" ||
      !/^https:\/\/open\.spotify\.com\/(track|episode)\/[a-zA-Z0-9]+$/.test(v.url)) return null;
  const image = typeof v.image === "string" && /^https:\/\/i\.scdn\.co\/image\/[a-zA-Z0-9]+$/.test(v.image) ? v.image : "";
  return { title: v.title.slice(0, 300), artist: v.artist.slice(0, 300), url: v.url, image, playing: v.playing };
}
