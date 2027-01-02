import { useCallback, useEffect, useRef } from "react";
import type { PointerEvent as ReactPointerEvent } from "react";
import type { TasteProfile } from "./api";
import { Button } from "./components";
import spicySoup from "./assets/taste/spicy-soup.png";
import riceSoup from "./assets/taste/rice-soup.png";
import spicyNoodles from "./assets/taste/spicy-noodles.png";
import lightNoodles from "./assets/taste/light-noodles.png";
import fried from "./assets/taste/fried.png";
import meat from "./assets/taste/meat.png";
import western from "./assets/taste/western.png";
import japanese from "./assets/taste/japanese.png";
import snack from "./assets/taste/snack.png";
import spicy from "./assets/taste/spicy.png";
import variety from "./assets/taste/variety.png";
import logo from "./assets/taste/picknic.svg";
import "./TasteResult.css";

const icons: Record<string, string> = {
  "얼큰한 국물파": spicySoup,
  "든든한 국밥파": riceSoup,
  "화끈한 면치기파": spicyNoodles,
  "깔끔한 면치기파": lightNoodles,
  "바삭한 튀김파": fried,
  "든든한 고기파": meat,
  "고소한 양식파": western,
  "담백한 일식파": japanese,
  "매콤달콤 분식파": snack,
  "화끈한 매운맛파": spicy,
  "양식 애호가": western,
  "일식 애호가": japanese,
  "분식 애호가": snack,
  "취향 탐색 중": variety,
  "다채로운 미식파": variety,
};

const clamp = (value: number, min: number, max: number) =>
  Math.max(min, Math.min(max, value));

export function TasteResult({
  profile,
  onClose,
  onRetry,
}: {
  profile: TasteProfile;
  onClose: () => void;
  onRetry: () => void;
}) {
  const surface = useRef<HTMLDivElement>(null);
  const touch = useRef<{ id: number; x: number; y: number } | null>(null);
  // The backend currently calls the last type "다채로운 미식가".
  const title = profile.tasteType === "다채로운 미식가"
    ? "다채로운 미식파"
    : profile.tasteType || "내 음식 취향";
  const icon = Object.hasOwn(icons, title) ? icons[title] : undefined;
  const summary = profile.summary?.trim() ||
    [
      profile.topTags?.length ? profile.topTags.join(", ") + " 스타일을 선호해요." : "",
      profile.dislikedTags?.length ? profile.dislikedTags.join(", ") + " 계열은 덜 찾는 편이에요." : "",
    ].filter(Boolean).join(" ");
  const lines = summary.split(/(?<=[.!?])\s+/u).filter(Boolean);

  const tilt = useCallback((x: number, y: number) => {
    const el = surface.current;
    if (!el) return;
    const nx = clamp(x, -1, 1);
    const ny = clamp(y, -1, 1);
    el.dataset.tilting = "true";
    el.style.setProperty("--taste-rx", (-ny * 9).toFixed(2) + "deg");
    el.style.setProperty("--taste-ry", (nx * 19).toFixed(2) + "deg");
    el.style.setProperty("--taste-light-x", (50 + nx * 42).toFixed(1) + "%");
    el.style.setProperty("--taste-light-y", (50 + ny * 35).toFixed(1) + "%");
    el.style.setProperty("--taste-hue-shift", (nx * 75).toFixed(1) + "deg");
    el.style.setProperty("--taste-shadow-x", (-nx * 11).toFixed(1) + "px");
    el.style.setProperty("--taste-shadow-y", (15 - ny * 6).toFixed(1) + "px");
  }, []);

  const reset = useCallback(() => {
    const el = surface.current;
    if (!el) return;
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
      const padX = 140;
      const padY = 100;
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
    <div className="taste-result">
      <h1 className="taste-result-heading">취향 테스트 카드를 받았어요</h1>
      <div
        className="taste-card-scene"
        ref={surface}
        onPointerMove={move}
        onPointerDown={(event) => {
          if (event.pointerType === "mouse" || !event.isPrimary) return;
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
            {icon && <img src={icon} alt="" draggable={false} />}
          </div>
          {lines.length > 0 && (
            <p className="taste-card-summary">
              {lines.map((line, i) => <span key={i}>{line}</span>)}
            </p>
          )}
          <img className="taste-card-logo" src={logo} alt="Picknic" draggable={false} />
        </article>
      </div>
      <div className="actions taste-result-actions">
        <Button onClick={onClose}>홈으로 돌아가기</Button>
        <Button variant="blue-outline" onClick={onRetry}>테스트 다시하기</Button>
      </div>
    </div>
  );
}
