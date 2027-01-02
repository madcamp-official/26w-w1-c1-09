# 26w-w1-c1-09

## 공통과제 I : 웹 기반 프로젝트 (2인 1팀)

**목적:** 공통 과제를 함께 수행하며 웹 개발의 전체 흐름을 빠르게 익히고 협업에 적응하기

**결과물:** 기획부터 배포까지 완료된 웹 서비스와 관련 문서 일체

---

## 팀원

| 이름 | 학교 | GitHub | 역할 |
|---|---|---|---|
| 팀원 1 |  |  |  |
| 팀원 2 |  |  |  |

---

## 기획안

- **주제:**
- **목적:**
- **핵심 기능:**
  -
  -
  -
- **예상 사용자:**
- **팀원별 역할:**


### 개발 일정

| 날짜 | 목표 |
|---|---|
| Day 1 |  |
| Day 2 |  |
| Day 3 |  |
| Day 4 |  |
| Day 5 |  |
| Day 6 |  |
| Day 7 |  |

---

## 기능 명세서

| 기능 | 설명 | 우선순위 |
|---|---|---|
|  |  | 필수 |
|  |  | 필수 |
|  |  | 선택 |
|  |  | 선택 |

---

## IA 및 화면 설계서

### 서비스 구조 (IA)

<!-- Figma 링크 또는 이미지 첨부 -->

### 페이지별 화면 설계

| 페이지 | 주요 UI 요소 | 사용자 행동 | 비고 |
|---|---|---|---|
| 메인 |  |  |  |
|  |  |  |  |
|  |  |  |  |

---

## DB 스키마

### 테이블 목록

| 테이블명 | 설명 |
| --- | --- |
| `group_session` | 모임 세션 상태, 초대코드, 위치 설정 및 최종 추천 결과 |
| `menu` | 메뉴 마스터 (카테고리, 맛, 재료, 알레르기, 검색 키워드) |
| `session_participant` | 세션 참여자 정보, 알레르기, 권한 토큰(`action_token`), 취향 키(`user_key`) |
| `session_round_card` | 세션·라운드별 배정된 메뉴 카드 목록 |
| `swipe_response` | 세션 내 참여자별 메뉴 좋아요/싫어요 응답 |
| `user_taste_swipe` | `user_key` 기반 개인 누적 취향 스와이프 이력 (`TASTE_TEST` / `SESSION`) |

### 주요 테이블 스키마

```sql
-- H2 Embedded DB (JPA 논리 FK 구조, 배열 필드는 쉼표 구분 문자열)
CREATE TABLE group_session (
  session_id VARCHAR PRIMARY KEY,
  invite_code VARCHAR UNIQUE,
  status VARCHAR NOT NULL, -- WAITING | ROUND1 | ROUND2 | ROUND3 | DONE
  current_round INT NOT NULL,
  host_participant_id VARCHAR,
  final_menu_id BIGINT,
  final_search_keyword VARCHAR,
  match_type VARCHAR, -- UNANIMOUS | VENUE_COMPROMISE | COMPROMISE | NO_MATCH
  location_query VARCHAR,
  lat DOUBLE, lng DOUBLE, radius_meters INT,
  proposal_menu_id BIGINT,
  search_approved BOOLEAN,
  created_at TIMESTAMP NOT NULL
);

CREATE TABLE menu (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  name VARCHAR NOT NULL UNIQUE,
  category VARCHAR NOT NULL,
  carb_type VARCHAR NOT NULL,
  tastes VARCHAR NOT NULL,
  ingredients VARCHAR NOT NULL,
  cooking VARCHAR NOT NULL,
  allergens VARCHAR NOT NULL,
  venue_types VARCHAR NOT NULL,
  search_keyword VARCHAR NOT NULL,
  image_url VARCHAR
);

CREATE TABLE session_participant (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id VARCHAR NOT NULL,
  participant_id VARCHAR NOT NULL,
  nickname VARCHAR NOT NULL,
  allergens VARCHAR NOT NULL,
  user_key VARCHAR,
  action_token VARCHAR,
  agreed_proposal_id BIGINT,
  joined_at TIMESTAMP NOT NULL,
  UNIQUE (session_id, participant_id)
);

CREATE TABLE session_round_card (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id VARCHAR NOT NULL,
  round INT NOT NULL,
  card_order INT NOT NULL,
  menu_id BIGINT NOT NULL,
  selection_reason VARCHAR(255),
  UNIQUE (session_id, round, card_order)
);

CREATE TABLE swipe_response (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id VARCHAR NOT NULL,
  participant_id VARCHAR NOT NULL,
  menu_id BIGINT NOT NULL,
  round INT NOT NULL,
  liked BOOLEAN NOT NULL,
  responded_at TIMESTAMP NOT NULL,
  UNIQUE (session_id, participant_id, menu_id)
);

CREATE TABLE user_taste_swipe (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_key VARCHAR(100) NOT NULL, -- INDEX
  menu_id BIGINT NOT NULL,
  liked BOOLEAN NOT NULL,
  source VARCHAR(20) NOT NULL, -- TASTE_TEST | SESSION
  created_at TIMESTAMP NOT NULL
);
```

## API 문서

> 인증 컬럼의 `참여자` / `방장`은 요청 Body에 `participantId`와 `actionToken`을 포함해 검증합니다.

