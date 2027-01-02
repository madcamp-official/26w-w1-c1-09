import { useEffect, useRef, useState } from "react";
import { api } from "./api";
import type { MenuCard, Swipe, TasteProfile } from "./api";
import { getUserKey } from "./storage";
import { Button, MenuImage, closeIcon } from "./components";
import dislikeIcon from "./assets/dislike.svg";
import likeIcon from "./assets/like.svg";
import dislikeActive from "./assets/dislike-active.svg";
import likeActive from "./assets/like-active.svg";

export function TasteTest({ onClose }: { onClose: () => void }) {
  const [view, setView] = useState<"loading" | "swipe" | "result">("loading");
  const [cards, setCards] = useState<MenuCard[]>([]);
  const [index, setIndex] = useState(0);
  const [responses, setResponses] = useState<Swipe[]>([]);
  const [profile, setProfile] = useState<TasteProfile | null>(null);
  const [drag, setDrag] = useState(0);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const pointer = useRef<number | null>(null);
  const lock = useRef(false);

  async function loadCards() {
    setView("loading");
    setError("");
    try {
      const data = await api.tasteCards(getUserKey());
      setCards(data.cards);
      setIndex(0);
      setResponses([]);
      setDrag(0);
      setView("swipe");
    } catch (e) {
      setError(e instanceof Error ? e.message : "카드를 불러오지 못했어요.");
      setView("result");
    }
  }

  useEffect(() => {
    let active = true;
    void (async () => {
      try {
        const p = await api.tasteProfile(getUserKey());
        if (!active) return;
        if (p.personalized) {
          setProfile(p);
          setView("result");
        } else {
          await loadCards();
        }
      } catch {
        if (active) await loadCards();
      }
    })();
    return () => {
      active = false;
    };
  }, []);

  async function animateVote(liked: boolean) {
    if (sending || lock.current) return;
    const current = cards[index];
    if (!current) return;
    lock.current = true;
    setSending(true);
    setError("");
    setDrag(liked ? 440 : -440);
    await new Promise((r) => window.setTimeout(r, 200));

    const nextResponses = [...responses, { menuId: current.id, liked }];
    setResponses(nextResponses);

    if (index + 1 < cards.length) {
      setIndex(index + 1);
      setDrag(0);
      setSending(false);
      lock.current = false;
      return;
    }

    try {
      const saved = await api.tasteSubmit(getUserKey(), nextResponses);
      setProfile(saved);
      setView("result");
    } catch (e) {
      setError(e instanceof Error ? e.message : "취향 저장에 실패했어요.");
    } finally {
      setDrag(0);
      setSending(false);
      lock.current = false;
    }
  }

  const backBtn = (
    <button className="plain back" onClick={onClose}>
      <img src={closeIcon} width="20" height="20" alt="닫기" />
    </button>
  );

  if (view === "loading") {
    return (
      <>
        {backBtn}
        <h1 className="room-title">취향 카드를 준비하고 있어요</h1>
        <p className="muted small center">잠시만 기다려 주세요.</p>
      </>
    );
  }

  if (view === "swipe" && cards[index]) {
    const card = cards[index];
    return (
      <>
        {backBtn}
        <div className="progress" aria-label={index + 1 + "/" + cards.length}>
          {cards.map((c, i) => (
            <span
              key={c.id}
              className={
                i < index
                  ? "filled"
                  : i === index && drag
                    ? drag > 0
                      ? "liking"
                      : "disliking"
                    : ""
              }
            />
          ))}
        </div>
        <div
          className={
            "card-deck" + (Math.abs(drag) > 30 || sending ? " revealing" : "")
          }
        >
          {cards[index + 1] && (
            <div className="menu-card deck-next" aria-hidden="true">
              <MenuImage menu={cards[index + 1]} />
              <h2>{cards[index + 1].name}</h2>
            </div>
          )}
          <div
            className={
              "menu-card deck-current " +
              (sending ? "sending" : pointer.current === null ? "settling" : "")
            }
            style={{ transform: `translateX(${drag}px) rotate(${drag / 25}deg)` }}
            onPointerDown={(e) => {
              if (sending || (e.target as HTMLElement).closest("button")) return;
              pointer.current = e.clientX;
              e.currentTarget.setPointerCapture(e.pointerId);
            }}
            onPointerMove={(e) => {
              if (pointer.current !== null) setDrag(e.clientX - pointer.current);
            }}
            onPointerCancel={() => {
              pointer.current = null;
              setDrag(0);
            }}
            onPointerUp={(e) => {
              if (pointer.current === null) return;
              const delta = e.clientX - pointer.current;
              pointer.current = null;
              if (Math.abs(delta) > 60) void animateVote(delta > 0);
              else setDrag(0);
            }}
          >
            <MenuImage menu={card} />
            <h2>{card.name}</h2>
            <div className="votes">
              <button
                aria-label="별로예요"
                disabled={sending}
                className="vote"
                onClick={() => void animateVote(false)}
              >
                <img src={drag < -40 ? dislikeActive : dislikeIcon} alt="" />
              </button>
              <button
                aria-label="좋아요"
                disabled={sending}
                className="vote yes"
                onClick={() => void animateVote(true)}
              >
                <img src={drag > 40 ? likeActive : likeIcon} alt="" />
              </button>
            </div>
          </div>
        </div>
        <p className="swipe-hint">
          ({index + 1}/{cards.length}) 카드를 좌우로 밀어 평소 취향을 알려주세요
        </p>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
      </>
    );
  }

  return (
    <>
      {backBtn}
      <h1 className="room-title">{profile?.tasteType || "내 음식 취향"}</h1>
      {profile && (
        <>
          <p className="muted small center">{profile.summary}</p>
          <div className="summary-stack">
            <div>
              <p>선호 태그</p>
              <strong>{profile.topTags.join(", ") || "분석 중"}</strong>
            </div>
            <div>
              <p>비선호 태그</p>
              <strong>{profile.dislikedTags.join(", ") || "없음"}</strong>
            </div>
            <div>
              <p>누적 취향 데이터</p>
              <strong>
                {profile.totalSwipes}회 · {profile.badgeText}
              </strong>
            </div>
          </div>
        </>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <Button onClick={onClose}>홈으로 돌아가기</Button>
        <Button variant="blue-outline" onClick={() => void loadCards()}>
          15장 다시 테스트하기
        </Button>
      </div>
    </>
  );
}
