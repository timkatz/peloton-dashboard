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

type Item = {
  type?: string; name?: string; external_urls?: { spotify?: string };
  artists?: {name:string}[]; show?: {name:string};
  images?: {width:number;url:string}[]; album?: {images?: {width:number;url:string}[]};
};

export function playback(item: Item | null, is_playing: boolean) {
  const link = item?.external_urls?.spotify;
  const url = typeof link === "string" && /^https:\/\/open\.spotify\.com\/(track|episode)\/[a-zA-Z0-9]+$/.test(link)
    && (item?.type === "track" || item?.type === "episode") ? link : undefined;
  const episode = item?.type === "episode";
  const images = episode ? item.images : item?.album?.images;
  const artist = episode ? item.show?.name : item?.artists?.map((a: {name:string}) => a.name).join(", ");
  const currentSong = song({ title:item?.name, artist:artist ?? "", url, playing:is_playing,
    image:images?.find((i:{width:number}) => i.width >= 200 && i.width <= 400)?.url ?? images?.[0]?.url });
  return { song:currentSong, text: (is_playing ? "Playing" : "Paused") + " · " + (url && item?.name || "Spotify"), url };
}
