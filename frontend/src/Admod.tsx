import { useEffect, useState } from "react";
import type { MenuCard, Result, SessionStatus } from "./api";

interface Bot {
  nickname: string;
  allergens: string[];
  participantId: string;
  actionToken: string;
  submittedRounds: number[];
}

interface BotDraft {
  nickname: string;
  allergens: string;
}

const DEFAULT_DRAFTS: BotDraft[] = [
  { nickname: "민수", allergens: "" },
  { nickname: "지현", allergens: "" },
  { nickname: "현우", allergens: "" },
  { nickname: "수진", allergens: "" },
];

const API_BASE = (
  import.meta.env.VITE_API_BASE_URL ||
  (import.meta.env.DEV ? "" : "https://picknic-api.madcamp-kaist.org")
).replace(/\/$/, "");

async function admodFetch<T>(path: string, body?: unknown): Promise<T> {
  const res = await fetch(API_BASE + "/api" + path, {
    method: body === undefined ? "GET" : "POST",
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(15000),
  });
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!res.ok) {
    throw new Error(data?.message || data?.error || `HTTP ${res.status}`);
  }
  return data as T;
}

function loadSavedBots(sid: string): Bot[] {
  try {
    const raw = sessionStorage.getItem("admod:bots:" + sid);
    return raw ? (JSON.parse(raw) as Bot[]) : [];
  } catch {
    return [];
  }
}

