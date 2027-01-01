import { useEffect, useRef, useState } from "react";
import { api } from "./api";
import type {
  Identity,
  MenuCard,
  Origin,
  RestaurantResponse,
  Result,
  SessionStatus,
} from "./api";
import {
  getRoom,
  getSwipes,
  getUserKey,
  read,
  saveRoom,
  swipeKey,
  write,
} from "./storage";
import type { Profile, HistoryItem } from "./storage";
import {
  Shell,
  Button,
  Chips,
  MenuImage,
  Placeholder,
  QR,
  copyText,
  logo,
  closeIcon,
} from "./components";
import { Account, ALLERGENS } from "./Account";
import type { AccountPage } from "./Account";
import MapPreview, { currentAddress, resolvePlace } from "./Map";
import locationIcon from "./assets/33-868-imgIconCurrentLocation.svg";
import "./App.css";

type Stage =
  | "home"
  | "join-code"
  | "invite"
  | "join"
  | "allergy"
  | "location"
  | "lobby"
  | "swipe"
  | "wait"
  | "compromise"
  | "no-match"
  | "direct"
  | "searching"
  | "result"
  | "empty"
  | "account";
const getCode = () =>
  (new URLSearchParams(location.search).get("room") || "").trim().toUpperCase();
const firstCode = getCode();
const saved = firstCode ? getRoom(firstCode) : null;
const validCode = (code: string) => /^[A-HJ-NP-Z2-9]{4}$/.test(code);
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
  window.history.replaceState({}, "", roomUrl(code));
}

