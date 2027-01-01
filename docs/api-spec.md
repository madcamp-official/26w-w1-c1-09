Picknic Backend API 명세서 (v2)
Base URL: https://picknic-api.madcamp-kaist.org

동기화 방식: WebSocket 미사용, GET /api/sessions/{sessionId}를 1.5~2초 주기로 폴링

주요 변경점:

첫 입장자 방장 자동 지정 (isHost: true), POST /start 및 POST /next 추가

라운드별 카드 5장 DB 고정 (새로고침·동시 접속 시 전원 동일 카드 보장)

1라운드 전원 만장일치 시 즉시 종료, 미달 시 다음 라운드 자동 전환 (현재 최대 2라운드/10장, 서버 설정으로 3라운드/15장 확장 가능)

취향 불일치 시 참여자별 좋아요 메뉴의 가게 유형 교집합(VENUE_COMPROMISE) 추천 및 카카오 검색어 자동 연동

시드 메뉴 40개 확충, JoinRequest에 선택 필드 userKey 추가

전체 상태 흐름 (status)
WAITING → (방장 /start) → ROUND1 → (전원 제출 또는 방장 /next) → ROUND2 → (ROUND3) → DONE

방 생성
POST /api/sessions
- sessionId가 곧 4자리 방코드입니다. (혼동 문자 0, O, 1, I 제외한 영문 대문자·숫자 4자리)
- 프론트에서 사용자가 입력한 방코드를 서버로 보낼 때는 .trim().toUpperCase()로 대문자 변환해서 전달하세요.
  
Response
{
"sessionId": "A1B2",
"status": "WAITING"
}

방 입장 / 재입장 [UPDATED]
POST /api/sessions/{sessionId}/join

첫 번째로 입장한 참여자가 자동으로 방장(isHost: true)이 됩니다.

WAITING 상태에서만 신규 입장 가능 (이미 시작된 방은 409 Conflict). 기존 participantId를 넘기면 재입장/정보 수정으로 처리됩니다.

응답의 participantId는 프론트 상태나 localStorage에 저장해 두고 이후 모든 요청에 사용하세요.

Request
{
  "participantId": null,
  "nickname": "태호",
  "allergens": ["달걀", "갑각류"],
  "actionToken": null,
  "userKey": "550e8400-e29b-41d4-a716-446655440000"
}

Response
{
"sessionId": "A1B2C3D4",
"participantId": "9f8e7d6c",
"nickname": "태호",
"allergens": ["달걀", "갑각류"],
"isHost": true,
"userKey": "optional-browser-uuid"
}

세션 상태 조회 (폴링용) [UPDATED]
GET /api/sessions/{sessionId}

로비 대기, 라운드 진행 중 완료 인원 표시, 라운드 전환 감지에 사용합니다.

Response
{
"sessionId": "A1B2C3D4",
"status": "ROUND1",
"currentRound": 1,
"hostParticipantId": "9f8e7d6c",
"participantCount": 4,
"currentRoundDoneCount": 2,
"participants": [
{
"participantId": "9f8e7d6c",
"nickname": "태호",
"allergens": [],
"isHost": true,
"round1Done": true,
"round2Done": false,
"round3Done": false
}
],
"finalMenuId": null,
"finalSearchKeyword": null,
"matchType": null
}

게임 시작 (방장 전용) [NEW]
POST /api/sessions/{sessionId}/start

호출 시 1라운드 카드 5장이 DB에 고정되고 status가 ROUND1로 바뀝니다.

Request
{
"participantId": "9f8e7d6c"
}

Response
GET /api/sessions/{sessionId}와 동일 (SessionStatusResponse)

강제 다음 단계 진행 (방장 전용) [NEW]
POST /api/sessions/{sessionId}/next

미완료 참여자가 이탈했을 때 무한 대기를 끊고 방장이 다음 라운드 또는 결과(DONE)로 넘기는 용도입니다.

Request
{
"participantId": "9f8e7d6c"
}

Response
GET /api/sessions/{sessionId}와 동일 (SessionStatusResponse)

라운드 카드 조회 [UPDATED]
GET /api/sessions/{sessionId}/cards?round={1|2|3}

round를 생략하면 현재 진행 중인 라운드(currentRound) 카드를 반환합니다.

WAITING 상태에서 호출하면 409 Conflict를 반환합니다.

Response
{
"sessionId": "A1B2C3D4",
"round": 1,
"appliedAllergens": ["달걀"],
"cards": [
{
"id": 18,
"name": "돈까스",
"category": "일식",
"carbType": "기타",
"tastes": ["짠맛", "감칠맛"],
"ingredients": ["돼지고기"],
"cooking": "튀김",
"allergens": ["밀", "달걀"],
"venueTypes": ["일식", "경양식", "종합분식"],
"searchKeyword": "돈까스",
"imageUrl": null,
"selectionReason": "일식 대표 탐색 카드"
}
]
}

스와이프 제출 [UPDATED]
POST /api/sessions/{sessionId}/swipes

5장을 한 번에 보내거나 1장씩 나눠 보내도 모두 처리됩니다 (중복 제출 시 덮어쓰기).

