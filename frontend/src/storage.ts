import type { Identity, Swipe } from "./api";
export const read = <T>(key: string, fallback: T): T => {
  try {
    return (
      JSON.parse(localStorage.getItem("picknic:" + key) || "null") ?? fallback
    );
  } catch {
    return fallback;
  }
};
export function write(key: string, value: unknown) {
  try {
    localStorage.setItem("picknic:" + key, JSON.stringify(value));
  } catch {
    /* storage blocked */
  }
}
export interface SavedRoom {
  identity: Identity;
  mode: "group" | "solo";
  location: string;
  radius: number;
}
export const getRoom = (id: string) =>
  read<SavedRoom | null>("room:" + id, null);
export const saveRoom = (room: SavedRoom) =>
  write("room:" + room.identity.sessionId, room);
export const swipeKey = (id: Identity, round: number) =>
  "swipes:" + id.sessionId + ":" + id.participantId + ":" + round;
export const getSwipes = (id: Identity, round: number) =>
  read<Swipe[]>(swipeKey(id, round), []);
export function getUserKey(): string {
  const existing = read<string | null>("userKey", null);
  if (existing) return existing;
  const created =
    typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
      ? crypto.randomUUID()
      : "u-" + Math.random().toString(36).slice(2) + Date.now().toString(36);
  write("userKey", created);
  return created;
}

export interface LastRoom {
  sessionId: string;
  inviteCode: string;
  updatedAt: number;
}
export const getLastRoom = () => read<LastRoom | null>("lastRoom", null);
export const saveLastRoom = (room: LastRoom) => write("lastRoom", room);
export const clearLastRoom = () => write("lastRoom", null);