function App() {
  const [stage, setStage] = useState<Stage>(
    firstCode ? (saved ? "lobby" : "join") : "home",
  );
  const [mode, setMode] = useState<"group" | "solo">(saved?.mode || "group");
  const [room, setRoom] = useState(firstCode);
  const [identity, setIdentity] = useState<Identity | null>(
    saved?.identity || null,
  );
  const [status, setStatus] = useState<SessionStatus | null>(null);
  const [profile, setProfileState] = useState<Profile | null>(() =>
    read("profile", null),
  );
  const [history, setHistory] = useState<HistoryItem[]>(() =>
    read("history", []),
  );
  const [accountPage, setAccountPage] = useState<AccountPage>("login");
  const [accountReturn, setAccountReturn] = useState<Stage>("home");
  const [nickname, setNickname] = useState(
    saved?.identity.nickname || profile?.nickname || "",
  );
  const [allergens, setAllergens] = useState<string[]>(
    saved?.identity.allergens || profile?.allergens || [],
  );
  const [restriction, setRestriction] = useState("");
  const [locationQuery, setLocationQuery] = useState(saved?.location || "");
  const [radius, setRadius] = useState(saved?.radius || 1000);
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
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [pollError, setPollError] = useState("");
  const [copied, setCopied] = useState("");
  const [showQR, setShowQR] = useState(false);
  const [manualCode, setManualCode] = useState("");
  const pointer = useRef<number | null>(null);
  const lock = useRef(false);
  const [loadVersion, setLoadVersion] = useState(0);

  function go(next: Stage) {
    setError("");
    setCopied("");
    setStage(next);
  }
  function setProfile(value: Profile | null) {
    setProfileState(value);
    write("profile", value);
    if (value) {
      setNickname(value.nickname);
      setAllergens(value.allergens);
    }
  }
  function clearHistory() {
    setHistory([]);
    write("history", []);
  }
  function saveHistory(menu: MenuCard | null) {
    if (!profile?.remember || !menu) return;
    setHistory((previous) => {
      const next = [
        { menu, date: new Date().toISOString() },
        ...previous,
      ].slice(0, 50);
      write("history", next);
      return next;
    });
  }
  function account(page: AccountPage) {
    setAccountReturn(stage);
    setAccountPage(page);
    go("account");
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
  function home() {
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
    setLocationQuery("");
    setOrigin(null);
    setPollError("");
    setShowQR(false);
    go("home");
  }
  function storeIdentity(
    data: Identity,
    selectedMode: "solo" | "group",
    query = locationQuery,
    distance = radius,
  ) {
    setIdentity(data);
    setRoom(data.sessionId);
    setRoomUrl(data.sessionId);
    saveRoom({
      identity: data,
      mode: selectedMode,
      location: query,
      radius: distance,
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
  async function newSession(selectedMode: "solo" | "group", direct = false) {
    const created = await api.create();
    const data = await api.join(created.sessionId, {
      nickname:
        profile?.nickname ||
        nickname.trim() ||
        (selectedMode === "group" ? "방장" : "나"),
      allergens: allRestrictions(),
      userKey: profile?.remember ? getUserKey() : undefined,
    });
    setMode(selectedMode);
    setResult(null);
    setChosen(null);
    setRestaurantResult(null);
    setStatus(null);
    setCardRound(0);
    setCards([]);
    setCardIndex(0);
    setOverrideKeyword(undefined);
    setShowQR(false);
    storeIdentity(data, selectedMode, "", 1000);
    setLocationQuery("");
    setOrigin(null);
    setRadius(1000);
    setNickname(data.nickname);
    if (selectedMode === "group") {
      go("invite");
      return;
    }
    if (direct) {
      go("direct");
      return;
    }
    // Personal mode is a one-participant server session, with identical safety/filtering rules.
    go("allergy");
  }
  function startSolo() {
    const compatible = history.filter(
      (item) => !item.menu.allergens.some((a) => allergens.includes(a)),
    );
    const frequent = compatible.find(
      (item) =>
        compatible.filter((x) => x.menu.id === item.menu.id).length >= 2,
    );
    if (profile?.remember && frequent) {
      setChosen(frequent.menu);
      go("direct");
      return;
    }
    void action(() => newSession("solo"));
  }
  async function openInvite(code: string) {
    if (!validCode(code)) throw Error("올바른 4자리 방 코드를 입력해 주세요.");
    const state = await api.status(code);
    const existing = getRoom(code);
    if (state.status !== "WAITING" && !existing)
      throw Error("이미 시작된 방이에요.");
    setRoom(code);
    setRoomUrl(code);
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
    if (!room) throw Error("방을 먼저 생성하거나 참여해 주세요.");
    const name = nickname.trim() || (mode === "solo" ? "나" : "");
    if (!name) throw Error("닉네임을 입력해 주세요.");
    const data = await api.join(room, {
      participantId: identity?.participantId,
      nickname: name,
      allergens: allRestrictions(),
      userKey: profile?.remember ? getUserKey() : undefined,
    });
    storeIdentity(data, mode);
    if (mode === "solo") {
      const state = await api.start(room, data.participantId);
      setStatus(state);
      go("lobby");
    } else if (data.isHost) {
      go("location");
    } else go("lobby");
  }
  // Poll only active gameplay/lobby routes. Never call result before DONE: server may finalize early.
  useEffect(() => {
    if (!room || !["invite", "join", "lobby", "swipe", "wait"].includes(stage))
      return;
    let active = true,
      timer: number;
    const poll = async () => {
      try {
        const next = await api.status(room);
        if (active) {
          setStatus(next);
          setPollError("");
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
  }, [room, stage]);
  // Server controls the round; local storage stores this browser's answered card IDs for reload.
  useEffect(() => {
    if (
      !identity ||
      !status ||
      status.sessionId !== identity.sessionId ||
      !["lobby", "swipe", "wait"].includes(stage)
    )
      return;
    let active = true;
    if (status.status === "DONE") {
      void api
        .result(identity.sessionId)
        .then((data) => {
          if (!active) return;
          setResult(data);
          setChosen(data.recommendedMenu);
          setOverrideKeyword(undefined);
          const personalVotes = [1, 2, 3].flatMap((round) =>
            getSwipes(identity, round),
          );
          if (
            data.matchType === "NO_MATCH" ||
            (!data.recommendedMenu && !data.searchKeyword) ||
            (mode === "solo" &&
              personalVotes.length > 0 &&
              !personalVotes.some((v) => v.liked))
          ) {
            go("no-match");
            return;
          }
          if (data.matchType !== "UNANIMOUS" && mode === "group") {
            go("compromise");
            return;
          }
          go("location");
        })
        .catch((e) => {
          if (active) setError(errorText(e));
        });
      return () => {
        active = false;
      };
    }
    if (status.status === "WAITING") return;
    const round = status.currentRound;
    const participant = status.participants.find(
      (p) => p.participantId === identity.participantId,
    );
    const done =
      round === 1
        ? participant?.round1Done
        : round === 2
          ? participant?.round2Done
          : participant?.round3Done;
    if (done) {
      if (stage !== "wait") go("wait");
      return;
    }
    if (cardRound === round && cards.length) {
      if (stage === "lobby") go("swipe");
      return;
    }
    void api
      .cards(identity.sessionId, round)
      .then((data) => {
        if (!active) return;
        const answered = new Set(
          getSwipes(identity, round).map((x) => x.menuId),
        );
        const next = data.cards.findIndex((c) => !answered.has(c.id));
        setCards(data.cards);
        setCardRound(round);
        setCardIndex(next < 0 ? data.cards.length : next);
        go(next < 0 ? "wait" : "swipe");
      })
      .catch((e) => {
        if (active) setError(errorText(e));
      });
    return () => {
      active = false;
    };
    // This effect is cancelled only if the relevant server stage/identity changes.
  }, [
    identity,
    status?.sessionId,
    status?.status,
    status?.currentRound,
    stage,
    cardRound,
    loadVersion,
  ]);
  async function vote(liked: boolean) {
    if (!identity || !cards[cardIndex] || !cardRound) return;
    const card = cards[cardIndex];
    const saved = getSwipes(identity, cardRound).filter(
      (v) => v.menuId !== card.id,
    );
    const next = [...saved, { menuId: card.id, liked }];
    // Save only after success; a retry is safe because the server upserts each menu response.
    await api.swipe(room, identity.participantId, cardRound, [
      { menuId: card.id, liked },
    ]);
    write(swipeKey(identity, cardRound), next);
    const answered = new Set(next.map((x) => x.menuId));
    const index = cards.findIndex((c) => !answered.has(c.id));
    if (index < 0) {
      setCardIndex(cards.length);
      go("wait");
    } else setCardIndex(index);
    // Polling also observes the new server state; use the immediate response when available.
    try {
      setStatus(await api.status(room));
    } catch {
      /* next poll retries */
    }
  }
  async function search(
    distance = radius,
    keyword = overrideKeyword,
    menu = chosen,
    useRoom = room,
  ) {
    if (!locationQuery.trim()) throw Error("출발 위치를 입력해 주세요.");
    setRadius(distance);
    go("searching");
    try {
      const response = await api.restaurants(
        useRoom,
        locationQuery.trim(),
        distance,
        keyword,
      );
      setRestaurantResult(response);
      setOrigin(response.origin);
      setRestaurantIndex(0);
      if (identity)
        saveRoom({ identity, mode, location: locationQuery, radius: distance });
      // Kakao distances are straight-line distances; don't label them as walking distance.
      if (response.restaurants.length) {
        saveHistory(menu);
        go("result");
      } else go("empty");
    } catch (e) {
      go("location");
      throw e;
    }
  }
  async function confirmLocation() {
    if (!locationQuery.trim()) throw Error("출발 위치를 입력해 주세요.");
    if (!result && !chosen && mode === "group" && status?.status !== "DONE") {
      if (identity)
        saveRoom({ identity, mode, location: locationQuery, radius });
      go("lobby");
      return;
    }
    if (!room || !identity) {
      const created = await api.create();
      const data = await api.join(created.sessionId, {
        nickname: profile?.nickname || "나",
        allergens: allRestrictions(),
        userKey: profile?.remember ? getUserKey() : undefined,
      });
      setMode("solo");
      storeIdentity(data, "solo");
      await search(radius, chosen?.searchKeyword, chosen, created.sessionId);
      return;
    }
    await search();
  }
  async function copy(value: string, label: string) {
    try {
      await copyText(value);
      setCopied(label + " 복사 완료");
    } catch (e) {
      setError(errorText(e));
    }
  }
  function chooseCompromise(menu: MenuCard | null = chosen) {
    setChosen(menu);
    setOverrideKeyword(
      menu !== result?.recommendedMenu ? menu?.searchKeyword : undefined,
    );
    go("location");
  }
  const card = cards[cardIndex];
  const roundTotal =
    cardRound >= 3 ? 15 : mode === "solo" && cardRound <= 1 ? 5 : 10;
  const progress = (cardRound - 1) * 5 + cardIndex + 1;
  const selectedRestaurant = restaurantResult?.restaurants[restaurantIndex];
  const displayMenu =
    result?.matchType === "VENUE_COMPROMISE" && !overrideKeyword
      ? result.recommendedVenueType
      : chosen?.name || result?.searchKeyword;
  const showError =
    error ||
    (["invite", "join", "lobby", "swipe", "wait"].includes(stage)
      ? pollError
      : "");
  const isModern = (stage === "home" && !profile) || stage === "invite";
  const backHome = (
    <button className="plain back" onClick={home}>
      ‹ 홈
    </button>
  );
  return (
    <Shell modern={isModern} brand={stage === "home" && !profile}>
      {stage === "home" &&
        (profile ? (
          <>
            <div className="swipe-head">
              <button className="plain" onClick={() => account("profile")}>
                ◯ 마이
              </button>
              <span className="muted">{profile.nickname}님</span>
            </div>
            <h1>오늘 뭐 먹지?</h1>
            <p className="muted">함께 또는 혼자, 메뉴를 정해요</p>
            <Placeholder label="× 서비스 일러스트" height={220} />
            <div className="actions">
              <Button
                onClick={() => void action(() => newSession("group"))}
                disabled={busy}
              >
                그룹으로 정하기
              </Button>
              <Button variant="secondary" onClick={startSolo} disabled={busy}>
                혼자 추천받기
              </Button>
              <button className="link center" onClick={() => go("join-code")}>
                방 코드로 참여하기
              </button>
            </div>
          </>
        ) : (
          <>
            <img
              className="brand-logo"
              src={logo}
              width="173"
              height="60"
              alt="PICKNIC"
            />
            <div className="actions">
              <Button
                onClick={() => void action(() => newSession("group"))}
                disabled={busy}
              >
                그룹으로 정하기
              </Button>
              <Button variant="secondary" onClick={startSolo} disabled={busy}>
                혼자 추천받기
              </Button>
              <div className="extra">
                <button className="link" onClick={() => go("join-code")}>
                  방 코드로 참여
                </button>
                <button className="link" onClick={() => account("login")}>
                  로그인
                </button>
              </div>
            </div>
          </>
        ))}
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
      {stage === "invite" && (
        <>
          <button
            className="plain close-icon"
            aria-label="홈으로 돌아가기"
            onClick={home}
          >
            <img src={closeIcon} alt="" />
          </button>
          {showQR ? (
            <>
              <h1 className="room-title">친구를 초대하세요</h1>
              <p className="muted center">QR 코드나 링크로 바로 참여해요</p>
              <QR url={roomUrl(room)} />
              <input
                className="input invite-link"
                readOnly
                value={roomUrl(room)}
                aria-label="초대 링크"
              />
              <Button
                variant="blue-outline"
                onClick={() => void copy(roomUrl(room), "링크")}
              >
                링크 복사
              </Button>
            </>
          ) : (
            <>
              <h1 className="room-title">친구를 초대하세요!</h1>
              <div className="code-grid" aria-label={"방 코드 " + room}>
                {room.split("").map((letter, i) => (
                  <span key={i}>{letter}</span>
                ))}
              </div>
              <Button
                variant="blue-outline"
                onClick={() => void copy(room, "방 코드")}
              >
                방 코드 복사하기
              </Button>
            </>
          )}
          <button
            className="link muted center"
            onClick={() => setShowQR((v) => !v)}
          >
            {showQR ? "방 코드 보기" : "QR · 초대 링크 보기"}
          </button>
          {copied && (
            <p className="muted center" role="status">
              {copied}
            </p>
          )}
          <h3 className="friends-title">함께할 친구들</h3>
          {status?.participants
            .filter((p) => p.participantId !== identity?.participantId)
            .map((p) => (
              <div className="row" key={p.participantId}>
                {p.nickname}
              </div>
            ))}
          <div className="actions">
            <Button
              variant="blue"
              onClick={() =>
                go(
                  (status?.status && status.status !== "WAITING") ||
                    locationQuery
                    ? "lobby"
                    : "allergy",
                )
              }
            >
              다음으로
            </Button>
          </div>
        </>
      )}
      {stage === "join" && (
        <>
          {backHome}
          <h1>
            {status?.participants.find((p) => p.isHost)?.nickname || "친구"}님이
            초대했어요
          </h1>
          <p className="muted">
            함께 먹을 메뉴를 골라요 · 참여 중 {status?.participantCount ?? 0}명
          </p>
          <Placeholder label="그룹 초대 이미지" height={220} />
          <input
            className="input"
            value={nickname}
            placeholder="닉네임"
            aria-label="닉네임"
            onChange={(e) => setNickname(e.target.value)}
          />
          <div className="actions">
            <Button
              disabled={!nickname.trim() || status?.status !== "WAITING"}
              onClick={() => go("allergy")}
            >
              비회원으로 참여
            </Button>
            <Button variant="secondary" onClick={() => account("login")}>
              로그인하고 참여
            </Button>
          </div>
        </>
      )}
      {stage === "allergy" && (
        <>
          {backHome}
          <h1>먹으면 안 되는 게 있나요?</h1>
          <p className="muted">선택한 재료가 든 메뉴는 제외돼요</p>
          {(identity?.isHost || mode === "solo") && (
            <input
              className="input"
              value={nickname}
              placeholder="닉네임"
              aria-label="닉네임"
              onChange={(e) => setNickname(e.target.value)}
            />
          )}
          <p className="field-label">알레르기 유발 성분</p>
          <Chips
            items={ALLERGENS}
            selected={allergens}
            onToggle={toggleAllergen}
          />
          <p className="field-label">식이 제한</p>
          <input
            className="input"
            placeholder="직접 입력 (선택)"
            aria-label="식이 제한"
            value={restriction}
            onChange={(e) => setRestriction(e.target.value)}
          />
          <p className="notice">
            직접 입력한 조건은 서버 메뉴 태그와 일치할 때 적용돼요. 실제 음식의
            알레르기 정보는 방문 전 확인하세요.
          </p>
          <div className="actions">
            <Button disabled={busy} onClick={() => void action(submitAllergy)}>
              입력 완료
            </Button>
            <p className="muted small center">없으면 선택 없이 진행</p>
          </div>
        </>
      )}
      {stage === "location" && (
        <>
          {backHome}
          <h1>어디서 출발하나요?</h1>
          <p className="muted">
            {mode === "group" && !result
              ? "방장이 한 번만 설정해요"
              : "출발 위치와 이동 가능 거리를 정해요"}
          </p>
          <div className="input-row">
            <input
              className="input"
              aria-label="출발 위치"
              placeholder="⌕ 출발 위치 검색"
              value={locationQuery}
              onChange={(e) => {
                setLocationQuery(e.target.value);
                setOrigin(null);
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter" && import.meta.env.VITE_KAKAO_MAP_KEY)
                  void action(async () =>
                    setOrigin(await resolvePlace(locationQuery)),
                  );
              }}
            />
            <button
              className="icon-button"
              aria-label="현재 위치"
              disabled={busy}
              onClick={() =>
                void action(async () => {
                  const place = await currentAddress();
                  setOrigin(place);
                  setLocationQuery(place.addressName);
                })
              }
            >
              <img src={locationIcon} width="24" height="24" alt="" />
            </button>
          </div>
          {import.meta.env.VITE_KAKAO_MAP_KEY && (
            <button
              className="link muted"
              disabled={busy || !locationQuery.trim()}
              onClick={() =>
                void action(async () =>
                  setOrigin(await resolvePlace(locationQuery)),
                )
              }
            >
              지도에서 위치 확인
            </button>
          )}
          <MapPreview origin={origin} radius={radius} />
          {origin && (
            <p className="muted location-summary">
              {origin.placeName} · {origin.addressName}
            </p>
          )}
          <p className="field-label">이동 가능 거리</p>
          <Chips
            items={["500m", "1km", "2km"]}
            selected={[formatRadius(radius)]}
            onToggle={(value) =>
              setRadius(value === "500m" ? 500 : value === "1km" ? 1000 : 2000)
            }
          />
          {mode === "group" && identity && !identity.isHost && (
            <p className="notice">
              방장의 출발 위치를 공유하는 API가 아직 없어 직접 입력해 주세요.
            </p>
          )}
          <div className="actions">
            <Button
              disabled={busy || !locationQuery.trim()}
              onClick={() => void action(confirmLocation)}
            >
              설정 완료
            </Button>
          </div>
        </>
      )}
      {stage === "lobby" && (
        <>
          {backHome}
          <h1>참여자 {status?.participantCount ?? 0}명</h1>
          <p className="muted">모두 들어오면 시작하세요</p>
          {status?.participants.map((p) => (
            <div className="row" key={p.participantId}>
              <span>
                {p.nickname}
                {p.isHost ? " (방장)" : ""}
                {p.participantId === identity?.participantId ? " · 나" : ""}
              </span>
              <span>입장 완료</span>
            </div>
          ))}
          <div className="actions">
            {identity?.isHost && status?.status === "WAITING" ? (
              <>
                <Button
                  disabled={busy}
                  onClick={() =>
                    void action(async () =>
                      setStatus(await api.start(room, identity.participantId)),
                    )
                  }
                >
                  스와이프 시작 (방장)
                </Button>
                <Button variant="secondary" onClick={() => go("invite")}>
                  초대 링크 다시 보기
                </Button>
              </>
            ) : (
              <p className="muted center">
                {status?.status === "WAITING"
                  ? "방장이 시작하면 자동으로 넘어가요"
                  : "진행 상황을 불러오고 있어요"}
              </p>
            )}
          </div>
        </>
      )}
      {stage === "swipe" && card && (
        <>
          <div className="swipe-head">
            <strong>메뉴 고르기</strong>
            <span className="muted">
              {progress} / {Math.max(roundTotal, progress)}
            </span>
          </div>
          <div className="progress">
            {Array.from({ length: Math.max(roundTotal, progress) }, (_, i) => (
              <span key={i} className={i < progress ? "filled" : ""} />
            ))}
          </div>
          <div
            className="menu-card"
            onPointerDown={(e) => {
              pointer.current = e.clientX;
              e.currentTarget.setPointerCapture(e.pointerId);
            }}
            onPointerCancel={() => {
              pointer.current = null;
            }}
            onPointerUp={(e) => {
              const delta =
                pointer.current === null ? 0 : e.clientX - pointer.current;
              pointer.current = null;
              if (Math.abs(delta) > 60 && !busy)
                void action(() => vote(delta > 0));
            }}
          >
            <MenuImage menu={card} />
            <h2>{card.name}</h2>
            <Chips
              items={[
                ...new Set(
                  [
                    card.category,
                    card.carbType,
                    ...card.tastes.slice(0, 1),
                  ].filter(Boolean),
                ),
              ]}
            />
          </div>
          <p className="muted center">← 별로예요　　 좋아요 →</p>
          <div className="votes">
            <button
              aria-label="별로예요"
              disabled={busy}
              className="vote"
              onClick={() => void action(() => vote(false))}
            >
              ×
            </button>
            <button
              aria-label="좋아요"
              disabled={busy}
              className="vote yes"
              onClick={() => void action(() => vote(true))}
            >
              ○
            </button>
          </div>
        </>
      )}
      {stage === "wait" && (
        <>
          <h1>모두의 선택을 모으고 있어요</h1>
          <p className="muted">
            {status?.currentRoundDoneCount ?? 0} /{" "}
            {status?.participantCount ?? 0}명 완료
          </p>
          <div className="middle">
            <span className="loading-dot" />
            <h2>잠시만 기다려 주세요</h2>
          </div>
          <div className="actions">
            {identity?.isHost && status?.status !== "DONE" && (
              <Button
                variant="secondary"
                disabled={busy}
                onClick={() => {
                  if (
                    window.confirm(
                      "미완료 참여자를 제외하고 다음 단계로 진행할까요?",
                    )
                  )
                    void action(async () =>
                      setStatus(await api.next(room, identity.participantId)),
                    );
                }}
              >
                다음 단계로 넘기기 (방장)
              </Button>
            )}
          </div>
        </>
      )}
      {stage === "compromise" && (
        <>
          <h1>모두 좋아한 메뉴가 없어요</h1>
          <p className="muted">{result?.reason}</p>
          <MenuImage menu={chosen} height={230} />
          <h2 className="center">{displayMenu || "절충 메뉴"}</h2>
          <div className="row">
            <span>응답 현황</span>
            <span>
              {result?.respondedParticipants} / {result?.totalParticipants}명
            </span>
          </div>
          <p className="notice">
            이 화면의 선택은 현재 기기에만 적용돼요. 그룹 추가 동의 투표 API가
            아직 없어요.
          </p>
          <div className="actions">
            <Button onClick={() => chooseCompromise()}>
              좋아요, 이걸로 할게요
            </Button>
            <Button variant="secondary" onClick={() => go("no-match")}>
              다른 걸 원해요
            </Button>
          </div>
        </>
      )}
      {stage === "no-match" && (
        <>
          <div className="spacer" />
          <Placeholder label="× 안내" height={150} />
          <h1 className="center">메뉴를 정하지 못했어요</h1>
          <p className="muted center">비선호와 알레르기 조건은 유지해요</p>
          <div className="actions">
            <Button
              disabled={busy}
              onClick={() => void action(() => newSession(mode))}
            >
              더 골라보기 (새 방)
            </Button>
            {result?.searchKeyword && (
              <Button
                variant="secondary"
                onClick={() => {
                  setOverrideKeyword("음식점");
                  go("location");
                }}
              >
                각자 주문 가능한 곳 찾기
              </Button>
            )}
            <Button variant="secondary" onClick={home}>
              결과 없이 종료
            </Button>
          </div>
        </>
      )}
      {stage === "direct" && chosen && (
        <>
          {backHome}
          <h1>오늘은 이 메뉴 어때요?</h1>
          <p className="muted">이 기기의 추천 기록으로 골랐어요</p>
          <MenuImage menu={chosen} height={260} />
          <h2>{chosen.name}</h2>
          <p className="muted">여러 번 추천받았던 메뉴예요.</p>
          <div className="actions">
            <Button
              onClick={() => {
                setMode("solo");
                setOverrideKeyword(chosen.searchKeyword);
                go("location");
              }}
            >
              이 메뉴로 음식점 찾기
            </Button>
            <Button
              variant="secondary"
              disabled={busy}
              onClick={() => void action(() => newSession("solo"))}
            >
              오늘은 직접 골라보기
            </Button>
          </div>
        </>
      )}
      {stage === "searching" && (
        <div className="middle">
          <MapPreview origin={origin} radius={radius} label="지도" />
          <h1>음식점을 찾고 있어요</h1>
          <p className="muted">
            {displayMenu} · {formatRadius(radius)} 이내
          </p>
          <div className="row">
            <span>카카오맵 장소 검색</span>
            <span>진행 중</span>
          </div>
          <div className="row">
            <span>거리 · 조건 필터링</span>
            <span>대기</span>
          </div>
          <div className="row">
            <span>후보 분석</span>
            <span>서버 검색 순위 활용</span>
          </div>
        </div>
      )}
      {stage === "result" && selectedRestaurant && (
        <>
          {mode === "solo" ? (
            <>
              <h1>오늘의 추천</h1>
              <MenuImage menu={chosen} height={170} />
              <h2>{displayMenu}</h2>
              <p className="muted">
                {chosen?.selectionReason || result?.reason || "이전 추천 기록 기반 메뉴"}
              </p>
              <h3>주변 음식점</h3>
              <div className="row restaurant-card">
                <strong>
                  {selectedRestaurant.name} ·{" "}
                  {selectedRestaurant.distanceMeters ?? "-"}m
                </strong>
                <span>메뉴 판매: 미확인</span>
                <a
                  href={selectedRestaurant.placeUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  카카오맵에서 보기 ↗
                </a>
              </div>
            </>
          ) : (
            <>
              <h1>오늘의 음식점</h1>
              <p className="muted">
                {displayMenu} ·{" "}
                {result?.matchType === "UNANIMOUS" &&
                result.respondedParticipants === result.totalParticipants
                  ? "모두 좋아요"
                  : "추천"}{" "}
                · {formatRadius(radius)} 이내
              </p>
              <MapPreview
                origin={restaurantResult?.origin}
                radius={radius}
                restaurant={selectedRestaurant}
                label="음식점 사진 · 지도"
              />
              <h2>{selectedRestaurant.name}</h2>
              <p>직선 거리 {selectedRestaurant.distanceMeters ?? "-"}m</p>
              <p className="muted">
                {chosen?.selectionReason || result?.reason || "카카오맵 검색 결과"} ·{" "}
                {selectedRestaurant.roadAddress || selectedRestaurant.address}
              </p>
              <p>메뉴 판매: 미확인</p>
            </>
          )}
          <div className="actions">
            {mode === "solo" ? (
              <>
                <Button
                  disabled={busy}
                  onClick={() => {
                      const allMenus = [
                        ...(result?.recommendedMenu ? [result.recommendedMenu] : []),
                        ...(result?.alternatives || []),
                      ].filter(
                        (m, idx, arr) => arr.findIndex((x) => x.id === m.id) === idx,
                      );

                      if (allMenus.length > 1) {
                        const currentIdx = allMenus.findIndex(
                          (m) => m.id === chosen?.id,
                        );
                        const next = allMenus[(currentIdx + 1) % allMenus.length];
                        setChosen(next);
                        setOverrideKeyword(next.searchKeyword);
                        void action(() =>
                          search(radius, next.searchKeyword, next),
                        );
                      } else {
                        void action(() => newSession("solo"));
                      }
                    }}
                >
                  다른 메뉴 추천받기
                </Button>
                <Button
                  variant="secondary"
                  disabled={busy}
                  onClick={() => void action(() => newSession("solo"))}
                >
                  오늘은 직접 골라보기
                </Button>
              </>
            ) : (
              <>
                <a
                  className="button"
                  href={selectedRestaurant.placeUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  카카오맵에서 보기
                </a>
                {restaurantResult &&
                  restaurantResult.restaurants.length > 1 && (
                    <Button
                      variant="secondary"
                      onClick={() =>
                        setRestaurantIndex(
                          (i) => (i + 1) % restaurantResult.restaurants.length,
                        )
                      }
                    >
                      다른 음식점 보기
                    </Button>
                  )}
              </>
            )}
            <p className="muted small center">
              영업 · 메뉴 · 알레르기 정보는 방문 전 확인하세요
            </p>
            <button className="link center muted" onClick={home}>
              홈으로 돌아가기
            </button>
          </div>
        </>
      )}
      {stage === "empty" && (
        <>
          <div className="spacer" />
          <MapPreview radius={radius} origin={origin} label="× 지도" />
          <h1 className="center">{formatRadius(radius)} 안에 후보가 없어요</h1>
          <p className="muted center">범위를 넓힐까요?</p>
          <div className="actions">
            <Button
              disabled={busy || radius >= 2000}
              onClick={() =>
                void action(() => search(radius < 1000 ? 1000 : 2000))
              }
            >
              {radius < 1000 ? "1km" : "2km"}로 넓히기
            </Button>
            <Button variant="secondary" onClick={() => go("location")}>
              출발 위치 바꾸기
            </Button>
          </div>
        </>
      )}
      {stage === "account" && (
        <Account
          page={accountPage}
          profile={profile}
          setProfile={setProfile}
          navigate={setAccountPage}
          back={() => go(accountReturn)}
          history={history}
          clearHistory={clearHistory}
        />
      )}
      {showError && (
        <p className="error" role="alert">
          {showError}{" "}
          {["lobby", "wait", "swipe"].includes(stage) && (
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
