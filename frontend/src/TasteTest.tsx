import { useEffect, useRef, useState } from "react";
import { api } from "./api";
import type { MenuCard, Swipe, TasteProfile } from "./api";
import { getUserKey } from "./storage";
import { Button, MenuImage, closeIcon, preloadMenuImages } from "./components";
import { TasteResult, TasteGallery } from "./TasteResult";
import { loadTasteStart, invalidateTasteStart } from "./tasteStart";
import { preloadTasteIllustration } from "./tasteCatalog";
import dislikeIcon from "./assets/dislike.svg";
import likeIcon from "./assets/like.svg";
import dislikeActive from "./assets/dislike-active.svg";
import likeActive from "./assets/like-active.svg";

export function TasteTest({ onClose }: { onClose: () => void }) {
  const [view, setView] = useState<"loading" | "swipe" | "result">("loading");
  const [galleryOpen, setGalleryOpen] = useState(false);
  const [cards, setCards] = useState<MenuCard[]>([]);
  const [index, setIndex] = useState(0);
  const [responses, setResponses] = useState<Swipe[]>([]);
  const [profile, setProfile] = useState<TasteProfile | null>(null);
  const [drag, setDrag] = useState(0);
  const [sending, setSending] = useState(false);
  const [selectedVote, setSelectedVote] = useState<boolean | null>(null);
  const [error, setError] = useState("");
  const pointer = useRef<number | null>(null);
  const lock = useRef(false);

  function applyCards(nextCards: MenuCard[]) {
    if (!nextCards.length) throw new Error("지금은 평가할 음식 카드를 불러오지 못했어요.");
    preloadMenuImages(nextCards.slice(0, 2));
    setCards(nextCards);
    setIndex(0);
    setResponses([]);
    setDrag(0);
    setSelectedVote(null);
    setView("swipe");
  }

  async function loadCards() {
    setView("loading");
    setError("");
    invalidateTasteStart();
    try {
      const data = await api.tasteCards(getUserKey());
      applyCards(data.cards);
    } catch (e) {
      setError(e instanceof Error ? e.message : "카드를 불러오지 못했어요.");
      setView("result");
    }
  }

  useEffect(() => {
    let active = true;
    void loadTasteStart(getUserKey()).then(data => {
      if (!active) return;
      setProfile(data.profile);
      if (data.profile.personalized) {
        preloadTasteIllustration(data.profile.tasteType);
        setView("result");
      } else {
        applyCards(data.cards?.cards ?? []);
      }
    }).catch(e => {
      if (!active) return;
      setError(e instanceof Error ? e.message : "취향 카드를 불러오지 못했어요.");
      setView("result");
    });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    // Warm only the current/next cards, not all 15 images at once.
    preloadMenuImages(cards.slice(index, index + 3));
  }, [cards, index]);

  async function animateVote(liked: boolean, fromButton = false) {
    if (sending || lock.current) return;
    const current = cards[index];
    if (!current) return;
    lock.current = true;
    setSending(true);
    setError("");
    setSelectedVote(liked);
    // Paint the selected blue icon first when tapping a button, then swipe.
    // Drag gestures already show the active icon, so they need no extra delay.
    if (fromButton) await new Promise((r) => window.setTimeout(r, 160));
    setDrag(liked ? 440 : -440);
    await new Promise((r) => window.setTimeout(r, 220));

    const nextResponses = [...responses.filter((r) => r.menuId !== current.id), { menuId: current.id, liked }];

    if (index + 1 < cards.length) {
      setResponses(nextResponses);
      setIndex(index + 1);
      setDrag(0);
      setSelectedVote(null);
      setSending(false);
      lock.current = false;
      return;
    }

    try {
      const saved = await api.tasteSubmit(getUserKey(), nextResponses);
      invalidateTasteStart();
      preloadTasteIllustration(saved.tasteType);
      setProfile(saved);
      setView("result");
    } catch (e) {
      setError(e instanceof Error ? e.message : "취향 저장에 실패했어요.");
    } finally {
      setDrag(0);
      setSelectedVote(null);
      setSending(false);
      lock.current = false;
    }
  }

  const backBtn = (
    <button className="plain back" onClick={onClose}>
      <img src={closeIcon} width="20" height="20" alt="닫기" />
    </button>
  );

  // Keeping the test state mounted lets a visitor browse without losing answers.
  if (galleryOpen) {
    return <TasteGallery profile={profile} onBack={() => setGalleryOpen(false)} />;
  }

  if (view === "loading") {
    return (
      <>
        {backBtn}
        <h1 className="room-title">취향 카드를 준비하고 있어요</h1>
        <p className="muted small center">잠시만 기다려 주세요.</p>
        <div className="actions"><button className="taste-gallery-link" onClick={() => setGalleryOpen(true)}>전체 취향 카드 보기</button></div>
      </>
    );
  }

  if (view === "swipe" && cards[index]) {
    const card = cards[index];
    const liked = selectedVote === true || (selectedVote === null && drag > 40);
    const disliked = selectedVote === false || (selectedVote === null && drag < -40);
    return (
      <>
        <button className="plain back taste-swipe-close" onClick={onClose} aria-label="닫기">
          <img src={closeIcon} width="20" height="20" alt="" />
        </button>
        <div className="progress" aria-label={index + 1 + "/" + cards.length}>
          {cards.map((c, i) => (
            <span
              key={c.id}
              className={
                i < index
                  ? "filled"
                  : i === index && (liked || disliked)
                    ? liked
                      ? "liking"
                      : "disliking"
                    : ""
              }
            />
          ))}
        </div>
        <div
          className={
            "card-deck taste-swipe-deck" + (Math.abs(drag) > 30 ? " revealing" : "")
          }
        >
          {[cards[index + 1], card].filter((item): item is MenuCard => !!item).map((item) => {
            const current = item.id === card.id;
            return (
              <div
                key={item.id}
                className={current
                  ? "menu-card deck-current " + (sending ? "sending" : pointer.current === null ? "settling" : "")
                  : "menu-card deck-next"}
                aria-hidden={current ? undefined : true}
                style={current ? { transform: `translateX(${drag}px) rotate(${drag / 25}deg)` } : undefined}
                onPointerDown={current ? (e) => {
                  if (sending || lock.current || !e.isPrimary || (e.target as HTMLElement).closest("button")) return;
                  pointer.current = e.clientX;
                  e.currentTarget.setPointerCapture(e.pointerId);
                } : undefined}
                onPointerMove={current ? (e) => {
                  if (pointer.current !== null && e.currentTarget.hasPointerCapture(e.pointerId)) {
                    setDrag(e.clientX - pointer.current);
                  }
                } : undefined}
                onPointerCancel={current ? () => {
                  pointer.current = null;
                  setDrag(0);
                } : undefined}
                onLostPointerCapture={current ? () => {
                  if (pointer.current !== null) {
                    pointer.current = null;
                    setDrag(0);
                  }
                } : undefined}
                onPointerUp={current ? (e) => {
                  if (pointer.current === null) return;
                  const delta = e.clientX - pointer.current;
                  pointer.current = null;
                  if (Math.abs(delta) > 60) void animateVote(delta > 0);
                  else setDrag(0);
                } : undefined}
              >
                <MenuImage menu={item} />
                <h2>{item.name}</h2>
                <div className="votes" style={current ? undefined : { visibility: "hidden" }}>
                  <button aria-label="별로예요" disabled={!current || sending} className={"vote" + (current && disliked ? " is-selected" : "")}
                    onClick={() => void animateVote(false, true)}>
                    <img src={current && disliked ? dislikeActive : dislikeIcon} alt="" />
                  </button>
                  <button aria-label="좋아요" disabled={!current || sending} className={"vote yes" + (current && liked ? " is-selected" : "")}
                    onClick={() => void animateVote(true, true)}>
                    <img src={current && liked ? likeActive : likeIcon} alt="" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
        <p className="swipe-hint">
          카드를 좌우로 밀어 평소 취향을 알려주세요
        </p>
        <button className="taste-gallery-link" disabled={sending} onClick={() => setGalleryOpen(true)}>전체 취향 카드 보기</button>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
      </>
    );
  }

  if (profile && !error) {
    return (
      <TasteResult
        profile={profile}
        onClose={onClose}
        onRetry={() => void loadCards()}
        onGallery={() => setGalleryOpen(true)}
      />
    );
  }

  return (
    <>
      {backBtn}
      <h1 className="room-title">취향 테스트</h1>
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
        <button className="taste-gallery-link" onClick={() => setGalleryOpen(true)}>전체 취향 카드 보기</button>
      </div>
    </>
  );
}
