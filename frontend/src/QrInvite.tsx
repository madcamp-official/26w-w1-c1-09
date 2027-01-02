import { useEffect, useState } from "react";
import QRCode from "qrcode";

interface QrInviteProps {
  code: string;
  url: string;
}

export function QrInvite({ code, url }: QrInviteProps) {
  const [dataUrl, setDataUrl] = useState("");
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (!code || !url) {
      setDataUrl("");
      return;
    }
    let active = true;
    QRCode.toDataURL(url, {
      width: 480,
      margin: 1,
      errorCorrectionLevel: "M",
      color: { dark: "#111827", light: "#ffffff" },
    })
      .then((img) => {
        if (active) setDataUrl(img);
      })
      .catch(() => {
        if (active) setDataUrl("");
      });
    return () => {
      active = false;
    };
  }, [code, url]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  if (!dataUrl) return null;

  return (
    <>
      <button
        type="button"
        className="qr-card"
        onClick={() => setOpen(true)}
        aria-label="초대 QR 코드 크게 보기"
      >
        <img src={dataUrl} alt={`방 코드 ${code} 초대 QR`} className="qr-thumb" />
        <span className="qr-caption">QR 스캔으로 바로 참여 · 눌러서 확대</span>
      </button>

      {open && (
        <div
          className="qr-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="초대 QR 코드"
          onClick={() => setOpen(false)}
        >
          <div className="qr-modal" onClick={(e) => e.stopPropagation()}>
            <p className="qr-modal-title">카메라로 스캔해 참여하세요</p>
            <img src={dataUrl} alt={`방 코드 ${code} 초대 QR 확대`} className="qr-large" />
            <p className="qr-modal-code">{code}</p>
            <button type="button" className="qr-modal-close" onClick={() => setOpen(false)}>
              닫기
            </button>
          </div>
        </div>
      )}
    </>
  );
}
