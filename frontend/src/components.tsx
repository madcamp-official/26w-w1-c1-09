import type { ReactNode } from "react";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import logo from "./assets/36-8-img08.svg";
import closeIcon from "./assets/37-27-imgGroup1.svg";
import tteokbokki from "./assets/tteokbokki.png";
import pasta from "./assets/cream-pasta.png";
import omelette from "./assets/omelette.png";
import pork from "./assets/pork-belly.png";
import type { MenuCard } from "./api";

export { logo, closeIcon };
export function Shell({
  brand,
  modern,
  children,
  stage,
  sheetOpen = false,
  sheet,
}: {
  stage?: string;
  brand?: boolean;
  modern?: boolean;
  children: ReactNode;
  sheetOpen?: boolean;
  sheet?: ReactNode;
}) {
  const screenRef = useRef<HTMLElement>(null);
  const sheetRef = useRef<HTMLDivElement>(null);
  const page = stage === "group-choice" ? "home" : stage;
  const previousPage = useRef(page);
  const wasSheetOpen = useRef(false);

  // Keep the same mounted screen and animate only on actual page transitions,
  // never when a polling response or a swipe changes the current page's data.
  useLayoutEffect(() => {
    const from = previousPage.current;
    previousPage.current = page;
    const screen = screenRef.current;
    if (!screen || from === page || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const backward = page === "home" ||
      (from === "allergy" && page === "join") ||
      ((from === "distance" || from === "empty" || from === "searching") && page === "location") ||
      (from === "no-match" && page === "lobby");
    const direction = backward ? -1 : 1;
    const animations: Animation[] = [];
    const spring = { duration: 540, fill: "none" as const };
    if (page === "home") {
      // The logo is absolutely positioned inside the phone, so don't change
      // its containing block by transforming the entire home screen.
      animations.push(screen.animate([{ opacity: .35 }, { opacity: 1, offset: .5 }, { opacity: 1 }], spring));
      for (const part of screen.querySelectorAll<HTMLElement>(":scope > .brand-logo, :scope > .actions")) {
        animations.push(part.animate([
          { scale: ".9", translate: "0 16px", easing: "cubic-bezier(.16,1,.3,1)" },
          { scale: "1.025", translate: "0 -3px", offset: .68, easing: "ease-out" },
          { scale: "1", translate: "0 0" }
        ], spring));
      }
    } else {
      animations.push(screen.animate([
        { opacity: .2, transform: `translate3d(${direction * 52}px, 12px, 0) scale(.96)`, easing: "cubic-bezier(.16,1,.3,1)" },
        { opacity: 1, transform: `translate3d(${direction * -5}px, -2px, 0) scale(1.008)`, offset: .68, easing: "cubic-bezier(.25,.7,.4,1)" },
        { opacity: 1, transform: "translate3d(0, 0, 0) scale(1)" }
      ], spring));
    }
    return () => animations.forEach(animation => animation.cancel());
  }, [page]);

  useEffect(() => {
    if (sheetOpen) {
      sheetRef.current?.querySelector<HTMLElement>("button")?.focus({ preventScroll: true });
    } else if (wasSheetOpen.current && page === "home") {
      screenRef.current?.querySelector<HTMLElement>(".actions button")?.focus({ preventScroll: true });
    }
    wasSheetOpen.current = sheetOpen;
  }, [sheetOpen, page]);

  useEffect(() => {
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute("content", brand ? "#95bbea" : "#ffffff");
  }, [brand]);
  return (
    <main
      className={`phone ${brand ? "brand" : ""} ${modern ? "modern-phone" : ""} stage-${stage || ""}`}
    >
      <section ref={screenRef} className={`screen ${modern ? "modern" : ""}`} inert={sheetOpen}>
        {children}
      </section>
      {modern && <div className="indicator" aria-hidden="true" />}
      {sheet && <div ref={sheetRef} className={`sheet-layer ${sheetOpen ? "is-open" : ""}`} aria-hidden={!sheetOpen} inert={!sheetOpen}>
        {sheet}
      </div>}
    </main>
  );
}
export function Button({
  children,
  onClick,
  variant = "",
  disabled = false,
  type = "button",
}: {
  children: ReactNode;
  onClick?: () => void;
  variant?: string;
  disabled?: boolean;
  type?: "button" | "submit";
}) {
  return (
    <button
      type={type}
      className={"button " + variant}
      onClick={onClick}
      disabled={disabled}
    >
      {children}
    </button>
  );
}
export function Placeholder({
  label,
  height,
  image,
}: {
  label: string;
  height?: number;
  image?: string | null;
}) {
  const [failedImage, setFailedImage] = useState<string | null>(null);
  return (
    <div
      className="placeholder"
      style={height ? { height, flexShrink: 0 } : undefined}
    >
      {image && failedImage !== image ? (
        <img src={image} onError={() => setFailedImage(image)} alt={label} />
      ) : (
        label
      )}
    </div>
  );
}
const localMenuAssets: Record<string, string> = {
  "떡볶이": tteokbokki, "크림파스타": pasta, "오므라이스": omelette, "삼겹살구이": pork,
};
function menuImageSource(menu?: MenuCard | null): string | null | undefined {
  return localMenuAssets[menu?.name.replace(/\s/g, "") || ""] || menu?.imageUrl;
}

const warmedMenuImages = new Set<string>();
export function preloadMenuImages(cards: readonly MenuCard[]) {
  for (const card of cards) {
    const source = menuImageSource(card);
    if (!source || warmedMenuImages.has(source)) continue;
    warmedMenuImages.add(source);
    const image = new Image();
    image.decoding = "async";
    image.onerror = () => warmedMenuImages.delete(source);
    image.src = source;
  }
}

export function MenuImage({
  menu,
  height,
}: {
  menu?: MenuCard | null;
  height?: number;
}) {
  return (
    <Placeholder label={menu?.name || "메뉴 사진 준비 중"} height={height} image={menuImageSource(menu)} />
  );
}
export function Chips({
  items,
  selected,
  onToggle,
}: {
  items: string[];
  selected?: string[];
  onToggle?: (value: string) => void;
}) {
  return (
    <div className="chips">
      {items.map((item) =>
        onToggle ? (
          <button
            type="button"
            key={item}
            aria-pressed={selected?.includes(item)}
            className={"chip " + (selected?.includes(item) ? "selected" : "")}
            onClick={() => onToggle(item)}
          >
            {item}
          </button>
        ) : (
          <span className="chip" key={item}>
            {item}
          </span>
        ),
      )}
    </div>
  );
}
export async function copyText(text: string) {
  if (navigator.clipboard) {
    await navigator.clipboard.writeText(text);
    return;
  }
  const input = document.createElement("textarea");
  input.value = text;
  document.body.append(input);
  input.select();
  try {
    if (!document.execCommand("copy")) throw Error("복사할 수 없어요.");
  } finally {
    input.remove();
  }
}
