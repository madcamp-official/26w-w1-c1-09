import { useEffect, useRef, useState } from "react";
import { api, ApiError } from "./api";
import type {
  Identity,
  MenuCard,
  Origin,
  RestaurantResponse,
  Result,
  RoundChoice,
  SessionStatus,
} from "./api";
import {
  clearLastRoom,
  getLastRoom,
  getRoom,
  getSwipes,
  getUserKey,
  saveLastRoom,
  saveRoom,
  swipeKey,
  write,
} from "./storage";
import {
  Shell,
  Button,
  Chips,
  MenuImage,
  copyText,
  logo,
  closeIcon,
} from "./components";
import MapPreview, { currentAddress, preloadMaps, resolvePlace } from "./Map";
import loader from "./assets/loader.svg";
import dislikeIcon from "./assets/dislike.svg";
import likeIcon from "./assets/like.svg";
import dislikeActive from "./assets/dislike-active.svg";
import likeActive from "./assets/like-active.svg";
import superLikeIcon from "./assets/super-like.svg";
import superLikeActive from "./assets/super-like-active.svg";
import locationIcon from "./assets/33-868-imgIconCurrentLocation.svg";
import { TasteTest } from "./TasteTest";
import { prefetchTasteStart, invalidateTasteStart } from "./tasteStart";
import { QrInvite } from "./QrInvite";
import { SplitPlanView } from "./SplitPlanView";
import "./App.css";

type Stage =
  | "home"
  | "group-choice"
  | "distance"
  | "join-code"
  | "join"
  | "allergy"
  | "location"
  | "lobby"
  | "swipe"
  | "wait"
  | "round-decision"
  | "compromise"
  | "no-match"
  | "searching"
  | "result"
  | "empty"
  | "taste";
const getCode = () =>
  (new URLSearchParams(location.search).get("room") || "").trim().toUpperCase();
const firstCode = getCode();
const validCode = (code: string) => /^[A-HJ-NP-Z2-9]{4}$/.test(code);
const isGroupVenueMatch = (matchType?: string | null) =>
  matchType === "VENUE_COMPROMISE" || matchType === "GROUP_SPLIT";
const formatRadius = (radius: number) =>
  radius < 1000 ? radius + "m" : radius / 1000 + "km";
const errorText = (e: unknown) =>
  e instanceof Error ? e.message : "요청에 실패했어요. 다시 시도해 주세요.";
function roomUrl(code: string) {
  const url = new URL(window.location.href);
  url.search = "";
  url.hash = "";
  if (code) url.searchParams.set("room", code);
  return url.toString();
}
function setRoomUrl(code: string) {
  window.history.replaceState(window.history.state, "", roomUrl(code));
}