export default function Admod() {
  const [roomInput, setRoomInput] = useState("");
  const [sessionId, setSessionId] = useState("");
  const [status, setStatus] = useState<SessionStatus | null>(null);
  const [result, setResult] = useState<Result | null>(null);

  const [botCount, setBotCount] = useState(2);
  const [drafts, setDrafts] = useState<BotDraft[]>(DEFAULT_DRAFTS);
  const [bots, setBots] = useState<Bot[]>([]);

  const [cardsRound, setCardsRound] = useState(0);
  const [cards, setCards] = useState<MenuCard[]>([]);
  const [picks, setPicks] = useState<Record<string, Record<number, "none" | "like" | "super">>>({});
  const [venueHint, setVenueHint] = useState("");
  const [useDelay, setUseDelay] = useState(false);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [logs, setLogs] = useState<string[]>([]);

  const pushLog = (msg: string) => {
    const ts = new Date().toTimeString().slice(0, 8);
    setLogs((prev) => [`[${ts}] ${msg}`, ...prev].slice(0, 20));
  };

  useEffect(() => {
    if (!sessionId) return;
    sessionStorage.setItem("admod:bots:" + sessionId, JSON.stringify(bots));
  }, [sessionId, bots]);

  // 방 상태 폴링
  useEffect(() => {
    if (!sessionId) return;
    let active = true;
    const poll = async () => {
      try {
        const next = await admodFetch<SessionStatus>(`/sessions/${sessionId}`);
        if (active) setStatus(next);
      } catch {
        /* 다음 폴링에서 재시도 */
      }
    };
    const timer = window.setInterval(() => void poll(), 1500);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [sessionId]);

  // 라운드 변경 시 카드 자동 로드
  useEffect(() => {
    const curRound = status?.currentRound || 0;
    if (!sessionId || !curRound || status?.status === "WAITING" || status?.status === "DONE") {
      return;
    }
    if (curRound === cardsRound && cards.length > 0) return;

    let active = true;
    admodFetch<{ round: number; cards: MenuCard[] }>(
      `/sessions/${sessionId}/cards?round=${curRound}`,
    )
      .then((res) => {
        if (!active) return;
        setCards(res.cards || []);
        setCardsRound(curRound);
        setVenueHint("");
        setPicks((prev) => {
          const next: Record<string, Record<number, "none" | "like" | "super">> = { ...prev };
          bots.forEach((b) => {
            const row: Record<number, "none" | "like" | "super"> = {};
            (res.cards || []).forEach((c) => {
              row[c.id] = "none";
            });
            next[b.participantId] = row;
          });
          return next;
        });
        pushLog(`라운드 ${curRound} 카드 ${(res.cards || []).length}장 로드됨`);
      })
      .catch((e: unknown) => {
        if (active) setError(e instanceof Error ? e.message : String(e));
      });
    return () => {
      active = false;
    };
  }, [sessionId, status?.status, status?.currentRound, cardsRound, cards.length, bots]);

  // 종료 시 결과 로드
  useEffect(() => {
    if (!sessionId || status?.status !== "DONE") {
      setResult(null);
      return;
    }
    let active = true;
    admodFetch<Result>(`/sessions/${sessionId}/result`)
      .then((r) => {
        if (active) setResult(r);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [sessionId, status?.status, status?.matchType, status?.currentRound, status?.proposal?.id, status?.searchApproved]);

  async function connectRoom() {
    const raw = roomInput.trim();
    if (!raw) return;
    setBusy(true);
    setError("");
    try {
      const path =
        raw.length === 4
          ? `/sessions/code/${encodeURIComponent(raw.toUpperCase())}`
          : `/sessions/${encodeURIComponent(raw)}`;
      const st = await admodFetch<SessionStatus>(path);
      setSessionId(st.sessionId);
      setStatus(st);
      setCards([]);
      setCardsRound(0);
      setVenueHint("");
      setBots(loadSavedBots(st.sessionId));
      pushLog(`방 연결됨: ${st.inviteCode || st.sessionId.slice(0, 8)} (${st.status})`);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  }

  async function joinBots() {
    if (!sessionId) return;
    setBusy(true);
    setError("");
    try {
      const added: Bot[] = [];
      for (let i = 0; i < botCount; i++) {
        const d = drafts[i] || { nickname: `봇${i + 1}`, allergens: "" };
        const nickname = d.nickname.trim() || `봇${i + 1}`;
        const allergens = d.allergens
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean);
        const joined = await admodFetch<{
          participantId: string;
          actionToken: string;
        }>(`/sessions/${sessionId}/join`, { nickname, allergens });
        added.push({
          nickname,
          allergens,
          participantId: joined.participantId,
          actionToken: joined.actionToken,
          submittedRounds: [],
        });
        pushLog(`${nickname} 입장 완료${allergens.length ? ` (알러지: ${allergens.join(",")})` : ""}`);
      }
      setBots((prev) => [...prev, ...added]);
      setStatus(await admodFetch<SessionStatus>(`/sessions/${sessionId}`));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  }

  function setPick(botId: string, menuId: number, nextVal: "none" | "like" | "super") {
    const serverUsed =
      status?.participants.find((p) => p.participantId === botId)?.superLikeUsed ?? false;
    if (nextVal === "super" && serverUsed) return;
    setPicks((prev) => {
      const row = { ...(prev[botId] || {}) };
      if (nextVal === "super") {
        Object.keys(row).forEach((k) => {
          const id = Number(k);
          if (row[id] === "super") row[id] = "like";
        });
      }
      row[menuId] = nextVal;
      return { ...prev, [botId]: row };
    });
  }

  function applyPreset(mode: "all" | "none" | "venue") {
    if (!cards.length || !bots.length) return;
    const next: Record<string, Record<number, "none" | "like" | "super">> = {};
    if (mode === "all" || mode === "none") {
      const val = mode === "all" ? "like" : "none";
      bots.forEach((b) => {
        next[b.participantId] = {};
        cards.forEach((c) => {
          next[b.participantId][c.id] = val;
        });
      });
      setVenueHint("");
    } else {
      const byCat = new Map<string, MenuCard[]>();
      cards.forEach((c) => {
        const key = c.category || "기타";
        byCat.set(key, [...(byCat.get(key) || []), c]);
      });
      const [topCat, group] = [...byCat.entries()].sort((a, b) => b[1].length - a[1].length)[0];
      bots.forEach((b, idx) => {
        const chosenId = group[idx % group.length].id;
        next[b.participantId] = {};
        cards.forEach((c) => {
          next[b.participantId][c.id] = c.id === chosenId ? "like" : "none";
        });
      });
      const rest = group.slice(bots.length, bots.length + 3).map((c) => c.name);
      setVenueHint(
        rest.length
          ? `방장 힌트 (${topCat}): ${rest.join(", ")} 중 하나 O -> VENUE_COMPROMISE 유도`
          : `선택 업종: ${topCat}`,
      );
    }
    setPicks(next);
  }

  async function submitBotSwipes() {
    if (!sessionId || !cardsRound || !cards.length || !bots.length) return;
    setBusy(true);
    setError("");
    try {
      const updated = [...bots];
      for (let i = 0; i < updated.length; i++) {
        const b = updated[i];
        if (useDelay && i > 0) {
          await new Promise((r) => window.setTimeout(r, 800));
        }
        const row = picks[b.participantId] || {};
        const responses = cards.map((c) => ({
          menuId: c.id,
          liked: row[c.id] === "like" || row[c.id] === "super",
          superLiked: row[c.id] === "super",
        }));
        await admodFetch(`/sessions/${sessionId}/swipes`, {
          participantId: b.participantId,
          actionToken: b.actionToken,
          round: cardsRound,
          responses,
        });
        if (!b.submittedRounds.includes(cardsRound)) {
          b.submittedRounds = [...b.submittedRounds, cardsRound];
        }
        const likedNames = cards
          .filter((c) => row[c.id] === "like" || row[c.id] === "super")
          .map((c) => (row[c.id] === "super" ? `★${c.name}` : c.name));
        pushLog(`R${cardsRound} ${b.nickname} 제출 | O: ${likedNames.join(", ") || "없음"}`);
      }
      setBots(updated);
      setStatus(await admodFetch<SessionStatus>(`/sessions/${sessionId}`));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  }

  async function handleProposal(action: "agree" | "other") {
    const prop = status?.proposal;
    if (!sessionId || !prop || !bots.length) return;
    setBusy(true);
    setError("");
    try {
      if (action === "agree") {
        for (const b of bots) {
          await admodFetch(`/sessions/${sessionId}/agree`, {
            participantId: b.participantId,
            actionToken: b.actionToken,
            menuId: prop.id,
          });
          pushLog(`${b.nickname} 절충안(${prop.name}) 동의`);
        }
      } else {
        const b = bots[0];
        await admodFetch(`/sessions/${sessionId}/other-proposal`, {
          participantId: b.participantId,
          actionToken: b.actionToken,
          menuId: prop.id,
        });
        pushLog(`${b.nickname} 다른 제안 요청`);
      }
      setStatus(await admodFetch<SessionStatus>(`/sessions/${sessionId}`));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  }

  const curRound = status?.currentRound || 0;
  const inSwipe = !!status && status.status !== "WAITING" && status.status !== "DONE" && curRound > 0;

  return (
    <div style={{ maxWidth: 880, margin: "0 auto", padding: "24px 16px 64px", fontFamily: "Pretendard, sans-serif", color: "#111" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
        <h1 style={{ fontSize: 22, fontWeight: 700, margin: 0 }}>Picknic Admod (봇 제어판)</h1>
        <a href="/" style={{ fontSize: 13, color: "#4b6bfb", textDecoration: "none" }}>메인 앱으로 →</a>
      </div>

      {/* 1. 방 연결 */}
      <section style={boxStyle}>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input
            value={roomInput}
            onChange={(e) => setRoomInput(e.target.value.toUpperCase())}
            onKeyDown={(e) => { if (e.key === "Enter") void connectRoom(); }}
            placeholder="4자리 방 코드 (예: P6SF)"
            style={inputStyle}
          />
          <button disabled={busy || !roomInput.trim()} onClick={() => void connectRoom()} style={btnPrimary}>
            방 연결
          </button>
          {status && (
            <span style={{ fontSize: 13, color: "#333", marginLeft: 8 }}>
              코드 <strong>{status.inviteCode}</strong> · 상태 <strong>{status.status}</strong> · 참여{" "}
              <strong>{status.participantCount}명</strong>
              {inSwipe && ` (완료 ${status.currentRoundDoneCount}/${status.participantCount})`}
            </span>
          )}
        </div>
        {status && status.participants.length > 0 && (
          <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
            {status.participants.map((p) => (
              <span key={p.participantId} style={{ fontSize: 12, padding: "3px 8px", borderRadius: 999, background: p.isHost ? "#e8efff" : "#f2f4f7", color: "#222" }}>
                {p.nickname}{p.isHost ? " (방장)" : ""}{p.currentRoundDone ? " ✓" : ""}{p.superLikeUsed ? " ★" : ""}
              </span>
            ))}
          </div>
        )}
      </section>

      {error && (
        <div style={{ padding: "10px 12px", marginBottom: 14, borderRadius: 8, background: "#fff1f2", color: "#be123c", fontSize: 13 }}>
          {error}
        </div>
      )}

      {/* 2. 봇 투입 */}
      {sessionId && (
        <section style={boxStyle}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
            <h2 style={h2Style}>1. 봇 투입 (현재 제어 중: {bots.length}명)</h2>
            {bots.length > 0 && (
              <button
                onClick={() => { setBots([]); sessionStorage.removeItem("admod:bots:" + sessionId); }}
                style={{ ...btnSub, fontSize: 12, padding: "4px 8px" }}
              >
                제어 목록 비우기
              </button>
            )}
          </div>
          <div style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 10, flexWrap: "wrap" }}>
            <span style={{ fontSize: 13 }}>추가할 봇 수:</span>
            {[1, 2, 3, 4].map((n) => (
              <button
                key={n}
                onClick={() => setBotCount(n)}
                style={botCount === n ? btnPrimary : btnSub}
              >
                {n}명
              </button>
            ))}
            <button disabled={busy} onClick={() => void joinBots()} style={{ ...btnPrimary, marginLeft: "auto", background: "#111" }}>
              봇 {botCount}명 입장시키기
            </button>
          </div>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(190px, 1fr))", gap: 8 }}>
            {Array.from({ length: botCount }).map((_, idx) => (
              <div key={idx} style={{ padding: 8, border: "1px solid #e5e7eb", borderRadius: 8, display: "flex", flexDirection: "column", gap: 6 }}>
                <input
                  value={drafts[idx].nickname}
                  onChange={(e) => setDrafts((prev) => prev.map((d, i) => (i === idx ? { ...d, nickname: e.target.value } : d)))}
                  placeholder={`봇${idx + 1} 닉네임`}
                  style={{ ...inputStyle, width: "100%", boxSizing: "border-box" }}
                />
                <input
                  value={drafts[idx].allergens}
                  onChange={(e) => setDrafts((prev) => prev.map((d, i) => (i === idx ? { ...d, allergens: e.target.value } : d)))}
                  placeholder="알러지 (예: 갑각류,우유)"
                  style={{ ...inputStyle, width: "100%", boxSizing: "border-box", fontSize: 12 }}
                />
              </div>
            ))}
          </div>
        </section>
      )}

      {/* 3. 라운드 O/X 제어판 */}
      {sessionId && (
        <section style={boxStyle}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap", marginBottom: 10 }}>
            <h2 style={h2Style}>
              2. 라운드 O/X 선택 {inSwipe ? `(라운드 ${curRound})` : "(게임 시작 대기 중)"}
            </h2>
            {inSwipe && bots.length > 0 && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                <button onClick={() => applyPreset("all")} style={btnSub}>전부 O</button>
                <button onClick={() => applyPreset("none")} style={btnSub}>전부 X</button>
                <button onClick={() => applyPreset("venue")} style={btnSub}>업종 분산</button>
              </div>
            )}
          </div>

          {venueHint && (
            <div style={{ padding: "8px 10px", marginBottom: 10, borderRadius: 8, background: "#eff6ff", color: "#1d4ed8", fontSize: 13 }}>
              {venueHint}
            </div>
          )}

          {inSwipe && cards.length > 0 && bots.length > 0 ? (
            <>
              <div style={{ overflowX: "auto" }}>
                <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
                  <thead>
                    <tr style={{ borderBottom: "2px solid #e5e7eb", textAlign: "left" }}>
                      <th style={{ padding: "8px 6px" }}>음식 이름</th>
                      {bots.map((b) => (
                        <th key={b.participantId} style={{ padding: "8px 6px", textAlign: "center" }}>
                          {b.nickname}
                          {b.submittedRounds.includes(curRound) && (
                            <span style={{ display: "block", fontSize: 11, color: "#16a34a" }}>제출됨</span>
                          )}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {cards.map((c) => (
                      <tr key={c.id} style={{ borderBottom: "1px solid #f1f5f9" }}>
                        <td style={{ padding: "8px 6px" }}>
                          <strong>{c.name}</strong>
                          <span style={{ marginLeft: 6, fontSize: 12, color: "#64748b" }}>{c.category}</span>
                        </td>
                        {bots.map((b) => {
                          const state = picks[b.participantId]?.[c.id] || "none";
                          const serverUsed =
                            status?.participants.find((p) => p.participantId === b.participantId)
                              ?.superLikeUsed ?? false;
                          const segBtn = (
                            val: "none" | "like" | "super",
                            label: string,
                            activeBg: string,
                            activeColor: string,
                            disabled = false,
                          ) => {
                            const active = state === val;
                            return (
                              <button
                                type="button"
                                disabled={disabled}
                                title={disabled ? "이미 이 세션에서 슈퍼 좋아요 사용함" : undefined}
                                onClick={() => setPick(b.participantId, c.id, val)}
                                style={{
                                  width: 28,
                                  height: 28,
                                  borderRadius: 6,
                                  border: "1px solid " + (active ? activeBg : "#d1d5db"),
                                  background: active ? activeBg : "#f8fafc",
                                  color: active ? activeColor : "#64748b",
                                  opacity: disabled ? 0.35 : 1,
                                  fontWeight: 700,
                                  fontSize: 12,
                                  cursor: disabled ? "not-allowed" : "pointer",
                                  padding: 0,
                                }}
                              >
                                {label}
                              </button>
                            );
                          };
                          return (
                            <td key={b.participantId} style={{ padding: "6px 4px", textAlign: "center" }}>
                              <div style={{ display: "inline-flex", gap: 3 }}>
                                {segBtn("none", "X", "#475569", "#fff")}
                                {segBtn("like", "O", "#2563eb", "#fff")}
                                {segBtn("super", "★", "#95bbea", "#0f172a", serverUsed)}
                              </div>
                            </td>
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <div style={{ marginTop: 12, display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: 8 }}>
                <label style={{ fontSize: 13, display: "flex", alignItems: "center", gap: 6, cursor: "pointer" }}>
                  <input type="checkbox" checked={useDelay} onChange={(e) => setUseDelay(e.target.checked)} />
                  시연용 시차 적용 (봇당 0.8초)
                </label>
                <button disabled={busy} onClick={() => void submitBotSwipes()} style={{ ...btnPrimary, padding: "10px 18px" }}>
                  선택대로 봇 응답 실행
                </button>
              </div>
            </>
          ) : (
            <p style={{ fontSize: 13, color: "#64748b", margin: 0 }}>
              {bots.length === 0
                ? "먼저 위에서 봇을 1명 이상 입장시켜 주세요."
                : "메인 앱에서 방장이 '함께 시작하기'를 누르면 음식 표가 자동으로 나타납니다."}
            </p>
          )}
        </section>
      )}

      {/* 4. 종료 / 절충 제안 제어 */}
      {sessionId && status?.status === "DONE" && (
        <section style={boxStyle}>
          <h2 style={h2Style}>3. 결과 및 절충 제어</h2>
          {result && (
            <p style={{ fontSize: 13, margin: "0 0 10px" }}>
              결과: <strong>{result.matchType}</strong> — {result.reason}
            </p>
          )}
          {status.matchType === "ROUND_DECISION" ? (
            <p style={{ color: "#1d4ed8", fontSize: 13 }}>
              {status.currentRound}라운드 완료. 메인 앱에서 방장이 카드 추가, 분할 또는 현재 추천을 선택하면 동기화됩니다.
            </p>
          ) : status.searchApproved ? (
            <span style={{ fontSize: 13, color: "#16a34a", fontWeight: 600 }}>✓ 음식점 검색이 승인되었습니다.</span>
          ) : status.proposal ? (
            <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
              <span style={{ fontSize: 14 }}>
                현재 제안 메뉴: <strong>{status.proposal.name}</strong>
              </span>
              <button disabled={busy || !bots.length} onClick={() => void handleProposal("agree")} style={btnPrimary}>
                봇 전원 동의
              </button>
              <button disabled={busy || !bots.length} onClick={() => void handleProposal("other")} style={btnSub}>
                다른 제안 요청
              </button>
            </div>
          ) : (
            <p style={{ fontSize: 13, color: "#64748b", margin: 0 }}>방장의 다음 진행을 기다리는 중입니다.</p>
          )}
        </section>
      )}

      {/* 로그 */}
      {logs.length > 0 && (
        <section style={{ ...boxStyle, background: "#0f172a", color: "#e2e8f0" }}>
          <h2 style={{ ...h2Style, color: "#94a3b8" }}>실행 로그</h2>
          <pre style={{ margin: 0, fontSize: 12, whiteSpace: "pre-wrap", lineHeight: 1.5 }}>{logs.join("\n")}</pre>
        </section>
      )}
    </div>
  );
}

const boxStyle: React.CSSProperties = {
  background: "#fff",
  border: "1px solid #e5e7eb",
  borderRadius: 12,
  padding: 16,
  marginBottom: 14,
};

const h2Style: React.CSSProperties = {
  fontSize: 15,
  fontWeight: 700,
  margin: "0 0 8px",
};

const inputStyle: React.CSSProperties = {
  padding: "8px 10px",
  borderRadius: 8,
  border: "1px solid #d1d5db",
  fontSize: 14,
};

const btnPrimary: React.CSSProperties = {
  padding: "8px 14px",
  borderRadius: 8,
  border: "none",
  background: "#2563eb",
  color: "#fff",
  fontWeight: 600,
  fontSize: 13,
  cursor: "pointer",
};

const btnSub: React.CSSProperties = {
  padding: "7px 12px",
  borderRadius: 8,
  border: "1px solid #d1d5db",
  background: "#f8fafc",
  color: "#111",
  fontWeight: 600,
  fontSize: 13,
  cursor: "pointer",
};