방 인원 전원이 현재 라운드 5장 제출을 완료하면 서버가 자동으로 다음 라운드 카드 생성 또는 DONE 전환을 수행합니다.

Request
{
"participantId": "9f8e7d6c",
"round": 1,
"responses": [
{ "menuId": 18, "liked": true },
{ "menuId": 5, "liked": false }
]
}

Response
{
"sessionId": "A1B2C3D4",
"participantId": "9f8e7d6c",
"round": 1,
"savedCount": 2,
"sessionStatus": "ROUND2",
"currentRound": 2,
"roundAdvanced": true
}

최종 매칭 결과 조회 [UPDATED]
GET /api/sessions/{sessionId}/result

matchType 구분:

UNANIMOUS: 전원 만장일치 메뉴

VENUE_COMPROMISE: 취향이 갈렸을 때 각자 좋아요한 메뉴들을 함께 파는 통합 가게 유형 추천 (예: 김밥 + 돈까스 → 종합분식)

COMPROMISE: 교집합 가게 유형이 없을 때 그룹 합의 최고점 메뉴

NO_MATCH: 제출된 응답 없음

Response
{
"sessionId": "A1B2C3D4",
"matchType": "VENUE_COMPROMISE",
"reason": "각자 선택한 메뉴(김밥, 돈까스)를 함께 즐길 수 있는 '종합분식' 식당을 추천합니다.",
"searchKeyword": "분식",
"recommendedVenueType": "종합분식",
"matchedMenuNames": ["김밥", "돈까스"],
"totalParticipants": 2,
"respondedParticipants": 2,
"appliedAllergens": [],
"recommendedMenu": { "...": "MenuCardDto" },
"alternatives": [ { "...": "MenuCardDto" } ]
}

주변 음식점 검색 [UPDATED]
POST /api/sessions/{sessionId}/restaurants

menuName을 생략하면 /result의 searchKeyword(만장일치 메뉴 또는 통합 가게 유형 키워드)로 자동 검색합니다.

Request
{
"location": "KAIST",
"radiusMeters": 1500,
"sort": "accuracy",
"menuName": null
}

기타 유틸리티

GET /api/menus: 전체 시드 메뉴 목록 조회 (40개)

GET /api/health: 서버 헬스 체크

GET /api/ping: 서버 응답 확인

## 최근 백엔드 업데이트 및 API 변경 사항

### 1. 주변 식당 검색 API (`POST /api/sessions/{sessionId}/restaurants`)
기존 출발 위치 문자열(`location`) 방식에 더해, 브라우저 Geolocation 등에서 받은 **현재 위치 좌표(`lat`, `lng`) 직접 검색**을 지원합니다.

#### Request Body
`location` 또는 `lat`/`lng` 중 하나는 반드시 포함해야 합니다. 둘 다 전달되면 좌표를 우선 사용하며, `location` 값은 응답 `origin`의 표시 라벨로 사용됩니다.

| 필드 | 타입 | 필수 여부 | 설명 |
|---|---|---|---|
| `location` | `string` | 조건부 필수 | 출발 위치 문자열 (예: `"KAIST"`, `"대전 유성구 대학로 291"`). `lat`/`lng` 미입력 시 필수 |
| `lat` | `number` | 조건부 필수 | 현재 위치 위도 (`-90.0` ~ `90.0`). `lng`와 반드시 함께 전달 |
| `lng` | `number` | 조건부 필수 | 현재 위치 경도 (`-180.0` ~ `180.0`). `lat`와 반드시 함께 전달 |
| `radiusMeters` | `number` | 선택 | 검색 반경(m). 기본값 `1000` (허용 범위: `100` ~ `20000`) |
| `menuName` | `string` | 선택 | 검색할 메뉴명. 생략 시 세션 최종 추천 메뉴(`searchKeyword` 우선) 자동 사용 |
| `sort` | `string` | 선택 | 정렬 기준. `"accuracy"`(기본값) 또는 `"distance"` |

#### Request 예시 (현재 위치 좌표 사용)
```json
{
  "lat": 36.3721,
  "lng": 127.3604,
  "radiusMeters": 1000,
  "menuName": "짬뽕",
  "sort": "distance"
}
```

#### Response (`origin` 필드 동작)
좌표(`lat`, `lng`)로 요청 시 카카오 지오코딩을 생략하고 입력 좌표를 그대로 사용합니다. `location`을 함께 보내지 않은 경우 `inputQuery`, `placeName`, `addressName`은 `"현재 위치"`로 내려옵니다.

```json
{
  "sessionId": "86NN",
  "menuName": "짬뽕",
  "radiusMeters": 1000,
  "sort": "accuracy",
  "origin": {
    "inputQuery": "현재 위치",
    "placeName": "현재 위치",
    "addressName": "현재 위치",
    "lat": 36.3721,
    "lng": 127.3604
  },
  "count": 5,
  "restaurants": [
    {
      "id": "625543528",
      "name": "웰차이 카이스트점",
      "category": "음식점 > 중식 > 중국요리",
      "address": "대전 유성구 구성동 23",
      "roadAddress": "대전 유성구 대학로 291",
      "phone": "042-350-0867",
      "distanceMeters": 398,
      "lat": 36.3738882018781,
      "lng": 127.359703756574,
      "placeUrl": "[http://place.map.kakao.com/625543528](http://place.map.kakao.com/625543528)"
    }
  ]
}
```