function App() {
  const [stage, setStage] = useState<Stage>("home");
  const [mode, setMode] = useState<"group" | "solo">("group");
  const [room, setRoom] = useState("");
  const [identity, setIdentity] = useState<Identity | null>(null);
  const [status, setStatus] = useState<SessionStatus | null>(null);
  const [nickname, setNickname] = useState("");
  const [allergens, setAllergens] = useState<string[]>([]);
  const [restriction, setRestriction] = useState("");
  const [locationQuery, setLocationQuery] = useState("");
  const [radius, setRadius] = useState(1000);
  const [distanceChoice, setDistanceChoice] = useState<number | null>(null);
  const [origin, setOrigin] = useState<Origin | null>(null);
  const [cards, setCards] = useState<MenuCard[]>([]);
  const [cardRound, setCardRound] = useState(0);
  const [cardIndex, setCardIndex] = useState(0);
  const [result, setResult] = useState<Result | null>(null);
  const [chosen, setChosen] = useState<MenuCard | null>(null);
  const [overrideKeyword, setOverrideKeyword] = useState<string | undefined>();
  const [restaurantResult, setRestaurantResult] =
    useState<RestaurantResponse | null>(null);
  const [restaurantIndex, setRestaurantIndex] = useState(0);
  const [groupSearchMode, setGroupSearchMode] = useState(false);
  const [splitView, setSplitView] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [pollError, setPollError] = useState("");
  const [copied, setCopied] = useState("");
  const [manualCode, setManualCode] = useState("");
  const pointer = useRef<{ x: number; y: number; id: number } | null>(null);
  const deckRef = useRef<HTMLDivElement>(null);
  const [drag, setDrag] = useState({ x: 0, y: 0 });
  const [sendingVote, setSendingVote] = useState(false);
  const [selectedVote, setSelectedVote] = useState<"like" | "dislike" | "super" | null>(null);
  const voteLock = useRef(false);
  const prefetchCreate = useRef<Promise<{ sessionId: string; inviteCode: string }> | null>(null);
  const searchStarted = useRef("");
  const doneResult = useRef("");
  const [voteError, setVoteError] = useState("");
  const lock = useRef(false);
  const [loadVersion, setLoadVersion] = useState(0);
  const [backNotice, setBackNotice] = useState("");
  const stageRef = useRef<Stage>(stage);
  const modeRef = useRef<"group" | "solo">(mode);
  const roomRef = useRef(room);
  const identityRef = useRef<Identity | null>(identity);
  const backPressAt = useRef(0);
  const entryHasGesture = useRef(false);
  const ignoringPop = useRef(false);
  stageRef.current = stage;
  modeRef.current = mode;
  roomRef.current = room;
  identityRef.current = identity;

  function pushDepth() {
    const depth = Number(window.history.state?.picknicDepth || 0);
    window.history.pushState({ picknicDepth: depth + 1 }, "", window.location.href);
    entryHasGesture.current = false;
  }

  function unwindHistory() {
    const depth = Number(window.history.state?.picknicDepth || 0);
    if (depth > 0) {
      ignoringPop.current = true;
      window.history.go(-depth);
      window.setTimeout(() => {
        ignoringPop.current = false;
      }, 500);
    }
  }

  function go(next: Stage) {
    setError("");
    setCopied("");
    setBackNotice("");
    backPressAt.current = 0;
    if (next !== "home" && entryHasGesture.current) {
      pushDepth();
    }
    setStage(next);
  }
  async function action(fn: () => Promise<void>) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await fn();
    } catch (e) {
      setError(errorText(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  function home(unwind?: unknown) {
    clearLastRoom();
    backPressAt.current = 0;
    setBackNotice("");
    searchStarted.current = "";
    doneResult.current = "";
    setRoomUrl("");
    setRoom("");
    setIdentity(null);
    setStatus(null);
    setCards([]);
    setCardRound(0);
    setResult(null);
    setChosen(null);
    setOverrideKeyword(undefined);
    setRestaurantResult(null);
    setGroupSearchMode(false);
    setSplitView(false);
    setLocationQuery("");
    setOrigin(null);
    setRadius(1000);
    setDistanceChoice(null);
    setPollError("");
    go("home");
    if (unwind !== false) unwindHistory();
  }
  function storeIdentity(
    data: Identity,
    selectedMode: "solo" | "group",
    query = locationQuery,
    distance = radius,
    inviteCode?: string | null,
  ) {
    setIdentity(data);
    setRoom(data.sessionId);
    if (selectedMode === "solo") setRoomUrl("");
    else if (inviteCode !== undefined) setRoomUrl(inviteCode || "");
    saveRoom({
      identity: data,
      mode: selectedMode,
      location: query,
      radius: distance,
    });
    const prevLast = getLastRoom();
    const resolvedCode =
      inviteCode ||
      status?.inviteCode ||
      (prevLast?.sessionId === data.sessionId ? prevLast.inviteCode : "");
    saveLastRoom({
      sessionId: data.sessionId,
      inviteCode: selectedMode === "solo" ? "" : resolvedCode,
      updatedAt: Date.now(),
    });
  }
  const allRestrictions = () => [
    ...new Set([
      ...allergens,
      ...restriction
        .split(",")
        .map((x) => x.trim())
        .filter(Boolean),
    ]),
  ];
  function toggleAllergen(a: string) {
    setAllergens((v) => (v.includes(a) ? v.filter((x) => x !== a) : [...v, a]));
  }
  async function newSession(selectedMode: "solo" | "group") {
    home(false);
    setMode(selectedMode);
    setNickname(selectedMode === "solo" ? "나" : "");
    setAllergens([]);
    setRestriction("");
    prefetchCreate.current = api.create().catch(() => null) as Promise<{ sessionId: string; inviteCode: string }> | null;
    go(selectedMode === "solo" ? "allergy" : "join");
  }
  function startSolo() { void action(() => newSession("solo")); }
  async function openInvite(code: string) {
    if (!validCode(code)) throw Error("올바른 4자리 방 코드를 입력해 주세요.");
      const state = await api.byCode(code);
      const sid = state.sessionId;
      const existing = getRoom(sid);
    if (state.status !== "WAITING" && !existing)
      throw Error("이미 시작된 방이에요.");
    setRoom(sid);
    setRoomUrl(state.inviteCode || "");
    setStatus(state);
    setMode(existing?.mode || "group");
    if (existing) {
      setIdentity(existing.identity);
      setNickname(existing.identity.nickname);
      setAllergens(existing.identity.allergens);
      setLocationQuery(existing.location);
      setRadius(existing.radius);
      go("lobby");
    } else {
      setIdentity(null);
      go("join");
    }
}
  async function submitAllergy() {
    const name = mode === "solo" ? "나" : nickname.trim();
    if (!name) throw Error("닉네임을 입력해 주세요.");
    let sid = room;
    let code = status?.inviteCode || "";
    const isNewRoom = !sid;
    if (!sid) {
      const prefetched = prefetchCreate.current;
      prefetchCreate.current = null;
      const created = (prefetched && await prefetched) || (await api.create());
      sid = created.sessionId;
      code = created.inviteCode;
      setRoom(sid);
    }
    const joinPayload = {
      participantId: identity?.participantId,
      nickname: name,
      allergens: allRestrictions(),
      userKey: getUserKey(),
    };
    if (mode === "solo") {
      // No nickname screen or invitation lobby. Wait until the identity is stored
      // before making the location step interactive.
      const data = await api.join(sid, joinPayload);
      storeIdentity(data, "solo", locationQuery, radius, code || null);
      setStatus(await api.status(sid));
      go("location");
      return;
    }
    if (isNewRoom) {
      setStatus({
        sessionId: sid,
        inviteCode: code || null,
        status: "WAITING",
        currentRound: 0,
        hostParticipantId: identity?.participantId || "",
        participantCount: 1,
        currentRoundDoneCount: 0,
        participants: [],
        finalMenuId: null,
        finalSearchKeyword: null,
        matchType: null,
        location: locationQuery || null,
        lat: origin?.lat ?? null,
        lng: origin?.lng ?? null,
        radiusMeters: radius,
        searchApproved: false,
        proposal: null,
      });
      go("location");
      void api.join(sid, joinPayload)
        .then((data) => {
          storeIdentity(data, mode, locationQuery, radius, code || null);
          return api.status(sid).then(setStatus).catch(() => {});
        })
        .catch((e) => setError(errorText(e)));
      return;
    }
    const data = await api.join(sid, joinPayload);
    if (data.isHost) {
      storeIdentity(data, mode, locationQuery, radius, code || null);
      setStatus({
        sessionId: sid,
        inviteCode: code || null,
        status: "WAITING",
        currentRound: 0,
        hostParticipantId: data.participantId,
        participantCount: 1,
        currentRoundDoneCount: 0,
        participants: [],
        finalMenuId: null,
        finalSearchKeyword: null,
        matchType: null,
        location: locationQuery || null,
        lat: origin?.lat ?? null,
        lng: origin?.lng ?? null,
        radiusMeters: radius,
        searchApproved: false,
        proposal: null,
      });
      go("location");
      void api.status(sid).then(setStatus).catch(() => {});
    } else {
      const nextStatus = await api.status(sid);
      storeIdentity(data, mode, locationQuery, radius, nextStatus.inviteCode ?? code);
      setStatus(nextStatus);
      go("lobby");
    }
  }
  useEffect(() => {
    // Start warming the single initial taste request while the home screen is idle.
    if (stage !== "home" || busy) return;
    const timer = window.setTimeout(prefetchTasteStart, 550);
    return () => window.clearTimeout(timer);
  }, [stage, busy]);
  useEffect(() => {
    if (stage === "allergy" || stage === "location") preloadMaps();
  }, [stage]);
  useEffect(() => {
    cards.forEach((c) => {
      if (!c.imageUrl) return;
      const img = new Image();
      img.src = c.imageUrl;
      if (typeof img.decode === "function") void img.decode().catch(() => {});
    });
  }, [cards]);
  useEffect(() => {
    let cancelled = false;
    const retryable = async <T,>(fn: () => Promise<T>): Promise<T> => {
      try {
        return await fn();
      } catch (e) {
        if (e instanceof ApiError) throw e;
        await new Promise((r) => window.setTimeout(r, 700));
        return await fn();
      }
    };

    if (firstCode) {
      void action(async () => {
        try {
          await retryable(() => openInvite(firstCode));
        } catch (e) {
          if (e instanceof ApiError && (e.status === 400 || e.status === 404)) {
            setRoomUrl("");
            clearLastRoom();
          }
          throw e;
        }
      });
      return () => { cancelled = true; };
    }

    const last = getLastRoom();
    if (!last) return;
    const ageMs = Date.now() - last.updatedAt;
    const existing = getRoom(last.sessionId);
    if (!existing || ageMs > 2 * 60 * 60 * 1000) {
      clearLastRoom();
      return;
    }

    void action(async () => {
      try {
        const state = await retryable(() => api.status(last.sessionId));
        if (cancelled) return;
        const stillIn = state.participants.some(
          (p) => p.participantId === existing.identity.participantId,
        );
        if (!stillIn || (state.status === "DONE" && ageMs > 30 * 60 * 1000)) {
          clearLastRoom();
          return;
        }
        setRoom(state.sessionId);
        setRoomUrl(existing.mode === "solo" ? "" : (state.inviteCode || last.inviteCode || ""));
        setStatus(state);
        setMode(existing.mode || "group");
        setIdentity(existing.identity);
        setNickname(existing.identity.nickname);
        setAllergens(existing.identity.allergens);
        setLocationQuery(existing.location);
        setRadius(existing.radius);
        go("lobby");
      } catch (e) {
        if (e instanceof ApiError && (e.status === 400 || e.status === 404)) {
          clearLastRoom();
        }
      }
    });
    return () => { cancelled = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const onVisible = () => {
      if (document.visibilityState !== "visible") return;
      const sid = roomRef.current;
      if (!sid) return;
      void api.status(sid)
        .then((next) => {
          setStatus(next);
          setPollError("");
          setLoadVersion((v) => v + 1);
        })
        .catch(() => {});
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, []);

  useEffect(() => {
    const markGesture = () => {
      entryHasGesture.current = true;
      const cur = stageRef.current;
      const guarded = !["home", "group-choice", "join-code", "taste", "join", "allergy", "location", "distance"].includes(cur);
      const depth = Number(window.history.state?.picknicDepth || 0);
      if (guarded && depth < 2) {
        pushDepth();
      }
    };
    window.addEventListener("pointerup", markGesture, true);
    window.addEventListener("keydown", markGesture, true);
    return () => {
      window.removeEventListener("pointerup", markGesture, true);
      window.removeEventListener("keydown", markGesture, true);
    };
  }, []);

  useEffect(() => {
    const onPopState = () => {
      entryHasGesture.current = false;
      if (ignoringPop.current) {
        ignoringPop.current = false;
        setRoomUrl("");
        return;
      }
      const cur = stageRef.current;
      if (cur === "home") return;

      const setupBack: Partial<Record<Stage, Stage>> = {
        "group-choice": "home",
        "join-code": "home",
        "taste": "home",
        "join":
          roomRef.current && !identityRef.current?.isHost
            ? "join-code"
            : modeRef.current === "group"
              ? "group-choice"
              : "home",
        "allergy": modeRef.current === "solo" ? "home" : "join",
        "location": "allergy",
        "distance": "location",
      };

      const prev = setupBack[cur];
      if (prev) {
        setError("");
        setCopied("");
        setStage(prev);
        if (prev === "home") unwindHistory();
        return;
      }

      const newDepth = Number(window.history.state?.picknicDepth || 0);
      const now = Date.now();
      if (now - backPressAt.current < 2200 || newDepth === 0) {
        backPressAt.current = 0;
        setBackNotice("");
        home(true);
        return;
      }
      backPressAt.current = now;
      setBackNotice("한 번 더 뒤로가기를 누르면 홈으로 이동해요.");
    };
    window.addEventListener("popstate", onPopState);
    return () => window.removeEventListener("popstate", onPopState);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!backNotice) return;
    const el = document.createElement("div");
    el.textContent = backNotice;
    Object.assign(el.style, {
      position: "fixed",
      left: "50%",
      bottom: "28px",
      transform: "translateX(-50%)",
      background: "rgba(17, 24, 39, 0.92)",
      color: "#fff",
      padding: "10px 16px",
      borderRadius: "999px",
      fontSize: "13px",
      fontWeight: "600",
      zIndex: "9999",
      whiteSpace: "nowrap",
      boxShadow: "0 6px 20px rgba(0, 0, 0, 0.22)",
      pointerEvents: "none",
    });
    document.body.appendChild(el);
    const t = window.setTimeout(() => setBackNotice(""), 2200);
    return () => {
      window.clearTimeout(t);
      el.remove();
    };
  }, [backNotice]);

  // Poll only active gameplay/lobby routes. Never call result before DONE: server may finalize early.
  useEffect(() => {
    if (!room || !["join", "lobby", "swipe", "wait", "round-decision", "compromise", "no-match"].includes(stage))
      return;
    let active = true,
      timer: number;
    const poll = async () => {
      try {
        const next = await api.status(room);
        if (active) {
          setStatus(next);
          setPollError("");
          if (identity && next.sessionId === identity.sessionId && !next.participants.some(p => p.participantId === identity.participantId)) {
            write("room:" + room, null);
            home();
            setError("방에서 내보내졌어요.");
          }
        }
      } catch (e) {
        if (active) setPollError(errorText(e));
      } finally {
        if (active) timer = window.setTimeout(poll, 1800);
      }
    };
    void poll();
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [room, stage, identity]);
  // Polling is the source of truth for shared stages, settings and proposal votes.
  useEffect(() => {
    if (sendingVote || !identity || !status || status.sessionId !== identity.sessionId ||
        !["lobby", "swipe", "wait", "round-decision", "compromise", "no-match"].includes(stage)) return;
    const participant = status.participants.find(p => p.participantId === identity.participantId);
    if (!participant) return;
    let active = true;
    if (status.status === "DONE") {
      const key = room + ":" + status.currentRound + ":" + (status.matchType || "");
      if (doneResult.current !== key || (stage === "lobby" || stage === "swipe")) {
        void api.result(room).then(data => {
          if (!active) return;
          doneResult.current = key;
          setResult(data);
          setChosen(data.recommendedMenu);
          go(data.matchType === "ROUND_DECISION" ? "round-decision" : "wait");
        }).catch(e => { if (active) setError(errorText(e)); });
        return () => { active = false; };
      }
      if (!result) return;
      if (result.matchType === "ROUND_DECISION") {
        if (stage !== "round-decision") go("round-decision");
        return;
      }
      if (mode === "solo") {
        // The server's saved votes are authoritative, including a star submitted
        // before a browser reload or a lost response.
        if (!result.recommendedMenu || result.matchType === "NO_MATCH") {
          if (stage !== "no-match") go("no-match");
          return;
        }
        if (stage !== "wait") return;
        void action(() => search(status.radiusMeters || radius, result.searchKeyword, result.recommendedMenu, room, status.location || locationQuery, origin, false));
        return;
      }
      if (status.searchApproved) {
        if (lock.current || busy) return;
        const searchKey = key + ":" + (status.proposal?.id || "unanimous");
        if (searchStarted.current === searchKey) return;
        searchStarted.current = searchKey;
        const query = status.location || locationQuery;
        const distance = status.radiusMeters || radius;
        const sharedOrigin = status.lat != null && status.lng != null ? { inputQuery: query, placeName: query, addressName: query, lat: status.lat, lng: status.lng } : null;
        const isVenueCompromise = !status.proposal && isGroupVenueMatch(result.matchType);
        const menu = isVenueCompromise ? null : (status.proposal || result.recommendedMenu);
        const keyword = isVenueCompromise ? "" : (status.proposal?.searchKeyword || result.searchKeyword);
        setChosen(menu);
        setOverrideKeyword(keyword);
        setLocationQuery(query);
        setRadius(distance);
        setOrigin(sharedOrigin);
        void action(() => search(distance, keyword, menu, room, query, sharedOrigin, false));
      } else if (result.matchType !== "UNANIMOUS" && !isGroupVenueMatch(result.matchType)) {
        if (stage !== (status.proposal ? "compromise" : "no-match")) go(status.proposal ? "compromise" : "no-match");
      } else if (stage !== "wait") go("wait");
      return;
    }
    if (status.status === "WAITING") {
      if (identity.isHost && !status.location && stage === "lobby") go("location");
      return;
    }
    const round = status.currentRound;
    const done = participant.currentRoundDone ?? (round === 1 ? participant.round1Done : round === 2 ? participant.round2Done : participant.round3Done);
    if (done) {
      if (stage !== "wait") go("wait");
      return;
    }
    if (cardRound === round && cards.length) {
      if (stage !== "swipe" && cardIndex < cards.length) go("swipe");
      return;
    }
    void api.cards(room, round).then(data => {
      if (!active) return;
      const answered = new Set(getSwipes(identity, round).map(x => x.menuId));
      const next = data.cards.findIndex(c => !answered.has(c.id));
      setCards(data.cards);
      setCardRound(round);
      setCardIndex(next < 0 ? data.cards.length : next);
      setDrag({ x: 0, y: 0 });
      go(next < 0 ? "wait" : "swipe");
    }).catch(e => { if (active) setError(errorText(e)); });
    return () => { active = false; };
  }, [identity, status?.sessionId, status?.status, status?.currentRound, status?.currentRoundDoneCount,
      status?.searchApproved, status?.matchType, status?.proposal?.id, stage, cardRound, loadVersion, result, busy, sendingVote]);

  async function vote(liked: boolean, delayMs = 0, superLiked = false) {
    if (!identity || !cards[cardIndex] || !cardRound) return;
    const card = cards[cardIndex];
    const finalLiked = liked || superLiked;
    const saved = getSwipes(identity, cardRound).filter(
      (v) => v.menuId !== card.id,
    );
    const next = [...saved, { menuId: card.id, liked: finalLiked, superLiked }];
    // Keep the outgoing card mounted until the request and animation finish.
    const [, reply] = await Promise.all([
      delayMs > 0 ? new Promise((resolve) => window.setTimeout(resolve, delayMs)) : Promise.resolve(),
      api.swipe(room, identity.participantId, cardRound, [
        { menuId: card.id, liked: finalLiked, superLiked },
      ], mode === "solo" && superLiked),
    ]);
    // Session ratings can change the user's profile, so don't reuse a stale result.
    invalidateTasteStart();
    write(swipeKey(identity, cardRound), next);
    if (roomRef.current !== room) return;
    const answered = new Set(next.map((x) => x.menuId));
    const index = cards.findIndex((c) => !answered.has(c.id));
    if (reply.sessionStatus === "DONE" || reply.currentRound !== cardRound || index < 0) {
      // In solo mode a super like can end the session before all cards are rated.
      // Do not temporarily show the next card while fetching the new server status.
      setCardIndex(cards.length);
      go("wait");
    } else setCardIndex(index);
    void api.status(room).then(nextStatus => {
      if (roomRef.current === room) setStatus(nextStatus);
    }).catch(() => {});
  }
  async function search(
    distance = radius,
    keyword = overrideKeyword,
    _menu = chosen,
    useRoom = room,
    query = locationQuery,
    coordinates = origin,
    groupSearch = groupSearchMode,
  ) {
    if (!query.trim()) throw Error("출발 위치를 입력해 주세요.");
    setRadius(distance);
    setGroupSearchMode(groupSearch);
    go("searching");
    try {
      const response = await api.restaurants(
        useRoom,
        query.trim(),
        distance,
        groupSearch ? undefined : (_menu?.name || keyword),
        coordinates,
        groupSearch,
      );
      setRestaurantResult(response);
      setOrigin(response.origin);
      setRestaurantIndex(0);
      setSplitView(!!response.splitPlan && (groupSearch || result?.matchType === "GROUP_SPLIT"));
      if (identity)
        saveRoom({ identity, mode, location: query, radius: distance });
      // Kakao distances are straight-line distances; don't label them as walking distance.
      if (response.restaurants.length) {
        go("result");
      } else go("empty");
    } catch (e) {
      go("location");
      throw e;
    }
  }

  async function decideRound(choice: RoundChoice) {
    if (!identity || !result?.roundDecision) return;
    const next = await api.decideRound(room, identity.participantId, result.roundDecision.round, choice);
    doneResult.current = "";
    searchStarted.current = "";
    setResult(null);
    setRestaurantResult(null);
    setGroupSearchMode(false);
    setSplitView(false);
    setStatus(next);
    if (choice === "CONTINUE") {
      setCardRound(0);
      go("lobby");
    } else go("wait");
  }

  async function searchSplitOptions() {
    const query = status?.location || locationQuery;
    const distance = status?.radiusMeters || radius;
    const coordinates = status?.lat != null && status?.lng != null
      ? { inputQuery: query, placeName: query, addressName: query, lat: status.lat, lng: status.lng }
      : origin;
    setChosen(null);
    setOverrideKeyword("");
    setLocationQuery(query);
    await search(distance, "", null, room, query, coordinates, true);
  }

  async function confirmLocation() {
    if (!locationQuery.trim()) throw Error("출발 위치를 입력해 주세요.");
    if (import.meta.env.VITE_KAKAO_MAP_KEY && !origin) setOrigin(await resolvePlace(locationQuery));
    setDistanceChoice(null);
    go("distance");
  }
  async function confirmDistance() {
    if (distanceChoice === null) throw Error("이동 가능한 거리를 선택해 주세요.");
    const distance = distanceChoice;
    setRadius(distance);
    if (!locationQuery.trim()) throw Error("출발 위치를 입력해 주세요.");
    if (identity && status?.status === "WAITING") {
      const next = await api.settings(room, identity.participantId, locationQuery, distance, origin);
      setStatus(next);
      saveRoom({ identity, mode, location: locationQuery, radius: distance });
      if (mode === "solo") setStatus(await api.start(room, identity.participantId));
      go("lobby");
    } else if (identity && result) {
      if (identity.isHost) setStatus(await api.settings(room, identity.participantId, locationQuery, distance, origin));
      const isVenue = groupSearchMode || (isGroupVenueMatch(result.matchType) && !status?.proposal);
      await search(distance, isVenue ? "" : (overrideKeyword || result.searchKeyword), isVenue ? null : chosen,
        room, locationQuery, origin, groupSearchMode);
    } else {
      const created = await api.create();
      const data = await api.join(created.sessionId, { nickname: nickname || "나", allergens: allRestrictions(), userKey: getUserKey() });
      setMode("solo");
      storeIdentity(data, "solo", locationQuery, distance, created.inviteCode);
      await search(distance, chosen?.searchKeyword, chosen, created.sessionId);
    }
  }
  async function animateVote(liked: boolean, superLiked = false) {
    if (busy || voteLock.current || !identity || !cards[cardIndex] || !cardRound) return;
    if (superLiked && superLikeUsed) return;
    voteLock.current = true;
    pointer.current = null;
    setSendingVote(true);
    setVoteError("");
    setSelectedVote(superLiked ? "super" : liked ? "like" : "dislike");
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const bounds = deckRef.current?.getBoundingClientRect();
    try {
      // Light the star briefly, then send the card upward with a softer exit.
      if (superLiked && !reduced) await new Promise(resolve => window.setTimeout(resolve, 90));
      setDrag(superLiked
        ? { x: 0, y: -Math.max(520, (bounds?.height || 0) + 80) }
        : { x: (liked ? 1 : -1) * Math.max(440, (bounds?.width || 0) + 80), y: 0 });
      await vote(liked, reduced ? 0 : 300, superLiked);
    } catch (e) {
      if (roomRef.current === room) {
        setVoteError(errorText(e));
        // A timed-out request may have reached the server. Polling reconciles it.
        void api.status(room).then(nextStatus => {
          if (roomRef.current === room) setStatus(nextStatus);
        }).catch(() => {});
      }
    } finally {
      voteLock.current = false;
      setDrag({ x: 0, y: 0 });
      setSelectedVote(null);
      setSendingVote(false);
    }
  }
  async function copy(value: string, label: string) {
    try {
      await copyText(value);
      setCopied(label + " 복사 완료");
    } catch (e) {
      setError(errorText(e));
    }
  }
  const card = cards[cardIndex];
  const superLikeUsed = (() => {
    if (!identity) return false;
    const serverUsed =
      status?.participants.find((p) => p.participantId === identity.participantId)
        ?.superLikeUsed ?? false;
    if (serverUsed) return true;
    const maxR = Math.max(cardRound, status?.currentRound || 1);
    for (let r = 1; r <= maxR; r++) {
      if (getSwipes(identity, r).some((v) => v.superLiked)) return true;
    }
    return false;
  })();
  const decision = result?.roundDecision;
  const proposal = status?.proposal;
  const agreedCount = status?.participants.filter(p => p.agreedProposalId === proposal?.id).length || 0;
  const alreadyAgreed = !!proposal && status?.participants.some(p => p.participantId === identity?.participantId && p.agreedProposalId === proposal.id);
  const selectedRestaurant = restaurantResult?.restaurants[restaurantIndex];
  const displayMenu =
    isGroupVenueMatch(result?.matchType) && !overrideKeyword
      ? result?.recommendedVenueType
      : restaurantResult?.menuName || chosen?.name || result?.searchKeyword;
  const splitPlan = restaurantResult?.splitPlan;
  const showSplit = !!splitPlan && splitView;
  const canReturnToCompromise = groupSearchMode && !status?.searchApproved
    && !isGroupVenueMatch(result?.matchType) && !!result;
  const showError =
    error ||
    (["join", "lobby", "swipe", "wait", "round-decision", "compromise", "no-match"].includes(stage)
      ? pollError
      : "");
  const isBrand = stage === "home" || stage === "group-choice";
  const backHome = (
    <button className="plain back" onClick={home}>
      <img src={closeIcon} width="20" height="20" alt="닫기" />
    </button>
  );
  return (
    <Shell modern brand={isBrand} stage={stage} sheetOpen={stage === "group-choice"}
      sheet={<div className="sheet-shade" onClick={() => go("home")} onKeyDown={e => { if (e.key === "Escape") go("home"); }}>
        <div role="dialog" aria-modal="true" aria-label="그룹으로 정하기" className="group-sheet" onClick={e => e.stopPropagation()}>
          <div className="sheet-handle" />
          <Button variant="blue" onClick={() => void action(() => newSession("group"))}>그룹 새로 생성하기</Button>
          <Button variant="blue-outline" onClick={() => go("join-code")}>방 코드로 참여하기</Button>
        </div>
      </div>}
    >
      {isBrand && <>
        <img className="brand-logo" src={logo} width="173" height="60" alt="PICKNIC" />
        <div className="actions">
          <Button onClick={() => go("group-choice")}>그룹으로 정하기</Button>
          <Button variant="secondary" onClick={startSolo}>혼자 추천받기</Button>
          <Button variant="secondary" onClick={() => go("taste")}>내 취향 테스트하기</Button>
        </div>
      </>}
      {stage === "taste" && <TasteTest onClose={home} />}
      {stage === "join-code" && (
        <>
          {backHome}
          <h1>방 코드로 참여하기</h1>
          <p className="muted">친구에게 받은 4자리 코드를 입력해 주세요.</p>
          <input
            className="input"
            aria-label="방 코드"
            placeholder="예: P2CK"
            maxLength={4}
            value={manualCode}
            autoCapitalize="characters"
            onChange={(e) => setManualCode(e.target.value.toUpperCase())}
          />
          <div className="actions">
            <Button
              disabled={busy}
              onClick={() => void action(() => openInvite(manualCode.trim()))}
            >
              참여하기
            </Button>
          </div>
        </>
      )}
      {stage === "join" && <>
        {backHome}
        <h1>닉네임을 알려주세요</h1>
        <label className="summary-label" htmlFor="nickname">닉네임</label>
        <input className="large-input" id="nickname" value={nickname} placeholder="닉네임"
          onChange={e => setNickname(e.target.value)} maxLength={30} onKeyDown={e => { if (e.key === "Enter" && nickname.trim()) go("allergy"); }} />
        <div className="actions"><Button disabled={!nickname.trim() || busy} onClick={() => go("allergy")}>다음으로</Button></div>
      </>}
      {stage === "allergy" && <>
        <button className="plain back" onClick={() => mode === "solo" ? home() : go("join")}><img src={closeIcon} width="20" height="20" alt="뒤로" /></button>
        <h1>알러지가 있는 재료를<br/>선택해 주세요</h1>
        <Chips items={["달걀","우유","밀","갑각류","대두","견과류","생선","없음"]}
          selected={allergens.length ? allergens : ["없음"]}
          onToggle={a => a === "없음" ? setAllergens([]) : toggleAllergen(a)}/>
        {mode === "group" && <div className="summary-stack"><div><p>닉네임</p><strong>{nickname}</strong></div></div>}
        <div className="actions"><Button disabled={busy} onClick={() => void action(submitAllergy)}>다음으로</Button></div>
      </>}
      {stage === "location" && <>
        {backHome}
        <h1>어디서 출발하나요?</h1>
        <div className="input-row location-input">
          <input className="input" aria-label="출발 위치" placeholder="⌕ 출발 위치 검색" value={locationQuery} enterKeyHint="search" disabled={busy}
            onChange={e => { setLocationQuery(e.target.value); setOrigin(null); }}
            onKeyDown={e => { if (e.key === "Enter" && locationQuery.trim()) void action(async () => setOrigin(await resolvePlace(locationQuery))); }} />
          <button className="icon-button" aria-label="현재 위치" disabled={busy} onClick={() => void action(async () => {const place = await currentAddress();setOrigin(place);setLocationQuery(place.addressName);})}><img src={locationIcon} width="24" height="24" alt="" /></button>
        </div>
        {origin && <>
          <MapPreview origin={origin} radius={radius} label="카카오맵" />
          <p className="muted small">{origin.addressName}</p>
        </>}
        <div className="summary-stack"><div><p>알러지 재료</p><strong>{allRestrictions().join(", ") || "없음"}</strong></div>{mode === "group" && <div><p>닉네임</p><strong>{nickname}</strong></div>}</div>
        <div className="actions"><Button disabled={busy || !identity || !locationQuery.trim()} onClick={() => void action(confirmLocation)}>다음으로</Button></div>
      </>}
      {stage === "distance" && <>
        <button className="plain back" onClick={() => go("location")}><img src={closeIcon} width="20" height="20" alt="뒤로" /></button>
        <h1>이동 가능한 거리를<br/>알려주세요</h1>
        <Chips items={["500m","1km","2km"]} selected={distanceChoice === null ? [] : [formatRadius(distanceChoice)]} onToggle={value => setDistanceChoice(value === "500m" ? 500 : value === "1km" ? 1000 : 2000)} />
        <div className="summary-stack"><div><p>출발 위치</p><strong>{locationQuery}</strong></div><div><p>알러지 재료</p><strong>{allRestrictions().join(", ") || "없음"}</strong></div>{mode === "group" && <div><p>닉네임</p><strong>{nickname}</strong></div>}</div>
        <div className="actions"><Button disabled={busy || distanceChoice === null} onClick={() => void action(confirmDistance)}>다음으로</Button></div>
      </>}
      {stage === "lobby" && mode === "solo" && <div className="middle loading-screen" role="status">
        <img src={loader} width="64" height="64" alt="" />
        <h1>추천 카드를 준비하고 있어요</h1>
        {status?.status === "WAITING" && identity?.isHost && status.location && !busy &&
          <Button onClick={() => void action(async () => setStatus(await api.start(room, identity.participantId)))}>추천 시작하기</Button>}
      </div>}
    {stage === "lobby" && mode === "group" && (() => {
      const displayCode = status?.inviteCode || "";
      return <>
        {backHome}
        <h1 className="room-title">친구를 초대하세요!</h1>
        <div className="code-grid" aria-label={"방 코드 " + displayCode}>
          {displayCode.split("").map((letter, i) => <span key={i}>{letter}</span>)}
        </div>
        {displayCode && <QrInvite code={displayCode} url={roomUrl(displayCode)} />}
        <div className="invite-actions">
          <Button
            variant="blue-outline"
            disabled={!displayCode}
            onClick={() => void copy(displayCode, "방 코드")}
          >
            코드 복사
          </Button>
          <Button
            variant="blue-outline"
            disabled={!displayCode}
            onClick={() => void copy(roomUrl(displayCode), "초대 링크")}
          >
            링크 복사
          </Button>
        </div>
        {copied && <p className="muted small center" role="status">{copied}</p>}
        <div className="list-heading"><h3>함께할 친구들</h3><span>총 {status?.participantCount ?? 0}명 참여 중</span></div>
        <div className="row-list">{status?.participants.map(p => <div className={"row member " + (p.isHost ? "host" : "")} key={p.participantId}>
          <span>{p.nickname}</span>{p.isHost ? <span className="member-tag">방장</span> : identity?.isHost && <button className="member-tag" disabled={busy} onClick={() => {
            if (window.confirm(p.nickname + "님을 내보낼까요?")) void action(async () => setStatus(await api.kick(room,identity.participantId,p.participantId)));
          }}>내보내기</button>}</div>)}</div>
        <div className="actions">{identity?.isHost && status?.status === "WAITING" ? <>
          <p className="muted small center">친구들이 모두 모이면 시작해 주세요.</p>
          <Button disabled={busy} onClick={() => void action(async () => setStatus(await api.start(room,identity.participantId)))}>함께 시작하기</Button>
        </> : <p className="muted small center">방장이 시작하면 자동으로 넘어가요.</p>}</div>
      </>;
      })()}
      {stage === "swipe" && card && (() => {
        const isSuperPull = selectedVote === "super" || (!superLikeUsed && drag.y < -30 && Math.abs(drag.y) > Math.abs(drag.x) * 1.1);
        const dragMag = Math.hypot(drag.x, drag.y);
        const soloFinishing = mode === "solo" && selectedVote === "super";
        return <>
        <div className="progress" aria-label={cardIndex + 1 + "/" + cards.length}>
          {cards.map((c,i) => <span key={c.id} className={
            i < cardIndex
              ? "filled"
              : i === cardIndex && (dragMag > 0 || selectedVote)
                ? (isSuperPull ? "super-liking" : selectedVote === "like" || drag.x > 0 ? "liking" : "disliking")
                : ""
          } />)}
        </div>
        <div ref={deckRef} className={"card-deck session-swipe-deck" +
          (dragMag > 30 ? " revealing" : "") + (soloFinishing ? " solo-finishing" : "")}
          aria-busy={sendingVote}>
          {soloFinishing && <div className="swipe-finish-message" role="status">
            <img src={superLikeActive} width="44" height="44" alt="" />
            <strong>{card.name}</strong>
            <span>선택한 음식으로 추천받는 중</span>
          </div>}
          {[cards[cardIndex + 1], card].filter((item): item is MenuCard => !!item).map((item) => {
            const current = item.id === card.id;
            const superExit = current && selectedVote === "super" && drag.y <= -400;
            return (
              <div
                key={item.id}
                className={current
                  ? "menu-card deck-current " +
                    (sendingVote ? "sending " : pointer.current === null ? "settling " : "") +
                    (isSuperPull ? "super-pulling " : "") + (superExit ? "super-exit" : "")
                  : "menu-card deck-next"}
                aria-hidden={current ? undefined : true}
                inert={!current}
                style={current ? { transform: `translate3d(${drag.x}px, ${drag.y}px, 0) rotate(${drag.x / 25}deg) scale(${superExit ? 0.92 : 1})` } : undefined}
                onPointerDown={current ? (e) => {
                  if (busy || voteLock.current || !e.isPrimary || (e.target as HTMLElement).closest("button")) return;
                  pointer.current = { x: e.clientX, y: e.clientY, id: e.pointerId };
                  e.currentTarget.setPointerCapture(e.pointerId);
                } : undefined}
                onPointerMove={current ? (e) => {
                  if (pointer.current?.id !== e.pointerId || voteLock.current) return;
                  const dx = e.clientX - pointer.current.x;
                  const rawDy = e.clientY - pointer.current.y;
                  const dy = !superLikeUsed && rawDy < 0 ? rawDy : 0;
                  setDrag({ x: dx, y: dy });
                } : undefined}
                onPointerCancel={current ? (e) => {
                  if (pointer.current?.id === e.pointerId) { pointer.current = null; setDrag({ x: 0, y: 0 }); }
                } : undefined}
                onLostPointerCapture={current ? (e) => {
                  if (pointer.current?.id === e.pointerId) { pointer.current = null; setDrag({ x: 0, y: 0 }); }
                } : undefined}
                onPointerUp={current ? (e) => {
                  if (pointer.current?.id !== e.pointerId) return;
                  const dx = e.clientX - pointer.current.x;
                  const dy = e.clientY - pointer.current.y;
                  pointer.current = null;
                  if (!superLikeUsed && dy < -75 && Math.abs(dy) > Math.abs(dx) * 1.15) {
                    void animateVote(true, true);
                  } else if (Math.abs(dx) > 60) {
                    void animateVote(dx > 0, false);
                  } else {
                    setDrag({ x: 0, y: 0 });
                  }
                } : undefined}
              >
                <button
                    type="button"
                    aria-label={superLikeUsed ? "슈퍼 좋아요 사용 완료" : "슈퍼 좋아요 (세션 1회)"}
                    disabled={!current || busy || sendingVote || superLikeUsed}
                    className={"vote super-like-btn" + (superLikeUsed ? " used" : "") + (current && isSuperPull ? " active" : "")}
                    onClick={() => void animateVote(true, true)}
                  >
                    <img src={current && isSuperPull ? superLikeActive : superLikeIcon} alt="" />
                    {current && !superLikeUsed && <span className="super-spark s1" aria-hidden="true" />}
                    {current && !superLikeUsed && <span className="super-spark s2" aria-hidden="true" />}
                </button>
                <MenuImage menu={item} /><h2>{item.name}</h2>
                <div className="votes">
                    <button type="button" aria-label="별로예요" disabled={!current || busy || sendingVote} className="vote" onClick={() => void animateVote(false, false)}><img src={current && !isSuperPull && (selectedVote === "dislike" || drag.x < -40) ? dislikeActive : dislikeIcon} alt="" /></button>
                    <button type="button" aria-label="좋아요" disabled={!current || busy || sendingVote} className="vote yes" onClick={() => void animateVote(true, false)}><img src={current && !isSuperPull && (selectedVote === "like" || drag.x > 40) ? likeActive : likeIcon} alt="" /></button>
                </div>
              </div>
            );
          })}
        </div>
        <p className="swipe-hint">
          {superLikeUsed
            ? "카드를 좌우로 밀어 취향을 알려주세요"
            : mode === "solo"
              ? "위로 밀거나 별을 누르면 바로 음식점을 찾아요"
              : "좌우로 밀거나, 위로 올려 슈퍼 좋아요 ★ (1회)"}
        </p>
        {voteError && <p className="error" role="alert">{voteError}</p>}
      </>;
      })()}
      {stage === "wait" && mode === "solo" && <div className="middle loading-screen" role="status">
        <img src={loader} width="64" height="64" alt="" />
        <h1>추천 결과를 준비하고 있어요</h1>
      </div>}
      {stage === "wait" && mode === "group" && <>
        <h1 className="room-title">친구들을 기다리고 있어요</h1>
        <div className="list-heading"><h3>현재 참여자</h3><span>총 {Math.max(0,(status?.participantCount || 0)-(status?.currentRoundDoneCount || 0))}명 진행 중</span></div>
        <div className="row-list">{status?.participants.map(p => <div className={"row member " + (p.isHost ? "host" : "")} key={p.participantId}>
          <span>{p.nickname}</span><span className={"member-tag " + (p.currentRoundDone ? "done" : "")}>{p.isHost ? "방장" : p.currentRoundDone ? "완료" : "진행중"}</span></div>)}</div>
        <div className="actions">{identity?.isHost && mode === "group" && status && status.matchType !== "ROUND_DECISION" && <Button disabled={busy || (status.status === "DONE" && !result)} onClick={() => void action(async () => {
          if (status.status === "DONE") setStatus(await api.approve(room,identity.participantId));
          else if (window.confirm("진행 중인 선택을 종료할까요?")) setStatus(await api.finish(room,identity.participantId));
        })}>{status.status === "DONE" ? "음식점 찾기" : "지금 종료하기"}</Button>}</div>
      </>}
      {stage === "round-decision" && decision && <>
        <h1 className="room-title">어떻게 진행할까요?</h1>
        <p className="muted small center">{decision.round}라운드 평가 완료 · 최대 {decision.maxRounds}라운드</p>
        <article className="decision-summary">
          <strong>{decision.fullSingleAvailable ? "한 곳에서 전원 메뉴 확인"
            : decision.canSplit ? "그룹으로 나누면 전원 메뉴 확인" : "아직 전원 만족 식당을 확인하지 못했어요"}</strong>
          <p>{result?.reason}</p>
        </article>
        {identity?.isHost ? <div className="actions decision-actions">
          {decision.canSplit && <Button disabled={busy} onClick={() => void action(() => decideRound("SPLIT"))}>
            그룹으로 나눠 먹기
          </Button>}
          {decision.fullSingleAvailable && <Button disabled={busy} onClick={() => void action(() => decideRound("TOGETHER"))}>
            함께 먹을 식당 보기
          </Button>}
          {decision.canContinue && <Button variant={decision.canSplit || decision.fullSingleAvailable ? "secondary" : undefined}
            disabled={busy} onClick={() => void action(() => decideRound("CONTINUE"))}>
            카드 {decision.nextCardCount}장 더 평가하기
          </Button>}
          {!decision.canContinue && <p className="muted small center">추가 카드 평가를 더 진행할 수 없어요.</p>}
          {!decision.fullSingleAvailable && <Button variant="secondary" disabled={busy}
            onClick={() => void action(() => decideRound("TOGETHER"))}>현재 응답으로 함께 먹을 메뉴 찾기</Button>}
        </div> : <div className="actions">
          <p className="muted center">방장이 다음 라운드 또는 추천 결과를 선택할 때까지 기다려 주세요.</p>
        </div>}
      </>}
      {stage === "compromise" && proposal && <>
        <h1 className="problem-title">모두가 좋아한 메뉴가 없어요</h1>
        <p className="muted small center">아직 평가하지 않은 절충 메뉴예요</p>
        <MenuImage menu={proposal} height={195}/><h2 className="center">{proposal.name}</h2>
        <div className={"row member " + (alreadyAgreed ? "host" : "")}><span>동의 현황</span><span className="member-tag">{agreedCount}/{status?.participantCount}</span></div>
        <div className="actions">
          {!alreadyAgreed && <Button disabled={busy} onClick={() => identity && void action(async () => setStatus(await api.agree(room,identity.participantId,proposal.id)))}>이 메뉴로 진행하기</Button>}
          <Button variant="secondary" disabled={busy} onClick={() => identity && void action(async () => setStatus(await api.otherProposal(room,identity.participantId,proposal.id)))}>다른 메뉴 추천 받기</Button>
          {mode === "group" && (status?.participantCount || 0) > 1 && <Button variant="secondary" disabled={busy} onClick={() => void action(searchSplitOptions)}>그룹으로 나눠보기</Button>}
        </div>
      </>}
      {stage === "no-match" && <>
        <h1 className="problem-title">메뉴를 정하지 못했어요</h1>
        <p className="muted small center">비선호와 알레르기 조건은 유지돼요</p>
        <div className="actions">
          {identity?.isHost && (mode === "solo" || (status?.currentRound || 0) < 4) && <Button disabled={busy} onClick={() => void action(async () => {setStatus(await api.retry(room,identity.participantId));setResult(null);doneResult.current="";setCardRound(0);go("lobby");})}>더 골라보기</Button>}
          {!identity?.isHost && <p className="center muted small">방장이 다시 시작할 때까지 기다려 주세요.</p>}
          {mode === "group" && (status?.participantCount || 0) > 1 && <Button variant="secondary" disabled={busy} onClick={() => void action(searchSplitOptions)}>그룹으로 나눠보기</Button>}
          <Button variant="secondary" onClick={home}>결과 없이 종료</Button>
        </div>
      </>}
      {stage === "searching" && <div className="middle loading-screen" role="status">
        <img src={loader} width="64" height="64" alt="" />
        <h1>음식점을 찾고 있어요</h1>
      </div>}
      {stage === "result" && showSplit && splitPlan && <>
        <SplitPlanView plan={splitPlan} origin={restaurantResult?.origin} radius={radius}
          onSingle={() => setSplitView(false)} onCopy={text => void copy(text, "그룹 분할 결과")} />
        <div className="actions">
          {copied && <p className="muted small center" role="status">{copied}</p>}
          {canReturnToCompromise && <Button variant="secondary" onClick={() => go(status?.proposal ? "compromise" : "no-match")}>함께 먹을 메뉴 고르기</Button>}
          <button className="link center" onClick={home}>홈으로 돌아가기</button>
        </div>
      </>}
      {stage === "result" && !showSplit && selectedRestaurant && <>
        <h1 className="room-title">오늘의 추천 음식점</h1>
        {groupSearchMode && !splitPlan && (selectedRestaurant.coveredCount ?? 0) < (result?.totalParticipants ?? 0) &&
          <p className="muted small center">현재 후보에서는 더 많은 인원을 만족시키는 분할안을 찾지 못했어요.</p>}
        {splitPlan && <button type="button" className="split-option" onClick={() => setSplitView(true)}>
          <strong>{splitPlan.groups.length}개 그룹으로 나누면 {splitPlan.coveredCount}/{splitPlan.totalParticipants}명 메뉴 확인</strong>
          <span>그룹 분할안 보기 →</span>
        </button>}
        <article className="result-card">
          <MapPreview origin={restaurantResult?.origin} radius={radius} restaurant={selectedRestaurant} label="카카오맵" />
          <div className="restaurant-title">
            <h2>{selectedRestaurant.name}</h2>
            <span>직선 {selectedRestaurant.distanceMeters ?? "-"}m</span>
          </div>
          {(() => {
            const catParts = (selectedRestaurant.category || "")
              .split(">")
              .map((s) => s.trim())
              .filter((s) => s && s !== "음식점");
            const actualCategory = catParts[catParts.length - 1] || "";
            const total = selectedRestaurant.totalParticipants ?? 0;
            const hasGroupCoverage = total > 1 && selectedRestaurant.coveredCount != null;
            const covered = selectedRestaurant.coveredCount ?? 0;
            const isAllCovered = hasGroupCoverage && covered >= total;
            const isPartialCovered = hasGroupCoverage && covered > 0 && covered < total;
            const isVenueMode = groupSearchMode || (isGroupVenueMatch(result?.matchType) && !status?.proposal);
            const matchEntries = selectedRestaurant.participantMatches
              ? Object.entries(selectedRestaurant.participantMatches)
              : [];
            const superTotal = selectedRestaurant.superLikeTotal ?? 0;
            const superCovered = selectedRestaurant.superLikeCoveredCount ?? 0;
            const superMatches = selectedRestaurant.superLikeMatches ?? {};

            const metaTitle = isVenueMode ? (actualCategory || displayMenu) : displayMenu;
            const metaStatus = result?.matchType === "UNANIMOUS"
              ? `${result.totalParticipants}명 모두 좋아요`
              : isVenueMode
                ? (isAllCovered
                    ? "전원 메뉴 만족"
                    : isPartialCovered
                      ? `${total}명 중 ${covered}명 메뉴 확인`
                      : "주변 대안 식당")
                : "추천";

            const reasonText = status?.proposal && status.searchApproved && !groupSearchMode
              ? "모두 동의한 절충 메뉴를 검색했어요."
              : isVenueMode && hasGroupCoverage
                ? (isAllCovered
                    ? "참여자 모두가 고른 메뉴를 한 곳에서 즐길 수 있어요."
                    : isPartialCovered
                      ? `${matchEntries.length > 0 ? matchEntries.map(([who]) => `${who}님`).join(", ") + " 메뉴가" : "일부 참여자 메뉴가"} 확인된 후보 식당이에요.`
                      : "조건과 가까운 주변 후보 식당이에요.")
                : (result?.reason || "카카오맵 검색 결과");

            return (
              <>
                <div className="restaurant-badges">
                  {selectedRestaurant.rating != null && (
                    <span className="badge rating">
                      ★ {selectedRestaurant.rating.toFixed(1)}
                      {selectedRestaurant.reviewCount != null ? ` (${selectedRestaurant.reviewCount})` : ""}
                    </span>
                  )}
                  {actualCategory && (
                    <span className="badge">{actualCategory}</span>
                  )}
                  {hasGroupCoverage && covered > 0 ? (
                    <span className={"badge " + (isAllCovered ? "verified" : "unverified")}>
                      {isAllCovered ? "전원 만족" : `${covered}/${total}명 만족`}
                    </span>
                  ) : (
                    <span className={"badge " + (selectedRestaurant.menuVerified ? "verified" : "unverified")}>
                      {selectedRestaurant.menuVerified ? "메뉴 확인됨" : "메뉴 미확인"}
                    </span>
                  )}
                  {superTotal > 0 && (
                    <span className={"badge " + (superCovered === superTotal ? "verified" : "unverified")}>
                      슈퍼 좋아요 {superCovered}/{superTotal}명
                    </span>
                  )}
                </div>
                {matchEntries.length > 0 ? (
                  <p className="matched-menus">
                    확인된 메뉴:{" "}
                    {matchEntries.map(([who, dish]) =>
                      `${who}님(${dish}${Object.prototype.hasOwnProperty.call(superMatches, who) ? " · 슈퍼 좋아요" : ""})`
                    ).join(", ")}
                  </p>
                ) : (
                  selectedRestaurant.menuVerified &&
                  selectedRestaurant.matchedMenus &&
                  selectedRestaurant.matchedMenus.length > 0 && (
                    <p className="matched-menus">
                      확인된 메뉴: {selectedRestaurant.matchedMenus.slice(0, 2).join(", ")}
                    </p>
                  )
                )}
                <p>
                  {metaTitle} · {metaStatus} · {formatRadius(radius)} 이내
                </p>
                <p>{reasonText}</p>
              </>
            );
          })()}
          <p>{selectedRestaurant.roadAddress || selectedRestaurant.address}</p>
        </article>
        <div className="actions">
          <p className="small center">영업 여부, 메뉴, 알레르기 정보는 방문 전 확인해주세요</p>
          <a
            className="button map-link"
            href={
              selectedRestaurant.lat && selectedRestaurant.lng
                ? `https://map.kakao.com/link/to/${encodeURIComponent(selectedRestaurant.name)},${selectedRestaurant.lat},${selectedRestaurant.lng}`
                : selectedRestaurant.placeUrl
            }
            target="_blank"
            rel="noreferrer"
          >
            카카오맵 길찾기
          </a>
          <div className="result-sub-actions">
            <a
              className="button secondary"
              href={selectedRestaurant.placeUrl}
              target="_blank"
              rel="noreferrer"
            >
              식당 상세 보기
            </a>
            <button
              type="button"
              className="button secondary"
              onClick={() => {
                const addr = selectedRestaurant.roadAddress || selectedRestaurant.address;
                const lines = [
                  "[Picknic] 오늘의 추천 음식점",
                  `${selectedRestaurant.name}${displayMenu ? ` (${displayMenu})` : ""}`,
                  addr ? `주소: ${addr}` : "",
                  selectedRestaurant.distanceMeters != null
                    ? `거리: 약 ${selectedRestaurant.distanceMeters}m`
                    : "",
                ].filter(Boolean);
                const shareText = lines.join("\n");
                const url = selectedRestaurant.placeUrl;
                if (typeof navigator.share === "function") {
                  void navigator
                    .share({
                      title: `[Picknic] ${selectedRestaurant.name}`,
                      text: shareText,
                      url,
                    })
                    .catch((e: unknown) => {
                      if (e instanceof Error && e.name === "AbortError") return;
                      void copy(`${shareText}\n${url}`, "추천 결과");
                    });
                } else {
                  void copy(`${shareText}\n${url}`, "추천 결과");
                }
              }}
            >
              결과 공유하기
            </button>
          </div>
          {copied && <p className="muted small center" role="status">{copied}</p>}
          {restaurantResult && restaurantResult.restaurants.length > 1 && <button className="link center" onClick={() => setRestaurantIndex(i => (i+1)%restaurantResult.restaurants.length)}>다른 음식점 보기</button>}
          {canReturnToCompromise && <Button variant="secondary" onClick={() => go(status?.proposal ? "compromise" : "no-match")}>함께 먹을 메뉴 고르기</Button>}
          <button className="link center" onClick={home}>홈으로 돌아가기</button>
        </div>
      </>}
      {stage === "empty" && <>
        <h1 className="problem-title">{formatRadius(radius)} 안에 후보가 없어요</h1>
        <p className="muted small center">범위를 조금 더 넓혀볼까요?</p>
        <div className="actions">
          <Button disabled={busy || radius >= 2000} onClick={() => void action(() => search(radius < 1000 ? 1000 : 2000))}>{radius < 1000 ? "1km" : "2km"}로 넓히기</Button>
          <Button variant="secondary" onClick={() => go("location")}>출발 위치 바꾸기</Button>
          {canReturnToCompromise && <Button variant="secondary" onClick={() => go(status?.proposal ? "compromise" : "no-match")}>함께 먹을 메뉴 고르기</Button>}
        </div>
      </>}
      {showError && (
        <p className="error" role="alert">
          {showError}{" "}
          {["lobby", "wait", "swipe", "round-decision"].includes(stage) && (
            <button
              className="link"
              onClick={() => {
                setError("");
                setLoadVersion((v) => v + 1);
              }}
            >
              다시 시도
            </button>
          )}{" "}
          {stage === "join" && (
            <button className="link" onClick={() => go("join-code")}>
              방 코드 입력
            </button>
          )}
        </p>
      )}
      {busy && stage !== "searching" && (
        <p className="muted small center" role="status">
          처리 중…
        </p>
      )}
    </Shell>
  );
}
export default App;
