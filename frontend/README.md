# PICKNIC frontend

React + TypeScript + Vite. Figma의 UI 페이지에서 완성된 파란색 홈(36:8), 방 코드 초대(37:27)를 우선 적용하고, 나머지는 제공된 모바일 와이어프레임을 공통 컴포넌트로 구현했습니다.

## 실행
```sh
npm ci
cp .env.example .env.local
npm run dev
npm run build
npm run lint
```

개발 환경은 Vite의 `/api` 프록시를 사용합니다. 기본 대상은 API 명세에 있는 `https://picknic-api.madcamp-kaist.org`이며 로컬 Spring 서버 사용 시 `API_PROXY_TARGET=http://localhost:8080`으로 바꾸세요. 배포 시 `VITE_API_BASE_URL`을 설정하고 서버의 `CORS_ALLOWED_ORIGINS`에 프론트 배포 주소를 추가해야 합니다. 기본 프로덕션 URL은 API 명세와 같습니다.

지도 및 현재 위치 → 주소 검색은 선택적으로 `VITE_KAKAO_MAP_KEY`(JavaScript 키, REST 키 아님)를 설정하고 카카오 개발자 콘솔에 웹 도메인을 등록하면 활성화됩니다. 키가 없는 경우 주소/장소명을 직접 입력하고 서버의 카카오 검색 API를 통해 결과를 받을 수 있습니다. 화면의 사진은 서버가 `imageUrl`을 반환하면 표시하고, 없으면 Figma에 있던 placeholder를 유지합니다.

## 화면 및 API 매핑
| 화면 | 연결 |
|---|---|
| 홈, 그룹 생성, 방 코드/QR 초대, 코드로 참여 | POST /api/sessions, POST /api/sessions/{id}/join, GET /api/sessions/{id}; 생성 직후 방장 선입장, QR은 프론트에서 실제 링크 생성 |
| 참여자 알레르기 및 식이 제한 | POST /api/sessions/{id}/join (기존 participantId로 수정/재입장); 자유 입력은 서버 태그 일치 시 적용 |
| 방장 / 참여자 대기실 | GET /api/sessions/{id} 1.8초 폴링, POST /start; 서버가 노출하는 실제 참여자만 표시 |
| 스와이프 (개인·그룹, 1~3라운드) | GET /cards?round=N, POST /swipes (1장 단위, 서버 upsert); GET 상태 및 완료 인원; 방장 POST /next |
| 그룹 절충/합의 실패, 개인 추천 | GET /result (DONE 이후 호출). 서버 matchType과 reason을 그대로 활용 |
| 위치 / 거리, 검색 중, 결과, 후보 없음 | POST /restaurants (위치 문자열, 반경, accuracy 정렬, 선택 메뉴 키워드); 음식점 주소, 카카오 거리, 장소 URL |
| 로그인 / 회원가입 / 마이페이지 | 실제 계정 API 미구현. 명시적으로 임시 프로필과 동의 기반 로컬 추천 이력 제공. 로그인/가입/비밀번호 찾기는 미구현 안내. 비밀번호는 저장·전송하지 않음 |
| 취향 충분 → 개인 바로 추천 | 동의한 사용자에게 동일 메뉴 추천 이력이 2회 이상이면 브라우저 기록으로 임시 추천, 실제 음식점 조회는 REST API |

세션 ID와 participantId, 위치, 현재 라운드의 제출 카드 ID는 브라우저에 저장해 초대 URL 새로고침 시 재입장/진행을 복구합니다. 서로 다른 참여자는 별도의 브라우저/기기 또는 시크릿 컨텍스트를 사용하세요. 서버가 방장 권한을 정하며, 그룹 결과는 서버가 완료할 때까지 기다립니다.

## 백엔드 추가 작업 필요
- 계정 인증(가입, 로그인, 세션/토큰, 비밀번호 재설정, 로그아웃, 탈퇴) 및 실제 약관/동의, 프로필·사용자 알레르기·장기 취향/이력 저장/조회 API. 현재 userKey는 join에 선택적으로 전달할 수 있지만 장기 취향 조회는 없음.
- 개인 추천 전용 API 및 즉시 추천 판단. 임시로 1인 세션과 동의 기반 로컬 추천 기록을 이용.
- 방장 위치/반경 설정/공유 및 최종 선택 식당 공유 API: 현재 restaurants가 세션 위치를 저장하지만 status 응답에 위치/반경/음식점이 없어서 참여자 역시 결과 단계에서 위치를 입력해야 함.
- 준비 상태, 접속 해제/나가기, 남은 참여자 동기화. 현재 입장 완료/라운드 제출 완료만 구별 가능.
- 절충 메뉴에 대한 추가 전원 동의/거부, 종료한 방의 재시도 API: 현재는 기기별 선택 처리, 재시도는 새 방 생성.
- 자유 입력 식이 제한의 정규화/검증 (현재 allergens 태그의 정확 일치), 메뉴 판매 및 알레르기 보장 정보는 제공되지 않음.
- 카카오 지도 키 및 지도 로딩, 주소/좌표 변환 API. 현재 검색 서버는 주소 문자열만 지원. 카카오 거리는 도보 소요가 아닌 직선 거리임.
- 음식점 후보의 LLM 추천 사유/실제 메뉴 판매 확인/영업 상태/사진: 현재 서버의 카카오 검색·관련성 정렬 결과 활용. 없는 데이터는 미확인 표시.
- API 문서와 서버 구현 차이: 현재 SessionService는 1라운드 이후 무조건 2라운드, 확신 부족 시 최대 3라운드(15장). UI는 서버 currentRound를 따름; 5/10장 고정 종료는 가정하지 않음.

## 검증
- `npm run build`, `npm run lint`
- API 계약을 모의하는 Playwright smoke test (`tests/smoke.py`): 브라우저 두 개, 방 생성/QR/참여/알레르기, 라운드 제출 및 상태 폴링, 재접속, 거리 확대, 개인 모드, 카카오맵 링크.
  ```sh
  pip install playwright
  python -m playwright install chromium
  # npm run dev 실행 후 별도 터미널
  python tests/smoke.py
  ```
  선택 환경변수: `CHROMIUM_PATH`(설치한 실행 파일 경로), `SCREENSHOT_DIR`(존재하는 캡처 폴더).
- 배포 서버 `GET /api/health` 200. 이 작업 환경에서는 실제 세션 생성 POST가 403이어서 실서버 E2E는 별도 검증 필요.
