import type { Shared } from "../../../shared/sync";
/** What the server says. */
export type All = Shared & {
  tablets: { id: string; name: string; seen: number }[];
  address: string | null;
  backups: { last: string | null; count: number; trouble: boolean };
};
export interface Look { tint: string; pattern: string }
export type Section = "people" | "tablets" | "look" | "data";
