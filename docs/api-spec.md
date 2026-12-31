# 음식 매칭 서비스 Backend API 명세서 (MVP)

- **Base URL (로컬 개발):** `http://localhost:8080`
- **Content-Type:** `application/json`
- **데이터 저장소:** H2 In-Memory DB (서버 재시작 시 모든 세션·응답 초기화, 메뉴 25개 자동 시드)

> **프론트 연동 시 주의사항 (현재 MVP 제약)**
> 1. **1차/2차 카드 호출 타이밍:** 카드 목록이 아직 DB에 고정되지 않았습니다. **모든 참여자가 `/join`(알레르기 입력)을 마친 뒤** `cards?round=1`을 호출하고, **전원이 1차 스와이프를 마친 뒤** `cards?round=2`를 호출해야 모두 같은 5장을 받습니다.
> 2. **환경 변수 필수 API:** `POST /api/sessions/{sessionId}/restaurants`는 서버 실행 환경에 `KAKAO_REST_API_KEY`가 설정되어 있어야 동작합니다. 미설정 시 `503`을 반환합니다.
> 3. **필드 타입 차이:** `GET /api/menus`는 `tastes`, `ingredients`, `allergens`를 **쉼표 구분 문자열**로 반환하고, `/api/sessions/*` API들은 **문자열 배열(`string[]`)**로 반환합니다.
> 4. **에러 응답:** Spring Boot 기본 에러 형식(`timestamp`, `status`, `error`, `path`)을 반환합니다.

---

## 권장 호출 흐름

1. `POST /api/sessions` — 방 생성 (`sessionId` 8자리 발급)
2. `POST /api/sessions/{sessionId}/join` — 참여자 입장 및 알레르기 등록 (`participantId` 발급·저장)
3. `GET /api/sessions/{sessionId}` — 대기실 참여 인원·진행 상태 폴링
4. `GET /api/sessions/{sessionId}/cards?round=1` — 1차 메뉴 카드 5장 조회
5. `POST /api/sessions/{sessionId}/swipes` — 참여자별 1차 응답 5건 제출 (`round: 1`)
6. `GET /api/sessions/{sessionId}/cards?round=2` — 2차 메뉴 카드 5장 조회
7. `POST /api/sessions/{sessionId}/swipes` — 참여자별 2차 응답 5건 제출 (`round: 2`)
8. `GET /api/sessions/{sessionId}/result` — 최종 메뉴 추천 결과 조회
9. `POST /api/sessions/{sessionId}/restaurants` — 출발 위치 문자열 기준 주변 식당 검색

---

## 1. 전체 메뉴 목록 조회
`GET /api/menus`

### Response `200 OK`
```json
[
  {
    "id": 1,
    "name": "비빔밥",
    "category": "한식",
    "carbType": "밥",
    "tastes": "매운맛,감칠맛",
    "ingredients": "소고기,채소",
    "cooking": "혼합",
    "allergens": "달걀,대두",
    "imageUrl": null
  }
]