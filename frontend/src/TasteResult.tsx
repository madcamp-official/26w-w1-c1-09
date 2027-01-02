import { useCallback, useEffect, useRef, useState } from "react";
import type { PointerEvent as ReactPointerEvent } from "react";
import type { TasteProfile } from "./api";
import { Button, closeIcon } from "./components";
import { tasteCatalog, tasteCardInfo, tasteCardTitle } from "./tasteCatalog";
import type { TasteCardInfo } from "./tasteCatalog";
import logo from "./assets/taste/picknic.svg";
import "./TasteResult.css";

const clamp = (value: number, min: number, max: number) =>
  Math.max(min, Math.min(max, value));

function TasteCard({ info, summary }: { info: TasteCardInfo; summary: string }) {
  const surface = useRef<HTMLDivElement>(null);
  const touch = useRef<{ id: number; x: number; y: number } | null>(null);
  const title = info.title;
  const lines = summary.split(/(?<=[.!?])\s+/u).filter(Boolean);

  const tilt = useCallback((x: number, y: number) => {
    const el = surface.current;
    if (!el || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const nx = clamp(x, -1, 1);
    const ny = clamp(y, -1, 1);
    el.dataset.tilting = "true";
    el.style.setProperty("--taste-rx", (-ny * 6).toFixed(2) + "deg");
    el.style.setProperty("--taste-ry", (nx * 12).toFixed(2) + "deg");
    el.style.setProperty("--taste-light-x", (50 + nx * 42).toFixed(1) + "%");
    el.style.setProperty("--taste-light-y", (50 + ny * 35).toFixed(1) + "%");
    el.style.setProperty("--taste-hue-shift", (nx * 42).toFixed(1) + "deg");
    el.style.setProperty("--taste-shadow-x", (-nx * 11).toFixed(1) + "px");
    el.style.setProperty("--taste-shadow-y", (15 - ny * 6).toFixed(1) + "px");
  }, []);

  const reset = useCallback(() => {
    const el = surface.current;
    if (!el || el.dataset.tilting !== "true") return;
    delete el.dataset.tilting;
    for (const name of ["rx", "ry", "light-x", "light-y", "hue-shift", "shadow-x", "shadow-y"]) {
      el.style.removeProperty("--taste-" + name);
    }
  }, []);

  // Track the mouse beyond the phone frame as well as on the card itself.
  // A larger normalization range lets the card turn gradually instead of
  // reaching its maximum tilt as soon as the mouse reaches a card edge.
  useEffect(() => {
    function hover(event: PointerEvent) {
      if (event.pointerType !== "mouse" || touch.current) return;
      const rect = surface.current?.getBoundingClientRect();
      if (!rect || !rect.width || !rect.height) return;
      const padX = 50;
      const padY = 40;
      const x = event.clientX - (rect.left + rect.width / 2);
      const y = event.clientY - (rect.top + rect.height / 2);
      if (Math.abs(x) > rect.width / 2 + padX ||
          Math.abs(y) > rect.height / 2 + padY) {
        reset();
        return;
      }
      tilt(x / (rect.width / 2 + padX * .7),
        y / (rect.height / 2 + padY * .7));
    }
    function leave(event: PointerEvent) {
      if (event.pointerType === "mouse" && event.relatedTarget === null) reset();
    }
    window.addEventListener("pointermove", hover, { passive: true });
    window.addEventListener("pointerout", leave, { passive: true });
    window.addEventListener("blur", reset);
    window.addEventListener("scroll", reset, { passive: true });
    return () => {
      window.removeEventListener("pointermove", hover);
      window.removeEventListener("pointerout", leave);
      window.removeEventListener("blur", reset);
      window.removeEventListener("scroll", reset);
    };
  }, [tilt, reset]);

  function move(event: ReactPointerEvent<HTMLDivElement>) {
    const rect = event.currentTarget.getBoundingClientRect();
    if (touch.current?.id === event.pointerId) {
      tilt((event.clientX - touch.current.x) / (rect.width * .4),
        (event.clientY - touch.current.y) / (rect.height * .65));
    }
  }

  function end(event: ReactPointerEvent<HTMLDivElement>) {
    if (touch.current?.id !== event.pointerId) return;
    touch.current = null;
    if (event.currentTarget.hasPointerCapture(event.pointerId)) {
      event.currentTarget.releasePointerCapture(event.pointerId);
    }
    reset();
  }

  return (
      <div
        className="taste-card-scene"
        ref={surface}
        onPointerMove={move}
        onPointerDown={(event) => {
          if (event.pointerType === "mouse" || !event.isPrimary || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
          reset();
          touch.current = { id: event.pointerId, x: event.clientX, y: event.clientY };
          event.currentTarget.setPointerCapture(event.pointerId);
        }}
        onPointerUp={end}
        onPointerCancel={end}
        onLostPointerCapture={end}
      >
        <article className="taste-card" aria-label={title}>
          <div className="taste-card-foil" aria-hidden="true" />
          <div className="taste-card-glare" aria-hidden="true" />
          <h2 className="taste-card-title">{title}</h2>
          <div className="taste-card-illustration">
            <img src={info.image} alt="" width="768" height="768" decoding="async" draggable={false} />
          </div>
          {lines.length > 0 && (
            <p className="taste-card-summary">
              {lines.map((line, i) => <span key={i}>{line}</span>)}
            </p>
          )}
          <img className="taste-card-logo" src={logo} alt="Picknic" draggable={false} />
        </article>
      </div>
  );
}

export function TasteResult({
  profile,
  onClose,
  onRetry,
  onGallery,
}: {
  profile: TasteProfile;
  onClose: () => void;
  onRetry: () => void;
  onGallery: () => void;
}) {
  const info = tasteCardInfo(profile.tasteType);
  const summary = profile.summary?.trim() ||
    [
      profile.topTags?.length ? profile.topTags.join(", ") + " 스타일을 선호해요." : "",
      profile.dislikedTags?.length ? profile.dislikedTags.join(", ") + " 계열은 덜 찾는 편이에요." : "",
    ].filter(Boolean).join(" ") || info.description;

  return (
    <div className="taste-result">
      <h1 className="taste-result-heading">{info.title === "취향 탐색 중" ? "내 취향을 알아보고 있어요" : "나의 취향 카드"}</h1>
      <TasteCard info={info} summary={summary} />
      <div className="actions taste-result-actions">
        <Button onClick={onClose}>홈으로 돌아가기</Button>
        <Button variant="blue-outline" onClick={onRetry}>테스트 다시하기</Button>
        <button className="taste-gallery-link" onClick={onGallery}>다른 취향 카드도 보기</button>
      </div>
    </div>
  );
}

export function TasteGallery({
  profile,
  onBack,
}: {
  profile: TasteProfile | null;
  onBack: () => void;
}) {
  const [selected, setSelected] = useState<TasteCardInfo | null>(null);
  const header = useRef<HTMLHeadingElement>(null);
  const lastOpened = useRef<string | null>(null);
  const grid = useRef<HTMLDivElement>(null);
  const myTitle = profile?.personalized ? tasteCardTitle(profile.tasteType) : null;

  useEffect(() => {
    if (selected) {
      header.current?.focus({ preventScroll: true });
      header.current?.scrollIntoView({ block: "start" });
    } else if (lastOpened.current) {
      // Restore the selected tile when returning to the gallery.
      const title = lastOpened.current;
      const tile = Array.from(grid.current?.querySelectorAll<HTMLButtonElement>("button") || [])
        .find(button => button.dataset.tasteTitle === title);
      tile?.focus({ preventScroll: true });
      tile?.scrollIntoView({ block: "nearest" });
      lastOpened.current = null;
    } else {
      header.current?.focus({ preventScroll: true });
      header.current?.scrollIntoView({ block: "start" });
    }
  }, [selected]);

  return (
    <div className="taste-gallery">
      <div className="taste-gallery-header">
        <button className="plain taste-gallery-back" aria-label={selected ? "전체 취향 카드로 돌아가기" : "이전 화면으로 돌아가기"}
          onClick={() => selected ? setSelected(null) : onBack()}>
          <span aria-hidden="true">←</span>
        </button>
        <h1 ref={header} tabIndex={-1}>{selected ? "취향 카드 자세히 보기" : "모든 취향 카드"}</h1>
        {selected ? <button className="plain taste-gallery-back" onClick={onBack} aria-label="갤러리 닫기">
          <img src={closeIcon} width="20" height="20" alt="" />
        </button> : <span aria-hidden="true" />}
      </div>
      {selected ? (
        <div className="taste-gallery-detail">
          <TasteCard info={selected} summary={selected.description} />
          {selected.title === myTitle && <p className="taste-gallery-my-label">내 취향 카드</p>}
          <Button variant="blue-outline" onClick={() => setSelected(null)}>전체 카드 보기</Button>
        </div>
      ) : (
        <>
          <p className="taste-gallery-intro">카드를 선택해 각 취향의 특징을 확인해 보세요.</p>
          <div className="taste-gallery-grid" ref={grid}>
            {tasteCatalog.map(info => (
              <button type="button" className={"taste-gallery-tile" + (info.title === myTitle ? " is-mine" : "")}
                data-taste-title={info.title} key={info.title}
                onClick={() => { lastOpened.current = info.title; setSelected(info); }}>
                {info.title === myTitle && <span className="taste-gallery-tag">내 취향</span>}
                <img src={info.image} alt="" width="768" height="768" loading="lazy" decoding="async" draggable={false} />
                <strong>{info.title}</strong>
              </button>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
