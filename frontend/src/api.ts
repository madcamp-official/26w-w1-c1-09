export interface MenuCard {
  id: number;
  name: string;
  category: string;
  carbType: string;
  tastes: string[];
  ingredients: string[];
  cooking: string;
  allergens: string[];
  venueTypes: string[];
  searchKeyword: string;
  imageUrl: string | null;
  selectionReason: string;
}
export interface Participant {
  participantId: string;
  nickname: string;
  allergens: string[];
  isHost: boolean;
  round1Done: boolean;
  round2Done: boolean;
  round3Done: boolean;
  currentRoundDone: boolean;
  agreedProposalId: number | null;
  superLikeUsed?: boolean;
}
export interface SessionStatus {
  sessionId: string;
  inviteCode: string | null;
  status: "WAITING" | "ROUND1" | "ROUND2" | "ROUND3" | "DONE";
  currentRound: number;
  hostParticipantId: string;
  participantCount: number;
  currentRoundDoneCount: number;
  participants: Participant[];
  finalMenuId: number | null;
  finalSearchKeyword: string | null;
  matchType: string | null;
  location: string | null;
  lat: number | null;
  lng: number | null;
  radiusMeters: number | null;
  searchApproved: boolean;
  proposal: MenuCard | null;
}
export interface Identity {
  sessionId: string;
  participantId: string;
  nickname: string;
  allergens: string[];
  isHost: boolean;
  userKey?: string;
  actionToken?: string;
}
export interface Swipe {
  menuId: number;
  liked: boolean;
  superLiked?: boolean;
}
export type RoundChoice = "CONTINUE" | "TOGETHER" | "SPLIT";
export interface RoundDecision {
  round: number;
  maxRounds: number;
  nextCardCount: number;
  canContinue: boolean;
  canSplit: boolean;
  fullSingleAvailable: boolean;
}
export interface Result {
  sessionId: string;
  matchType: "UNANIMOUS" | "VENUE_COMPROMISE" | "GROUP_SPLIT" | "ROUND_DECISION" | "COMPROMISE" | "NO_MATCH";
  reason: string;
  searchKeyword: string;
  recommendedVenueType: string | null;
  matchedMenuNames: string[];
  totalParticipants: number;
  respondedParticipants: number;
  appliedAllergens: string[];
  recommendedMenu: MenuCard | null;
  alternatives: MenuCard[];
  roundDecision?: RoundDecision | null;
}
export interface Origin {
  inputQuery: string;
  placeName: string;
  addressName: string;
  lat: number;
  lng: number;
}
export interface Restaurant {
  id: string;
  name: string;
  category: string;
  address: string;
  roadAddress: string;
  phone: string;
  distanceMeters: number | null;
  lat: number;
  lng: number;
  placeUrl: string;
  rating?: number | null;
  reviewCount?: number | null;
  menuVerified?: boolean;
  matchedMenus?: string[];
  coveredCount?: number;
  totalParticipants?: number;
  generalist?: boolean;
  participantMatches?: Record<string, string>;
  superLikeCoveredCount?: number;
  superLikeTotal?: number;
  superLikeMatches?: Record<string, string>;
}
export interface SplitGroup {
  restaurant: Restaurant;
  memberMenus: Record<string, string>;
  memberSuperLikes: Record<string, string>;
}
export interface GroupSplitPlan {
  groups: SplitGroup[];
  unassignedParticipants: string[];
  coveredCount: number;
  totalParticipants: number;
  superLikeCoveredCount: number;
  superLikeTotal: number;
}
export interface RestaurantResponse {
  sessionId: string;
  menuName: string;
  radiusMeters: number;
  sort: string;
  origin: Origin;
  count: number;
  restaurants: Restaurant[];
  splitPlan?: GroupSplitPlan | null;
}

export interface TasteCardsResponse {
  count: number;
  cards: MenuCard[];
}
export interface TasteProfile {
  userKey: string;
  totalSwipes: number;
  personalized: boolean;
  tasteType: string;
  summary: string;
  topTags: string[];
  dislikedTags: string[];
  badgeText: string;
}

export interface TasteStartResponse {
  profile: TasteProfile;
  cards: TasteCardsResponse | null;
}

