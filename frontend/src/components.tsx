import type { ReactNode } from "react";
import { useEffect, useState } from "react";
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
  lightStatus,
}: {
  stage?: string;
  lightStatus?: boolean;
  brand?: boolean;
  modern?: boolean;
  children: ReactNode;
}) {
  useEffect(() => {
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute("content", brand ? "#95bbea" : "#ffffff");
  }, [brand]);
  return (
    <main
      className={`phone ${brand ? "brand" : ""} ${modern ? "modern-phone" : ""} stage-${stage || ""} ${lightStatus ? "light-status" : ""}`}
    >
      <section className={`screen ${modern ? "modern" : ""}`}>
        {children}
      </section>
      {modern && (
        <div className="indicator" aria-hidden="true">
          <span />
        </div>
      )}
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
export function MenuImage({
  menu,
  height,
}: {
  menu?: MenuCard | null;
  height?: number;
}) {
  return (
    <Placeholder label={menu?.name || "메뉴 사진 준비 중"} height={height} image={localMenuAssets[menu?.name.replace(/\s/g, "") || ""] || menu?.imageUrl} />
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
