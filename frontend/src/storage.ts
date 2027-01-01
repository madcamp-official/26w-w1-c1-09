import type { Identity, MenuCard, Swipe } from "./api";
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
export const getUserKey = () => {
  const old = read<string>("userKey", "");
  if (old) return old;
  const key = crypto.randomUUID();
  write("userKey", key);
  return key;
};
export interface Profile {
  nickname: string;
  email: string;
  allergens: string[];
  remember: boolean;
}
export interface SavedRoom {
  identity: Identity;
  mode: "group" | "solo";
  location: string;
  radius: number;
}
export interface HistoryItem {
  menu: MenuCard;
  date: string;
}
export const getRoom = (id: string) =>
  read<SavedRoom | null>("room:" + id, null);
export const saveRoom = (room: SavedRoom) =>
  write("room:" + room.identity.sessionId, room);
export const swipeKey = (id: Identity, round: number) =>
  "swipes:" + id.sessionId + ":" + id.participantId + ":" + round;
export const getSwipes = (id: Identity, round: number) =>
  read<Swipe[]>(swipeKey(id, round), []);
