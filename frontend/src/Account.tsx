import { useState } from "react";
import type { Profile, HistoryItem } from "./storage";
import { Button, Chips } from "./components";

export const ALLERGENS = [
  "달걀",
  "우유",
  "밀",
  "갑각류",
  "견과류",
  "대두",
  "생선",
];
export type AccountPage =
  "login" | "signup" | "profile" | "profile-allergens" | "history";
export function Account({
  page,
  profile,
  setProfile,
  navigate,
  back,
  history,
  clearHistory,
}: {
  page: AccountPage;
  profile: Profile | null;
  setProfile: (value: Profile | null) => void;
  navigate: (page: AccountPage) => void;
  back: () => void;
  history: HistoryItem[];
  clearHistory: () => void;
}) {
  const [email, setEmail] = useState("");
  const [nickname, setNickname] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [restriction, setRestriction] = useState("");
  const [terms, setTerms] = useState(false);
  const [privacy, setPrivacy] = useState(false);
  const [remember, setRemember] = useState(false);
  const [message, setMessage] = useState("");
  const [allergens, setAllergens] = useState(profile?.allergens || []);
  const local = () => {
    setProfile({
      nickname: nickname.trim() || "나",
      email: email.trim(),
      allergens: restriction
        .split(",")
        .map((s) => s.trim())
        .filter(Boolean),
      remember,
    });
    back();
  };
  const unavailable = () =>
    setMessage(
      "아직 계정 API가 없어서 실제 로그인/회원가입은 할 수 없어요. 비회원으로 계속 이용해 주세요.",
    );
  return (
    <>
      <button
        className="plain back"
        onClick={() =>
          page === "profile-allergens" || page === "history"
            ? navigate("profile")
            : back()
        }
      >
        ‹ 뒤로
      </button>
      {page === "login" && (
        <>
          <h1>로그인</h1>
          <p className="muted">로그인하면 내 취향이 기억돼요</p>
          <form
            className="profile-form"
            onSubmit={(e) => {
              e.preventDefault();
              unavailable();
            }}
          >
            <input
              className="input"
              type="email"
              placeholder="이메일"
              aria-label="이메일"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
            <input
              className="input"
              type="password"
              placeholder="비밀번호"
              aria-label="비밀번호"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
            <Button type="submit">로그인</Button>
          </form>
          <button
            className="link muted center"
            onClick={() => setMessage("비밀번호 찾기 API가 아직 없어요.")}
          >
            비밀번호 찾기
          </button>
          <p className="notice">
            현재 계정 API 미구현 · 비회원 모드로 이용 가능
          </p>
          <div className="actions">
            <Button
              variant="secondary"
              onClick={() => {
                setMessage("");
                navigate("signup");
              }}
            >
              회원가입
            </Button>
            <button className="plain center" onClick={back}>
              비회원으로 계속하기
            </button>
          </div>
        </>
      )}
      {page === "signup" && (
        <>
          <h1>회원가입</h1>
          <form
            className="profile-form"
            onSubmit={(e) => {
              e.preventDefault();
              if (password !== confirm) {
                setMessage("비밀번호가 일치하지 않아요.");
                return;
              }
              unavailable();
            }}
          >
            <input
              className="input"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
              placeholder="이메일"
              aria-label="이메일"
            />
            <input
              className="input"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
              placeholder="비밀번호"
              aria-label="비밀번호"
            />
            <input
              className="input"
              type="password"
              value={confirm}
              onChange={(e) => setConfirm(e.target.value)}
              required
              placeholder="비밀번호 확인"
              aria-label="비밀번호 확인"
            />
            <input
              className="input"
              value={nickname}
              onChange={(e) => setNickname(e.target.value)}
              required
              placeholder="닉네임"
              aria-label="닉네임"
            />
            <input
              className="input"
              value={restriction}
              onChange={(e) => setRestriction(e.target.value)}
              placeholder="알레르기 · 식이 제한 (선택)"
              aria-label="알레르기 · 식이 제한"
            />
            <label className="check">
              <input
                type="checkbox"
                checked={terms}
                onChange={(e) => setTerms(e.target.checked)}
                required
              />{" "}
              [필수] 이용약관 동의
            </label>
            <label className="check">
              <input
                type="checkbox"
                checked={privacy}
                onChange={(e) => setPrivacy(e.target.checked)}
                required
              />{" "}
              [필수] 개인정보 수집 · 이용 동의
            </label>
            <label className="check">
              <input
                type="checkbox"
                checked={remember}
                onChange={(e) => setRemember(e.target.checked)}
              />{" "}
              [선택] 장기 취향 이력 저장 동의
            </label>
            <Button type="submit">가입하기</Button>
          </form>
          <p className="notice">
            회원가입 API와 정식 약관은 아직 없어요. 비밀번호를 전송하거나
            보관하지 않습니다. 아래 기능은 이 기기에만 저장되는 임시
            프로필입니다.
          </p>
          <div className="actions">
            <Button variant="secondary" onClick={local}>
              이 기기에서 임시 프로필 만들기
            </Button>
          </div>
        </>
      )}
      {page === "profile" && (
        <>
          <h1>마이페이지</h1>
          <p className="muted">
            {profile?.nickname || "비회원"}
            {profile?.email ? " · " + profile.email : ""} · 이 기기
          </p>
          <h3>내 정보</h3>
          <button className="row" onClick={() => navigate("profile-allergens")}>
            <span>알레르기 · 식이 제한</span>
            <span>›</span>
          </button>
          <h3>내 취향</h3>
          <button className="row" onClick={() => navigate("history")}>
            <span>이전 추천 기록</span>
            <span>›</span>
          </button>
          <button
            className="row"
            onClick={() => {
              const enabled = !profile?.remember;
              setProfile({
                ...(profile ?? { nickname: "나", email: "", allergens: [] }),
                remember: enabled,
              });
              if (!enabled) clearHistory();
            }}
          >
            <span>장기 취향 저장 동의</span>
            <span>{profile?.remember ? "ON" : "OFF"}</span>
          </button>
          <h3>계정</h3>
          <button
            className="row"
            onClick={() => {
              setProfile(null);
              back();
            }}
          >
            <span>로그아웃 (임시 프로필)</span>
            <span>›</span>
          </button>
          <button
            className="row"
            onClick={() => {
              if (
                window.confirm(
                  "이 기기의 임시 프로필과 추천 기록을 삭제할까요?",
                )
              ) {
                setProfile(null);
                clearHistory();
                back();
              }
            }}
          >
            <span>임시 프로필 삭제</span>
            <span>›</span>
          </button>
          <p className="notice">
            서버 계정이 아닌 이 브라우저의 임시 정보예요.
          </p>
        </>
      )}
      {page === "profile-allergens" && (
        <>
          <h1>알레르기 · 식이 제한</h1>
          <Chips
            items={ALLERGENS}
            selected={allergens}
            onToggle={(a) =>
              setAllergens((v) =>
                v.includes(a) ? v.filter((x) => x !== a) : [...v, a],
              )
            }
          />
          <div className="actions">
            <Button
              onClick={() => {
                setProfile({
                  ...(profile ?? {
                    nickname: "나",
                    email: "",
                    remember: false,
                  }),
                  allergens,
                });
                navigate("profile");
              }}
            >
              저장
            </Button>
          </div>
        </>
      )}
      {page === "history" && (
        <>
          <h1>이전 추천 기록</h1>
          {history.length ? (
            history.map((item, i) => (
              <div className="row" key={item.date + i}>
                <span>{item.menu.name}</span>
                <span>{new Date(item.date).toLocaleDateString("ko-KR")}</span>
              </div>
            ))
          ) : (
            <p className="muted">아직 저장된 기록이 없어요.</p>
          )}
        </>
      )}
      {message && (
        <p className="error" role="alert">
          {message}
        </p>
      )}
    </>
  );
}