| Method | Endpoint | 설명 | 요청 | 응답 | 인증 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/health` | 서버 헬스 체크 | - | `{status}` | X |
| GET | `/api/menus` | 전체 메뉴 목록 조회 | - | `Menu[]` | X |
| GET | `/api/taste/cards` | 취향 테스트 카드 15장 조회 | `?userKey` (선택) | `{count, cards}` | X |
| POST | `/api/taste/submit` | 취향 테스트 결과 제출 | `{userKey, responses}` | `TasteProfile` | X |
| GET | `/api/taste/profile` | 개인 취향 프로필 조회 | `?userKey` | `TasteProfile` | X |
| POST | `/api/sessions` | 모임 세션 생성 | - | `{sessionId, inviteCode, status}` | X |
| GET | `/api/sessions/{id}` | 세션 상태 폴링 | - | `SessionStatus` | X |
| GET | `/api/sessions/code/{code}` | 초대코드로 세션 조회 | - | `SessionStatus` | X |
| POST | `/api/sessions/{id}/join` | 세션 입장/재입장 | `{nickname, allergens, userKey?}` | `{participantId, actionToken, isHost}` | X |
| POST | `/api/sessions/{id}/settings` | 위치·반경 설정 | `{location/lat/lng, radiusMeters}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/kick` | 참여자 강퇴 | `{targetParticipantId}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/start` | 라운드 1 시작 | `{participantId, actionToken}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/next` | 다음 라운드 강제 진행 | `{participantId, actionToken}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/finish` | 투표 강제 종료 | `{participantId, actionToken}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/agree` | 제안 메뉴 동의 | `{menuId}` | `SessionStatus` | 참여자 |
| POST | `/api/sessions/{id}/other-proposal` | 다른 메뉴 제안 요청 | `{menuId}` | `SessionStatus` | 참여자 |
| POST | `/api/sessions/{id}/approve` | 음식점 검색 승인 | `{participantId, actionToken}` | `SessionStatus` | 방장 |
| POST | `/api/sessions/{id}/retry` | 투표 재시도 | `{participantId, actionToken}` | `SessionStatus` | 방장 |
| GET | `/api/sessions/{id}/cards` | 라운드 카드 조회 | `?round` (선택) | `{round, appliedAllergens, cards}` | X |
| POST | `/api/sessions/{id}/swipes` | 스와이프 일괄 제출 | `{round, responses}` | `{savedCount, currentRound, roundAdvanced}` | 참여자 |
| GET | `/api/sessions/{id}/result` | 최종 추천 결과 조회 | - | `{matchType, recommendedMenu, alternatives}` | X |
| POST | `/api/sessions/{id}/restaurants` | 주변 음식점 검색 (카카오) | `{location/lat/lng, radiusMeters?, menuName?, sort?}` | `{origin, count, restaurants}` | X |
---

## 배포 결과물

- **서비스 URL:**
- **시연 영상:** (선택)

### 실행 방법

```bash
# 환경 설정
cp .env.example .env

# 의존성 설치
npm install   # 또는 pip install -r requirements.txt 등

# 실행
npm run dev
```

### 기술 스택

| 분류 | 사용 기술 |
|---|---|
| Frontend |  |
| Backend |  |
| Database |  |
| Deployment |  |
| 기타 |  |

---

## 회고 문서

> [KPT 방법론 참고](https://velog.io/@habwa/%EB%8B%A8%EA%B8%B0-%ED%94%84%EB%A1%9C%EC%A0%9D%ED%8A%B8-%ED%9A%8C%EA%B3%A0-KPT-%EB%B0%A9%EB%B2%95%EB%A1%A0)

### Keep — 잘 된 점, 다음에도 유지할 것

-
-
-

### Problem — 아쉬웠던 점, 개선이 필요한 것

-
-
-

### Try — 다음번에 시도해볼 것

-
-
-

### 팀원별 소감

**팀원 1:**

> 

**팀원 2:**

> 

---

## 참고 자료

- [SDD(스펙 주도 개발) 이해하기](https://news.hada.io/topic?id=21338)
- [Software Design Document Best Practices](https://www.atlassian.com/work-management/project-management/design-document)
- [IA 정보구조도 작성 방법](https://brunch.co.kr/@nyonyo/7)
- [기획자 화면설계서 작성법](https://brunch.co.kr/@soup/10)
- [Figma 와이어프레임 가이드](https://www.figma.com/ko-kr/resource-library/what-is-wireframing/)
- [무료 Figma 와이어프레임 키트](https://www.figma.com/ko-kr/templates/wireframe-kits/)
- [와이어프레임 실전](https://www.elancer.co.kr/blog/view?seq=164)
- [ERD/DB 설계 총정리](https://inpa.tistory.com/entry/DB-%F0%9F%93%9A-%EB%8D%B0%EC%9D%B4%ED%84%B0-%EB%AA%A8%EB%8D%B8%EB%A7%81-%EA%B0%9C%EB%85%90-ERD-%EB%8B%A4%EC%9D%B4%EC%96%B4%EA%B7%B8%EB%9E%A8)
- [API 명세서 작성 가이드라인](https://velog.io/@sebinChu/BackEnd-API-%EB%AA%85%EC%84%B8%EC%84%9C-%EC%9E%91%EC%84%B1-%EA%B0%80%EC%9D%B4%EB%93%9C-%EB%9D%BC%EC%9D%B8)
- [좋은 README 작성하는 방법](https://velog.io/@sabo/good-readme)
- [단기 프로젝트 회고 KPT 방법론](https://velog.io/@habwa/%EB%8B%A8%EA%B8%B0-%ED%94%84%EB%A1%9C%EC%A0%9D%ED%8A%B8-%ED%9A%8C%EA%B3%A0-KPT-%EB%B0%A9%EB%B2%95%EB%A1%A0)