const base = (
  import.meta.env.VITE_API_BASE_URL ||
  (import.meta.env.DEV ? "" : "https://picknic-api.madcamp-kaist.org")
).replace(/\/$/, "");
export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}
async function request<T>(path: string, body?: unknown): Promise<T> {
  // Room-scoped capability is never included in shared participant/status payloads.
  if (body && typeof body === "object" && "participantId" in body) {
    const code = path.match(/^\/sessions\/([^/?]+)/)?.[1];
    try {
      const saved = JSON.parse(localStorage.getItem("picknic:room:" + code) || "null")?.identity;
      if (saved && saved.participantId === body.participantId) body = { ...body, actionToken: saved.actionToken };
    } catch { /* server rejects missing/invalid tokens */ }
  }
  const response = await fetch(base + "/api" + path, {
    method: body === undefined ? "GET" : "POST",
    headers:
      body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(20000),
  });
  if (!response.ok) {
    const data = await response.json().catch(() => null);
    const defaults: Record<number, string> = {
      400: "입력값 또는 이용 조건을 확인해 주세요.",
      404: path.endsWith("/settings")
        ? "방 설정 API 또는 방 정보를 찾을 수 없어요. 백엔드 배포 상태를 확인해 주세요."
        : "방 또는 검색 위치를 찾을 수 없어요.",
      409: "이미 진행 단계가 변경되었어요. 잠시 후 다시 확인해 주세요.",
      503: "음식점 검색 서버를 사용할 수 없어요.",
    };
    throw new ApiError(
      response.status,
      data?.message ||
        defaults[response.status] ||
        `서버 요청에 실패했어요. (${response.status})`,
    );
  }
  return response.json() as Promise<T>;
}
const path = (id: string) =>
  "/sessions/" + encodeURIComponent(id.trim());

export const api = {
  create: () =>
    request<{ sessionId: string; inviteCode: string; status: string }>("/sessions", {}),
  byCode: (code: string) =>
    request<SessionStatus>("/sessions/code/" + encodeURIComponent(code.trim().toUpperCase())),
  status: (id: string) => request<SessionStatus>(path(id)),
  join: (
    id: string,
    data: {
      participantId?: string;
      nickname: string;
      allergens: string[];
      userKey?: string;
    },
  ) => request<Identity>(path(id) + "/join", data),
  start: (id: string, participantId: string) =>
    request<SessionStatus>(path(id) + "/start", { participantId }),
  next: (id: string, participantId: string) =>
    request<SessionStatus>(path(id) + "/next", { participantId }),
  settings: (id: string, participantId: string, location: string, radiusMeters: number, origin: Origin | null) =>
    request<SessionStatus>(path(id) + "/settings", { participantId, location, radiusMeters, lat: origin?.lat, lng: origin?.lng }),
  kick: (id: string, participantId: string, targetParticipantId: string) =>
    request<SessionStatus>(path(id) + "/kick", { participantId, targetParticipantId }),
  finish: (id: string, participantId: string) =>
    request<SessionStatus>(path(id) + "/finish", { participantId }),
  decideRound: (id: string, participantId: string, round: number, choice: RoundChoice) =>
    request<SessionStatus>(path(id) + "/decision", { participantId, round, choice }),
  approve: (id: string, participantId: string) =>
    request<SessionStatus>(path(id) + "/approve", { participantId }),
  agree: (id: string, participantId: string, menuId: number) =>
    request<SessionStatus>(path(id) + "/agree", { participantId, menuId }),
  otherProposal: (id: string, participantId: string, menuId: number) =>
    request<SessionStatus>(path(id) + "/other-proposal", { participantId, menuId }),
  retry: (id: string, participantId: string) =>
    request<SessionStatus>(path(id) + "/retry", { participantId }),
  cards: (id: string, round: number) =>
    request<{ round: number; appliedAllergens: string[]; cards: MenuCard[] }>(
      path(id) + "/cards?round=" + round,
    ),
  swipe: (
    id: string,
    participantId: string,
    round: number,
    responses: Swipe[],
    finishOnSuperLike = false,
  ) =>
    request<{
      sessionStatus: SessionStatus["status"];
      currentRound: number;
      roundAdvanced: boolean;
      savedCount: number;
    }>(path(id) + "/swipes", { participantId, round, responses, finishOnSuperLike }),
  result: (id: string) => request<Result>(path(id) + "/result"),
  restaurants: (
    id: string,
    location: string,
    radiusMeters: number,
    menuName?: string,
    origin?: Origin | null,
    groupSearch = false,
  ) =>
    request<RestaurantResponse>(path(id) + "/restaurants", {
      location,
      lat: origin?.lat, lng: origin?.lng,
      radiusMeters,
      sort: "accuracy",
      menuName: menuName || null,
      groupSearch,
    }),
  tasteStart: (userKey: string) =>
    request<TasteStartResponse>("/taste/start?userKey=" + encodeURIComponent(userKey)),
  tasteCards: (userKey?: string) =>
    request<TasteCardsResponse>(
      "/taste/cards" + (userKey ? "?userKey=" + encodeURIComponent(userKey) : ""),
    ),
  tasteSubmit: (userKey: string, responses: Swipe[]) =>
    request<TasteProfile>("/taste/submit", { userKey, responses }),
  tasteProfile: (userKey: string) =>
    request<TasteProfile>("/taste/profile?userKey=" + encodeURIComponent(userKey)),
};