#### 주요 에러 응답
- `400 Bad Request`: 요청 본문 누락 / `lat`·`lng` 중 하나만 전달 / `location`과 `lat`/`lng` 모두 누락 / 위도·경도 범위 초과 / `radiusMeters` 범위(`100`~`20000`) 초과 / `sort` 값 오류
- `404 Not Found`: 존재하지 않는 `sessionId`
- `503 Service Unavailable`: 서버 `KAKAO_REST_API_KEY` 환경 변수 미설정

---

### 2. 세션 결과 조회 API (`GET /api/sessions/{sessionId}/result`)
- `recommendedMenu`와 `alternatives` 배열의 각 메뉴 카드(`MenuCardDto`)에 해당 메뉴가 추천된 사유인 `selectionReason` 필드가 포함됩니다.
- **1인 모드(응답 참여자 1명 이하) 추천 사유 문구 분기 적용:**
  - `UNANIMOUS` (좋아요 1위): `"'<메뉴명>'에 좋아요를 눌렀습니다."`
  - `COMPROMISE` (취향 기반 폴백): `"선택하신 취향을 바탕으로 가장 잘 맞는 '<메뉴명>'을(를) 추천합니다."`
  - `alternatives` (대안 후보, 최대 3개): 좋아요한 메뉴는 `"'<메뉴명>'에 좋아요를 눌렀습니다."`, 그 외는 `"선택하신 취향을 바탕으로 추천하는 차선 메뉴입니다."`

---

### 3. 서버 운영 및 DB 영속화
- **H2 파일 DB 전환:** 기존 인메모리 DB(`jdbc:h2:mem:testdb`)에서 파일 DB(`${SPRING_DATASOURCE_URL:jdbc:h2:file:./data/picknic}`)로 변경하여, 백엔드 서버 재시작 시에도 세션 및 메뉴 데이터가 초기화되지 않고 유지됩니다.
- **VM 저장 경로:** `/opt/madcamp/data/picknic.mv.db` (`ubuntu` 계정 소유)
- **로컬 개발 참고:** 로컬 실행 시 `backend/data/` 하위에 DB 파일이 생성되며, `.gitignore`에 제외 처리되어 있습니다.
- **자동 복구:** `madcamp-backend.service`에 `Restart=on-failure` (`RestartSec=5`)가 적용되어 비정상 종료 시 자동 재기동됩니다.


---1/1 22-28 추가

## 취향 프로필 API (`/api/taste`)

### 공통 규칙: `userKey` 관리
- 프론트엔드에서 최초 접속 시 UUID를 생성해 `localStorage`에 저장합니다. (예: `localStorage.getItem("tasteUserKey") ?? crypto.randomUUID()`)
- 취향 테스트(`/api/taste/*`)와 방 입장(`POST /api/sessions/{sessionId}/join`) 모두 **동일한 `userKey`**를 전달해야 취향이 누적됩니다.
- 누적 스와이프가 5회 이상이면 `personalized: true`가 되며, 이후 방 1라운드가 `이전 취향 반영 추천 3장 + 새로운 취향 탐색 카드 2장`으로 구성됩니다.

---

### 1. 취향 테스트 카드 15장 조회
`GET /api/taste/cards`

- **Query Parameters**
  - `userKey` (string, 선택): 전달 시 기존 스와이프 이력을 참고해 카드 구성

- **Response (`200 OK`)**
```json
{
  "count": 15,
  "cards": [
    {
      "...": "기존 세션 카드 조회(MenuCardDto)와 동일한 구조"
    }
  ]
}
```

---

### 2. 취향 테스트 결과 제출
`POST /api/taste/submit`

- **Request Body**
```json
{
  "userKey": "550e8400-e29b-41d4-a716-446655440000",
  "responses": [
    { "menuId": 1, "liked": true },
    { "menuId": 2, "liked": false }
  ]
}
```

- **Response (`200 OK`)**
```json
{
  "userKey": "550e8400-e29b-41d4-a716-446655440000",
  "totalSwipes": 15,
  "personalized": true,
  "tasteType": "얼큰한 국물파",
  "summary": "매운맛과 국물 요리를 즐기는 입맛이에요.",
  "topTags": ["매운맛", "국물", "면"],
  "dislikedTags": ["양식", "중식"],
  "badgeText": "얼큰한 국물파"
}
```

---

### 3. 내 취향 프로필 조회
`GET /api/taste/profile?userKey={userKey}`

- **Query Parameters**
  - `userKey` (string, **필수**)

- **Response (`200 OK`)**
  - `POST /api/taste/submit` 응답(`TasteProfileResponse`)과 동일
  - 기록이 없는 신규 `userKey`의 경우 `totalSwipes: 0`, `personalized: false`로 반환