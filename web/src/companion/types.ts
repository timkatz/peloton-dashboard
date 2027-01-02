import type { Shared } from "../../../shared/sync";
/** What the server says. */
export type All = Shared & {
  tablets: { id: string; name: string; seen: number }[];
  address: string | null;
  backups: { last: string | null; count: number; trouble: boolean };
  peloton?: { person?: string; last: number | null; trouble: boolean };
};
export type Section = "accounts" | "people" | "recording" | "look" | "standby" | "widgets" | "dock" | "weather" | "tablets" | "data";
