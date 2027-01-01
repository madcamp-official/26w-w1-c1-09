# PICKNIC frontend

React + TypeScript + Vite. 비회원 그룹/개인 음식 추천 UX.

## 로컬 실행

```sh
npm ci
cp .env.example .env.local
npm run dev
npm run build
npm run lint
```

개발 환경은 Vite의 `/api` 프록시를 사용합니다. 로컬 Spring 서버 사용 시
`API_PROXY_TARGET=http://localhost:8080`으로 설정하세요.
프론트와 백엔드는 **함께 배포**해야 합니다. 기존 API는 새 참여자 권한 토큰을 반환하지 않으므로 기존 방은 새로 생성하세요.

## 카카오맵

- 프론트/Vercel: `VITE_API_BASE_URL=https://picknic-api.madcamp-kaist.org` 및
  `VITE_KAKAO_MAP_KEY` (같은 Kakao 앱의 JavaScript 키, REST/시크릿 키가 아님).
- Kakao Developers 앱 관리에서 **카카오맵 > 사용 설정 > 상태 ON**을 확인.
  **앱 > 플랫폼 키 > JavaScript 키 > JavaScript SDK 도메인**에
  `https://madcamp-picknic.vercel.app` 및 `http://localhost:5173`을 등록.
  실제 접속 도메인이 다른 경우 해당 도메인도 등록. Vercel 환경 변수 변경 후 새로 배포.
- SDK 요청이 401이면 Chrome Network > sdk.js > Response의 오류 메시지를 확인하고,
  JavaScript 키 종류, 활성화 상태, SDK 도메인 및 앱 쿼터 설정을 점검.
  VITE_ 변수는 브라우저에 공개되므로 REST/시크릿 키를 넣지 않음.
- 백엔드: `KAKAO_REST_API_KEY` (REST API 키) 및
  `CORS_ALLOWED_ORIGINS=https://madcamp-picknic.vercel.app,http://localhost:5173`.
- REST 키는 프론트/VITE 환경 변수에 넣지 마세요.
- 브라우저 현재 위치는 사용자 위치 권한이 필요합니다. 주소/장소 검색도 가능하며 거리 표시는 카카오 API 직선 거리입니다.
- 메뉴 판매/영업/알레르기 검증과 음식점별 LLM 추천 이유는 제공되지 않으므로 확인된 정보로 표시하지 않습니다.

## 그룹 흐름 / API

| 화면 | API |
|---|---|
| 닉네임, 알러지 입력 | POST /api/sessions, POST /api/sessions/{id}/join |
| 출발 위치, 이동 가능 거리 | POST /api/sessions/{id}/settings (방장) |
| 방 코드, 참여자 | GET /api/sessions/{id} (폴링) |
| 내보내기, 시작 | POST /kick, POST /start (방장) |
| 메뉴 스와이프, 라운드 완료 | GET /cards?round=N, POST /swipes |
| 즉시 종료 | POST /finish (방장) |
| 최종 메뉴 및 음식점 찾기 | GET /result (DONE 이후), POST /approve (방장) |
| 전원 공통 메뉴 없음 | GET 상태의 proposal, POST /agree, POST /other-proposal |
| 메뉴 더 고르기 | POST /retry (방장, 동일 방 유지) |
| 음식점 찾기, 범위 확대 | POST /restaurants (주소/좌표, 반경, 키워드) |

방 생성 후 방장이 위치와 거리를 정하고, 방 코드로 들어온 참여자는 닉네임과 알러지를 입력한 뒤 같은 대기실로 이동합니다. 새 방에는 참가자별 actionToken이 발급되어 참가자 ID와 별도로 변경 요청 권한을 검사합니다. 브라우저 localStorage에 해당 방의 참가자 정보와 제출 카드 ID를 보관합니다. 계정 로그인/회원가입/로그아웃/마이페이지는 이번 버전에서 제거합니다.

서버의 기존 기본 추천 알고리즘(1~3라운드, 라운드당 최대 5개)을 유지합니다. 전원 동의가 없을 때 안전한 미평가 후보로 추가 동의를 받고, 더 고를 때 이전 카드/비선호/알러지 조건을 유지합니다. 음식점 후보가 없으면 500m→1km→2km로 확대할 수 있습니다. 후보 범위 변경 및 다른 음식점 선택은 이 기기에서 재조회합니다.

## 검증

```sh
npm run build
npm run lint
# Vite 실행 후, 별도 터미널:
pip install playwright
python -m playwright install chromium
python tests/smoke.py
```

Smoke test는 Spring API 계약을 모의하며 브라우저 두 개에서 방 생성/참여/스와이프/완료/검색/범위 확대를 확인합니다. 실제 배포 백엔드 및 카카오 지도 호출은 환경 변수 설정 후 확인해야 합니다.
