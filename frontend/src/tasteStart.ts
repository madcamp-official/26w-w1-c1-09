import { api, ApiError } from "./api";
import type { TasteStartResponse } from "./api";
import { getUserKey } from "./storage";
import { preloadMenuImages } from "./components";
import { preloadTasteIllustration } from "./tasteCatalog";

const FRESH_MS = 45_000;
let pending: { userKey: string; started: number; promise: Promise<TasteStartResponse> } | null = null;

async function requestStart(userKey: string): Promise<TasteStartResponse> {
  try {
    return await api.tasteStart(userKey);
  } catch (error) {
    // While the backend is rolling out, preserve compatibility with its old routes.
    if (!(error instanceof ApiError) || error.status !== 404) throw error;
    const profile = await api.tasteProfile(userKey);
    return { profile, cards: profile.personalized ? null : await api.tasteCards(userKey) };
  }
}

export function loadTasteStart(userKey: string): Promise<TasteStartResponse> {
  if (pending?.userKey === userKey && Date.now() - pending.started < FRESH_MS) {
    return pending.promise;
  }
  const promise = requestStart(userKey);
  pending = { userKey, promise, started: Date.now() };
  void promise.then(data => {
    if (pending?.promise !== promise) return;
    if (data.profile.personalized) preloadTasteIllustration(data.profile.tasteType);
    else preloadMenuImages((data.cards?.cards ?? []).slice(0, 2));
  }, () => {
    if (pending?.promise === promise) pending = null;
  });
  return promise;
}

export function prefetchTasteStart() {
  const connection = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection;
  if (connection?.saveData || document.visibilityState !== "visible") return;
  void loadTasteStart(getUserKey()).catch(() => {});
}

export function invalidateTasteStart() {
  pending = null;
}
