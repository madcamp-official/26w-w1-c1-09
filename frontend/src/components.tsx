import type { ReactNode } from "react";
import { useEffect, useState } from "react";
import QRCode from "qrcode";
import logo from "./assets/36-8-img08.svg";
import whiteCap from "./assets/36-8-imgCap.svg";
import whiteWifi from "./assets/36-8-imgWifi.svg";
import whiteCell from "./assets/36-8-imgCellularConnection.svg";
import blackCap from "./assets/37-27-imgCap.svg";
import blackWifi from "./assets/37-27-imgWifi.svg";
import blackCell from "./assets/37-27-imgCellularConnection.svg";
import closeIcon from "./assets/37-27-imgGroup1.svg";
import type { MenuCard } from "./api";

export { logo, closeIcon };
export function Shell({
  brand,
  modern,
  children,
}: {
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
      className={`phone ${brand ? "brand" : ""} ${modern ? "modern-phone" : ""}`}
    >
      <div className={`status ${modern ? "modern" : ""}`} aria-hidden="true">
        <span>9:41</span>
        {modern ? (
          <div className="status-icons">
            <img
              src={brand ? whiteCell : blackCell}
              width="19.2"
              height="12"
              alt=""
            />
            <img
              src={brand ? whiteWifi : blackWifi}
              width="17.142"
              height="12"
              alt=""
            />
            <span className="battery">
              <i />
              <img src={brand ? whiteCap : blackCap} alt="" />
            </span>
          </div>
        ) : (
          <span>●●● ▮</span>
        )}
      </div>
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
export function MenuImage({
  menu,
  height,
}: {
  menu?: MenuCard | null;
  height?: number;
}) {
  return (
    <Placeholder label="× 메뉴 사진" height={height} image={menu?.imageUrl} />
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
export function QR({ url }: { url: string }) {
  const [src, setSrc] = useState("");
  useEffect(() => {
    let active = true;
    QRCode.toDataURL(url, { width: 220, margin: 2 })
      .then((x) => {
        if (active) setSrc(x);
      })
      .catch(() => {
        if (active) setSrc("");
      });
    return () => {
      active = false;
    };
  }, [url]);
  return src ? (
    <img
      className="qr"
      src={src}
      width="220"
      height="220"
      alt="그룹 초대 QR 코드"
    />
  ) : (
    <Placeholder label="QR 코드 생성 중" height={220} />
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
