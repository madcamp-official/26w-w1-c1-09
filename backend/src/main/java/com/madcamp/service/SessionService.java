package com.madcamp.service;

import com.madcamp.dto.SessionDtos.CardsResponse;
import com.madcamp.dto.SessionDtos.SettingsRequest;
import com.madcamp.dto.SessionDtos.KickRequest;
import com.madcamp.dto.SessionDtos.ProposalRequest;
import com.madcamp.dto.SessionDtos.HostActionRequest;
import com.madcamp.dto.SessionDtos.DecisionRequest;
import com.madcamp.dto.SessionDtos.RoundDecision;
import com.madcamp.dto.SessionDtos.JoinRequest;
import com.madcamp.dto.SessionDtos.JoinResponse;
import com.madcamp.dto.SessionDtos.MenuCardDto;
import com.madcamp.dto.SessionDtos.ParticipantSummary;
import com.madcamp.dto.SessionDtos.ResultResponse;
import com.madcamp.dto.SessionDtos.SessionCreateResponse;
import com.madcamp.dto.SessionDtos.SessionStatusResponse;
import com.madcamp.dto.SessionDtos.SwipeBatchRequest;
import com.madcamp.dto.SessionDtos.SwipeBatchResponse;
import com.madcamp.dto.SessionDtos.SwipeItem;
import com.madcamp.entity.GroupSession;
import com.madcamp.entity.GroupSession.Status;
import com.madcamp.entity.Menu;
import com.madcamp.entity.SessionParticipant;
import com.madcamp.entity.SessionRoundCard;
import com.madcamp.entity.SwipeResponse;
import com.madcamp.repository.GroupSessionRepository;
import com.madcamp.repository.MenuRepository;
import com.madcamp.repository.SessionParticipantRepository;
import com.madcamp.repository.SessionRoundCardRepository;
import com.madcamp.repository.SwipeResponseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import com.madcamp.dto.RestaurantDtos.ResolvedLocation;
import com.madcamp.dto.RestaurantDtos.GroupSplitPlan;
import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchRequest;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchResponse;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SessionService {

    private static final int CARDS_PER_ROUND = 5;
    private static final int MAX_ROUNDS = 3;
    private static final List<String> CATEGORIES = List.of("한식", "중식", "일식", "양식", "분식");

    // 구체적인 식당 유형일수록 우선순위 높음 (교집합 선택 시)
    private static final List<String> VENUE_SPECIFICITY_ORDER = List.of(
            "치킨전문점", "닭강정", "감자탕", "갈비찜", "닭발", "횟집", "훠궈",
            "분식", "종합분식", "마라", "국밥", "족발보쌈", "냉면", "고기집",
            "덮밥", "이탈리안", "피자", "패스트푸드", "브런치", "경양식", "백반",
            "일식", "중식", "양식", "한식"
    );

    // 식당 유형 -> 카카오 로컬 검색에서 안정적으로 결과가 나오는 키워드
    private static final Map<String, String> VENUE_SEARCH_KEYWORDS = Map.ofEntries(
            Map.entry("치킨전문점", "치킨"),
            Map.entry("닭강정", "닭강정"),
            Map.entry("감자탕", "감자탕"),
            Map.entry("갈비찜", "갈비찜"),
            Map.entry("닭발", "닭발"),
            Map.entry("횟집", "횟집"),
            Map.entry("훠궈", "훠궈"),
            Map.entry("분식", "분식"),
            Map.entry("종합분식", "분식"),
            Map.entry("마라", "마라탕"),
            Map.entry("국밥", "국밥"),
            Map.entry("족발보쌈", "보쌈"),
            Map.entry("냉면", "냉면"),
            Map.entry("고기집", "고기집"),
            Map.entry("덮밥", "덮밥"),
            Map.entry("이탈리안", "파스타"),
            Map.entry("피자", "피자"),
            Map.entry("패스트푸드", "버거"),
            Map.entry("브런치", "브런치"),
            Map.entry("경양식", "돈까스"),
            Map.entry("백반", "백반"),
            Map.entry("일식", "일식"),
            Map.entry("중식", "중국집"),
            Map.entry("양식", "양식"),
            Map.entry("한식", "한식")
    );

    private final GroupSessionRepository groupSessionRepository;
    private final SessionParticipantRepository participantRepository;
    private final MenuRepository menuRepository;
    private final SwipeResponseRepository swipeResponseRepository;
    private final SessionRoundCardRepository roundCardRepository;
    private final TasteService tasteService;
    private final KakaoMapService kakaoMapService;
    private static final int GROUP_RESULT_LIMIT = 15;
    private static final long GROUP_SEARCH_TTL_MS = 120_000L;
    private final Map<GroupSearchKey, GroupSearchEntry> groupSearchCache = new ConcurrentHashMap<>();

    private static final String ROOM_CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int ROOM_CODE_LENGTH = 4;

    @Transactional
    public SessionCreateResponse createSession() {
        String sessionId = UUID.randomUUID().toString();
        String inviteCode = generateUniqueRoomCode();
        GroupSession session = new GroupSession(sessionId, inviteCode);
        groupSessionRepository.save(session);
        return new SessionCreateResponse(
                session.getSessionId(),
                session.getInviteCode(),
                session.getStatus().name()
        );
    }

    private String generateUniqueRoomCode() {
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 100; attempt++) {
            StringBuilder sb = new StringBuilder(ROOM_CODE_LENGTH);
            for (int i = 0; i < ROOM_CODE_LENGTH; i++) {
                sb.append(ROOM_CODE_CHARS.charAt(random.nextInt(ROOM_CODE_CHARS.length())));
            }
            String candidate = sb.toString();
            if (!groupSessionRepository.existsByInviteCode(candidate)) {
                return candidate;
            }
        }
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "방 코드 생성에 실패했습니다.");
    }

    @Transactional
    public JoinResponse joinSession(String sessionId, JoinRequest request) {
        GroupSession session = lockSession(sessionId);
        if (request == null || request.nickname() == null || request.nickname().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nickname은 필수입니다.");
        }

        String nickname = request.nickname().trim();
        String allergensCsv = joinCsv(request.allergens());
        String participantId = (request.participantId() == null || request.participantId().isBlank())
                ? UUID.randomUUID().toString().substring(0, 8)
                : request.participantId().trim();

        Optional<SessionParticipant> existing =
                participantRepository.findBySessionIdAndParticipantId(sessionId, participantId);

        SessionParticipant saved;
        if (existing.isPresent()) {
            if (session.getStatus() != Status.WAITING) throw new ResponseStatusException(HttpStatus.CONFLICT, "게임이 시작되어 정보를 수정할 수 없습니다.");
            saved = existing.get();
            validateParticipant(sessionId, participantId, request.actionToken());
            saved.updateInfo(nickname, allergensCsv, request.userKey());
            participantRepository.save(saved);
        } else {
            if (request.participantId() != null && !request.participantId().isBlank()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "참여자 정보가 만료되었습니다.");
            if (session.getStatus() != Status.WAITING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 시작된 세션에는 새로 입장할 수 없습니다.");
            }
            saved = participantRepository.save(
                    new SessionParticipant(sessionId, participantId, nickname, allergensCsv, request.userKey())
            );
            session.assignHostIfAbsent(participantId);
            groupSessionRepository.save(session);
        }

        boolean isHost = participantId.equals(session.getHostParticipantId());
        return new JoinResponse(
                sessionId,
                saved.getParticipantId(),
                saved.getNickname(),
                splitCsv(saved.getAllergens()),
                isHost,
                saved.getUserKey(), saved.getActionToken()
        );
    }

    @Transactional(readOnly = true)
    public SessionStatusResponse getSessionStatus(String sessionId) {
        GroupSession session = findSessionOrThrow(sessionId);
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse startSession(String sessionId, HostActionRequest request) {
        GroupSession session = lockSession(sessionId);
        if (session.getStatus() != Status.WAITING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 시작되었거나 종료된 세션입니다.");
        }

        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        if (participants.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "최소 1명 이상 입장해야 시작할 수 있습니다.");
        }
        validateHost(session, request);

        if (generateAndSaveRoundCards(sessionId, 1) == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "알레르기 조건에 맞는 메뉴가 없습니다.");
        session.startRound(1);
        groupSessionRepository.save(session);

        return buildStatusResponse(session);
    }
    
    @Transactional(readOnly = true)
    public SessionStatusResponse getSessionByInviteCode(String inviteCode) {
        String normalized = (inviteCode == null) ? "" : inviteCode.trim().toUpperCase();
        GroupSession session = groupSessionRepository.findByInviteCode(normalized)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "종료되었거나 존재하지 않는 방 코드입니다."));
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse forceNextRound(String sessionId, HostActionRequest request) {
        GroupSession session = lockSession(sessionId);
        if (session.getStatus() == Status.WAITING || session.getStatus() == Status.DONE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "진행 중인 라운드에서만 다음 단계로 넘길 수 있습니다.");
        }
        validateHost(session, request);

        advanceAfterRound(session);
        return buildStatusResponse(session);
    }

    @Transactional(readOnly = true)
    public CardsResponse getCards(String sessionId, Integer requestedRound) {
        GroupSession session = findSessionOrThrow(sessionId);
        int targetRound = (requestedRound == null || requestedRound <= 0)
                ? Math.max(1, session.getCurrentRound())
                : requestedRound;

        if (session.getStatus() == Status.WAITING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "방장이 아직 게임을 시작하지 않았습니다.");
        }

        List<SessionRoundCard> roundCards =
                roundCardRepository.findBySessionIdAndRoundOrderByCardOrderAsc(sessionId, targetRound);
        if (roundCards.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, targetRound + "라운드 카드가 아직 생성되지 않았습니다.");
        }

        Map<Long, Menu> menuMap = menuRepository.findAllById(
                roundCards.stream().map(SessionRoundCard::getMenuId).toList()
        ).stream().collect(Collectors.toMap(Menu::getId, m -> m));

        List<MenuCardDto> cards = roundCards.stream()
                .map(rc -> {
                    Menu menu = menuMap.get(rc.getMenuId());
                    return menu == null ? null : toDto(menu, rc.getSelectionReason());
                })
                .filter(dto -> dto != null)
                .toList();

        return new CardsResponse(
                sessionId,
                targetRound,
                new ArrayList<>(collectGroupAllergens(sessionId)),
                cards
        );
    }

    @Transactional
    public SwipeBatchResponse submitSwipes(String sessionId, SwipeBatchRequest request) {
        GroupSession session = lockSession(sessionId);
        if (session.getStatus() == Status.WAITING || session.getStatus() == Status.DONE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "현재 스와이프를 제출할 수 있는 상태가 아닙니다.");
        }
        if (request == null || request.participantId() == null || request.participantId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "participantId는 필수입니다.");
        }
        if (request.responses() == null || request.responses().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "최소 1개 이상의 응답이 필요합니다.");
        }

        String participantId = request.participantId().trim();
        validateParticipant(sessionId, participantId, request.actionToken());

        int round = (request.round() <= 0) ? session.getCurrentRound() : request.round();
        if (round != session.getCurrentRound()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "현재 진행 중인 라운드(" + session.getCurrentRound() + ")와 일치하지 않습니다."
            );
        }

        List<SessionRoundCard> currentCards =
                roundCardRepository.findBySessionIdAndRoundOrderByCardOrderAsc(sessionId, round);
        Set<Long> validMenuIds = currentCards.stream()
                .map(SessionRoundCard::getMenuId)
                .collect(Collectors.toSet());

        Map<Long, SwipeResponse> existingByMenu = swipeResponseRepository
                .findBySessionIdAndParticipantId(sessionId, participantId)
                .stream()
                .collect(Collectors.toMap(SwipeResponse::getMenuId, r -> r, (a, b) -> b));

        Long existingSuperMenuId = existingByMenu.values().stream()
                .filter(SwipeResponse::isSuperLiked)
                .map(SwipeResponse::getMenuId)
                .findFirst()
                .orElse(null);

        int savedCount = 0;
        for (SwipeItem item : request.responses()) {
            if (item == null || item.menuId() == null || !validMenuIds.contains(item.menuId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "현재 라운드 카드에 없는 menuId입니다: " + (item == null ? null : item.menuId()));
            }
            boolean superLiked = item.isSuperLiked();
            boolean liked = item.liked() || superLiked;
            if (superLiked) {
                if (existingSuperMenuId != null && !existingSuperMenuId.equals(item.menuId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "슈퍼 좋아요는 세션당 1번만 사용할 수 있어요.");
                }
                existingSuperMenuId = item.menuId();
            }
            SwipeResponse existing = existingByMenu.get(item.menuId());
            if (existing != null) {
                existing.updateLiked(round, liked, superLiked);
                swipeResponseRepository.save(existing);
            } else {
                SwipeResponse created = new SwipeResponse(sessionId, participantId, item.menuId(), round, liked, superLiked);
                swipeResponseRepository.save(created);
                existingByMenu.put(item.menuId(), created);
            }
            savedCount++;
        }

        participantRepository.findBySessionIdAndParticipantId(sessionId, participantId)
                .ifPresent(p -> tasteService.recordSessionSwipes(p.getUserKey(), request.responses()));

        boolean roundAdvanced = false;
        // Explicit solo-mode request; never end a multi-person round on one member's star.
        if (Boolean.TRUE.equals(request.finishOnSuperLike())
                && request.responses().stream().anyMatch(SwipeItem::isSuperLiked)
                && participantId.equals(session.getHostParticipantId())
                && participantRepository.findBySessionId(sessionId).size() == 1) {
            finalizeSession(session, evaluateSession(sessionId));
            roundAdvanced = true;
        } else if (isAllParticipantsDoneForRound(sessionId, round, currentCards.size())) {
            advanceAfterRound(session);
            roundAdvanced = true;
        }

        return new SwipeBatchResponse(
                sessionId,
                participantId,
                round,
                savedCount,
                session.getStatus().name(),
                session.getCurrentRound(),
                roundAdvanced
        );
    }

    @Transactional(readOnly = true)
    public ResultResponse getResult(String sessionId) {
        GroupSession session = findSessionOrThrow(sessionId);
        if (session.getStatus() != Status.DONE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "아직 종료되지 않은 세션입니다.");
        }

        EvaluationOutcome outcome = evaluateSession(sessionId);
        if (Boolean.TRUE.equals(session.getSearchApproved()) && session.getProposalMenuId() != null) {
            Menu selected = menuRepository.findById(session.getProposalMenuId()).orElseThrow();
            return new ResultResponse(sessionId, "COMPROMISE", "모든 참여자가 절충 메뉴에 동의했습니다.",
                    selected.getSearchKeyword(), firstVenueType(selected), List.of(selected.getName()),
                    outcome.totalParticipants, outcome.respondedParticipants, new ArrayList<>(collectGroupAllergens(sessionId)),
                    toDto(selected, "전원 동의"), List.of());
        }
        MenuCardDto recommendedDto = (outcome.recommendedMenu == null)
                ? null
                : toDto(outcome.recommendedMenu, outcome.reason);
        List<MenuCardDto> alternatives = outcome.alternatives.stream()
                .map(c -> toDto(c.menu, c.reason))
                .toList();

        boolean savedChoice = isGroupVenueMatch(session.getMatchType()) || isRoundDecision(session);
        String effectiveMatchType = savedChoice ? session.getMatchType() : outcome.matchType;
        String effectiveReason = savedChoice && session.getRecommendationReason() != null
                ? session.getRecommendationReason()
                : outcome.reason;
        String effectiveKeyword = savedChoice && session.getFinalSearchKeyword() != null
                ? session.getFinalSearchKeyword() : outcome.searchKeyword;
        String effectiveVenue = savedChoice && session.getRecommendedVenueType() != null
                ? session.getRecommendedVenueType() : outcome.recommendedVenueType;
        return new ResultResponse(
                sessionId,
                effectiveMatchType,
                effectiveReason,
                effectiveKeyword,
                effectiveVenue,
                outcome.matchedMenuNames,
                outcome.totalParticipants,
                outcome.respondedParticipants,
                new ArrayList<>(collectGroupAllergens(sessionId)),
                recommendedDto,
                alternatives,
                isRoundDecision(session) ? buildRoundDecision(session) : null
        );
    }

    private boolean isRoundDecision(GroupSession session) {
        return session.getStatus() == Status.DONE && RoundDecisionPolicy.MATCH_TYPE.equals(session.getMatchType());
    }

    private RoundDecision buildRoundDecision(GroupSession session) {
        int nextCount = session.getCurrentRound() < RoundDecisionPolicy.MAX_GROUP_ROUNDS
                ? Math.min(CARDS_PER_ROUND, availableMenuCandidates(session.getSessionId()).size()) : 0;
        String venue = session.getRecommendedVenueType();
        return new RoundDecision(session.getCurrentRound(), RoundDecisionPolicy.MAX_GROUP_ROUNDS,
                nextCount, RoundDecisionPolicy.canContinue(session.getCurrentRound(), nextCount),
                "그룹 분할 추천".equals(venue), "전문식당".equals(venue) || "종합식당".equals(venue));
    }

    // ==================== 라운드 전환 & 카드 고정 ====================

    private void advanceAfterRound(GroupSession session) {
        String sessionId = session.getSessionId();
        int finishedRound = session.getCurrentRound();
        EvaluationOutcome outcome = evaluateSession(sessionId);

        if (outcome.totalParticipants < 2) {
            // 개인 모드의 기존 종료 조건은 유지한다.
            if (finishedRound >= MAX_ROUNDS || (finishedRound >= 2 && outcome.canFinishEarly)
                    || generateAndSaveRoundCards(sessionId, finishedRound + 1) == 0) {
                finalizeSession(session, outcome);
                return;
            }
            session.startRound(finishedRound + 1);
            groupSessionRepository.save(session);
            return;
        }

        boolean checkpoint = RoundDecisionPolicy.checkpoint(finishedRound);
        GroupRoundOptions options = inspectGroupOptions(session, outcome, checkpoint);
        if (RoundDecisionPolicy.automaticFinish(options.specialist != null, "UNANIMOUS".equals(outcome.matchType))) {
            finalizeSession(session, options.specialist != null ? options.specialist : outcome);
            return;
        }

        // 첫 라운드는 합의가 없으면 다음 5장으로 진행. 2라운드부터 방장에게 선택권을 준다.
        if (!checkpoint && generateAndSaveRoundCards(sessionId, finishedRound + 1) > 0) {
            session.startRound(finishedRound + 1);
            groupSessionRepository.save(session);
            return;
        }
        if (!checkpoint) options = inspectGroupOptions(session, outcome, true);
        pauseForRoundDecision(session, outcome, options);
    }

    private void finalizeSession(GroupSession session) {
        EvaluationOutcome outcome = evaluateSession(session.getSessionId());
        if (outcome.totalParticipants < 2) {
            finalizeSession(session, outcome);
            return;
        }
        GroupRoundOptions options = inspectGroupOptions(session, outcome, true);
        if (RoundDecisionPolicy.automaticFinish(options.specialist != null, "UNANIMOUS".equals(outcome.matchType))) {
            finalizeSession(session, options.specialist != null ? options.specialist : outcome);
        } else {
            // 방장이 일찍 종료한 경우에도 분할이 강제로 결정되지는 않는다.
            pauseForRoundDecision(session, outcome, options);
        }
    }

    private record GroupRoundOptions(EvaluationOutcome specialist, EvaluationOutcome together,
                                     EvaluationOutcome split, int singleCoverage,
                                     int splitCoverage, int splitGroups) {
        static GroupRoundOptions empty() {
            return new GroupRoundOptions(null, null, null, 0, 0, 0);
        }
    }

    private GroupRoundOptions inspectGroupOptions(GroupSession session, EvaluationOutcome outcome, boolean expanded) {
        if (outcome.totalParticipants < 2 || !kakaoMapService.isApiConfigured()) return GroupRoundOptions.empty();
        GroupLikeContext ctx = buildGroupLikeContext(session.getSessionId(), expanded ? 5 : 3, expanded);
        int unanimousSuperLikes = -1;
        boolean unanimous = "UNANIMOUS".equals(outcome.matchType);
        if (unanimous && outcome.recommendedMenu != null) {
            unanimousSuperLikes = (int) ctx.superLikesByParticipant().values().stream()
                    .filter(name -> name.equals(outcome.recommendedMenu.getName()))
                    .count();
            if (unanimousSuperLikes == ctx.superLikesByParticipant().size()) return GroupRoundOptions.empty();
        }

        // 중간 라운드는 전원 만족 식당만 찾고, 결정 시점에서는 기존 후보를 활용해 분할도 분석한다.
        List<RestaurantItem> ranked = findRealGroupRestaurants(session, ctx, expanded);
        EvaluationOutcome specialist = GroupRestaurantRanking.bestForRound(ranked, outcome.totalParticipants,
                        false, unanimousSuperLikes)
                .map(best -> upgradeOutcomeToRealVenueMatch(outcome, best)).orElse(null);
        EvaluationOutcome together = GroupRestaurantRanking.bestForRound(ranked, outcome.totalParticipants,
                        true, unanimousSuperLikes)
                .map(best -> upgradeOutcomeToRealVenueMatch(outcome, best)).orElse(null);
        int singleCoverage = ranked.stream().mapToInt(RestaurantItem::coveredCount).max().orElse(0);
        Optional<GroupSplitPlan> split = expanded && !unanimous && together == null
                ? splitPlan(ranked, ctx) : Optional.empty();
        return new GroupRoundOptions(specialist, together,
                split.filter(plan -> plan.unassignedParticipants().isEmpty())
                        .map(plan -> upgradeOutcomeToSplit(outcome, plan)).orElse(null),
                singleCoverage, split.map(GroupSplitPlan::coveredCount).orElse(0),
                split.map(plan -> plan.groups().size()).orElse(0));
    }

    private void pauseForRoundDecision(GroupSession session, EvaluationOutcome outcome, GroupRoundOptions options) {
        String venueType = "절충 메뉴";
        String reason = options.singleCoverage > 0
                ? "현재 확인된 한 식당에서 최대 " + options.singleCoverage + "/" + outcome.totalParticipants + "명의 메뉴를 확인했습니다."
                : "현재 후보에서는 전원 만족 식당을 확인하지 못했습니다.";
        if (options.together != null) {
            venueType = options.together.recommendedVenueType;
            reason = options.together.reason;
        } else if (options.split != null) {
            venueType = "그룹 분할 추천";
            reason = options.split.reason;
        } else if (options.splitGroups > 1) {
            reason += " " + options.splitGroups + "곳으로 나누면 " + options.splitCoverage + "/"
                    + outcome.totalParticipants + "명의 메뉴를 확인할 수 있으나 미배정 인원이 있습니다.";
        }
        Long menuId = outcome.recommendedMenu == null ? null : outcome.recommendedMenu.getId();
        session.pauseForDecision(menuId, outcome.searchKeyword, venueType, reason);
        groupSessionRepository.save(session);
    }

    private void finalizeSession(GroupSession session, EvaluationOutcome outcome) {
        Long finalMenuId = (outcome.recommendedMenu == null) ? null : outcome.recommendedMenu.getId();
        session.complete(
                finalMenuId,
                outcome.searchKeyword,
                outcome.matchType,
                outcome.recommendedVenueType,
                outcome.reason
        );
        boolean skipProposal = "UNANIMOUS".equals(outcome.matchType) || isGroupVenueMatch(outcome.matchType);
        session.propose(skipProposal ? null : nextProposal(session));
        if (isGroupVenueMatch(outcome.matchType)) {
            session.approveSearch();
        }
        groupSessionRepository.save(session);
    }

    public RestaurantSearchResponse searchRestaurantsForSession(String sessionId, RestaurantSearchRequest request) {
        GroupSession session = findSessionOrThrow(sessionId);
        ResultResponse result = getResult(sessionId);
        if (isRoundDecision(session)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "방장의 라운드 결정을 기다리고 있습니다.");
        }

        boolean explicitGroupSearch = request != null && Boolean.TRUE.equals(request.groupSearch())
                && result.totalParticipants() >= 2
                && !"UNANIMOUS".equals(result.matchType())
                && !(Boolean.TRUE.equals(session.getSearchApproved()) && session.getProposalMenuId() != null);
        if (isGroupVenueMatch(result.matchType()) || explicitGroupSearch) {
            ResolvedLocation origin = resolveOriginForSearch(session, request);
            int radius = (request != null && request.radiusMeters() != null)
                    ? request.radiusMeters()
                    : (session.getRadiusMeters() != null ? session.getRadiusMeters() : 1000);
            String sort = (request != null && request.sort() != null && !request.sort().isBlank())
                    ? request.sort().trim().toLowerCase(java.util.Locale.ROOT)
                    : "accuracy";

            GroupLikeContext ctx = buildGroupLikeContext(sessionId, 5, true);
            if (origin != null && ctx.likesByParticipant().size() >= 2) {
                if (!Double.isFinite(origin.lat()) || !Double.isFinite(origin.lng())
                        || Math.abs(origin.lat()) > 90 || Math.abs(origin.lng()) > 180
                        || radius < 100 || radius > 20000
                        || (!"accuracy".equals(sort) && !"distance".equals(sort))) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색 위치, 거리 또는 정렬 조건이 올바르지 않습니다.");
                }
                List<RestaurantItem> ranked = searchGroupCandidates(sessionId, origin, radius, sort, ctx);
                if (!ranked.isEmpty()) {
                    List<RestaurantItem> groupRestaurants = ranked.stream().limit(GROUP_RESULT_LIMIT).toList();
                    List<String> actualMenus = groupRestaurants.get(0).matchedMenus();
                    String label = actualMenus.isEmpty()
                            ? "그룹 맞춤 식당"
                            : String.join(" · ", actualMenus);
                    return new RestaurantSearchResponse(sessionId, label, radius, sort, origin,
                            groupRestaurants.size(), groupRestaurants, splitPlan(ranked, ctx).orElse(null));
                }
                if (explicitGroupSearch || "GROUP_SPLIT".equals(result.matchType())) {
                    return new RestaurantSearchResponse(sessionId, "그룹 맞춤 식당", radius, sort, origin, 0, List.of());
                }
            }
        }
        RestaurantSearchResponse primary = kakaoMapService.searchRestaurants(sessionId, request, result);
        if (result.totalParticipants() == 1 && !hasVerifiedRestaurant(primary)) {
            RestaurantSearchResponse fallback = findVerifiedSoloFallback(sessionId, request, result, primary);
            if (fallback != null) {
                return fallback;
            }
        }
        return primary;
    }

    private boolean hasVerifiedRestaurant(RestaurantSearchResponse response) {
        return response != null
                && response.restaurants() != null
                && response.restaurants().stream().anyMatch(RestaurantItem::menuVerified);
    }

    private RestaurantSearchResponse findVerifiedSoloFallback(
            String sessionId,
            RestaurantSearchRequest request,
            ResultResponse result,
            RestaurantSearchResponse primary
    ) {
        String triedName = primary != null && primary.menuName() != null ? primary.menuName().trim() : "";
        String reqName = request != null && request.menuName() != null ? request.menuName().trim() : "";

        List<SwipeResponse> savedResponses = swipeResponseRepository.findBySessionId(sessionId);
        // A solo star is an explicit choice, not permission to silently replace it.
        if (result.recommendedMenu() != null
                && (reqName.isEmpty() || reqName.equals(result.recommendedMenu().name()))
                && savedResponses.stream().anyMatch(r -> r.isSuperLiked()
                        && r.getMenuId().equals(result.recommendedMenu().id()))) {
            return null;
        }
        List<Long> likedIds = savedResponses.stream()
                .filter(SwipeResponse::isLiked)
                .sorted(Comparator.comparing(SwipeResponse::isSuperLiked).reversed())
                .map(SwipeResponse::getMenuId)
                .distinct()
                .toList();
        if (likedIds.size() <= 1) {
            return null;
        }

        Map<Long, Menu> menuMap = menuRepository.findAllById(likedIds).stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));

        int checked = 0;
        for (Long menuId : likedIds) {
            Menu candidate = menuMap.get(menuId);
            if (candidate == null || candidate.getName() == null) {
                continue;
            }
            String name = candidate.getName().trim();
            if (name.isEmpty() || name.equals(triedName) || name.equals(reqName)) {
                continue;
            }
            if (++checked > 3) {
                break;
            }
            RestaurantSearchRequest altReq = new RestaurantSearchRequest(
                    request != null ? request.location() : null,
                    request != null ? request.lat() : null,
                    request != null ? request.lng() : null,
                    request != null ? request.radiusMeters() : null,
                    name,
                    request != null ? request.sort() : null
            );
            try {
                RestaurantSearchResponse alt = kakaoMapService.searchRestaurants(sessionId, altReq, result);
                if (hasVerifiedRestaurant(alt)) {
                    return alt;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static boolean isGroupVenueMatch(String matchType) {
        return "VENUE_COMPROMISE".equals(matchType) || "GROUP_SPLIT".equals(matchType);
    }

    private Optional<GroupSplitPlan> splitPlan(List<RestaurantItem> ranked, GroupLikeContext ctx) {
        return GroupSplitPlanner.plan(ranked, ctx.likesByParticipant().keySet(), ctx.superLikesByParticipant().keySet());
    }

    private EvaluationOutcome upgradeOutcomeToSplit(EvaluationOutcome base, GroupSplitPlan plan) {
        List<String> menus = plan.groups().stream()
                .flatMap(group -> group.memberMenus().values().stream()).distinct().toList();
        String reason = "한 식당에서 전원 메뉴를 확인하지 못했지만, "
                + plan.groups().size() + "개 식당으로 나누면 " + plan.coveredCount() + "명 모두의 메뉴를 확인할 수 있습니다.";
        if (plan.superLikeTotal() > 0) {
            reason += " 슈퍼 좋아요 " + plan.superLikeCoveredCount() + "/" + plan.superLikeTotal() + "명 충족.";
        }
        return new EvaluationOutcome("GROUP_SPLIT", reason, base.searchKeyword, "그룹 분할 추천", menus,
                base.totalParticipants, base.respondedParticipants, base.recommendedMenu, base.alternatives, true);
    }

    private record GroupSearchKey(String sessionId, double lat, double lng, int radius, String sort,
                                  GroupLikeContext context) {
    }

    private record GroupSearchEntry(long expiresAt, List<RestaurantItem> restaurants) {
    }

    // 동일한 위치/반경/선호도 요청을 여러 참가자가 동시에 보내도 후보 탐색은 한 번만 실행한다.
    // 장소 상세의 기존 7일 캐시와 별도로 검색 결과만 2분 동안 재사용한다.
    private List<RestaurantItem> searchGroupCandidates(String sessionId, ResolvedLocation origin,
                                                       int radius, String sort, GroupLikeContext ctx) {
        if (ctx.searchQueries().isEmpty()) return List.of();
        if (!kakaoMapService.isApiConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "음식점 검색 서버를 사용할 수 없어요.");
        }
        long now = System.currentTimeMillis();
        groupSearchCache.entrySet().removeIf(e -> e.getValue().expiresAt() <= now);
        if (groupSearchCache.size() >= 128) {
            groupSearchCache.entrySet().stream()
                    .min(Comparator.comparingLong(e -> e.getValue().expiresAt()))
                    .ifPresent(e -> groupSearchCache.remove(e.getKey(), e.getValue()));
        }
        GroupSearchKey key = new GroupSearchKey(sessionId, origin.lat(), origin.lng(), radius, sort, ctx);
        return groupSearchCache.compute(key, (k, old) -> {
            if (old != null && old.expiresAt() > System.currentTimeMillis()) return old;
            List<RestaurantItem> found = kakaoMapService.searchForGroup(origin, radius, sort, ctx.likesByParticipant(),
                    ctx.superLikesByParticipant(), ctx.searchQueries());
            long ttl = found.isEmpty() ? 10_000L : GROUP_SEARCH_TTL_MS;
            return new GroupSearchEntry(System.currentTimeMillis() + ttl, List.copyOf(found));
        }).restaurants();
    }

    private record GroupLikeContext(Map<String, List<String>> likesByParticipant,
                                    Map<String, String> superLikesByParticipant,
                                    List<String> searchQueries) {
    }

    private List<RestaurantItem> findRealGroupRestaurants(GroupSession session, GroupLikeContext ctx, boolean allowPartial) {
        if (!kakaoMapService.isApiConfigured() || ctx.likesByParticipant().size() < 2
                || ctx.searchQueries().isEmpty()
                || (!allowPartial && ctx.likesByParticipant().values().stream().anyMatch(List::isEmpty))) {
            return List.of();
        }
        try {
            ResolvedLocation origin = resolveOriginForSearch(session, null);
            if (origin == null) return List.of();
            int radius = (session.getRadiusMeters() != null && session.getRadiusMeters() > 0)
                    ? session.getRadiusMeters()
                    : 1000;
            return searchGroupCandidates(session.getSessionId(), origin, radius, "accuracy", ctx);
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private ResolvedLocation resolveOriginForSearch(GroupSession session, RestaurantSearchRequest request) {
        if (request != null && request.lat() != null && request.lng() != null) {
            String label = (request.location() != null && !request.location().isBlank())
                    ? request.location().trim()
                    : "현재 위치";
            return new ResolvedLocation(label, label, "현재 위치", request.lat(), request.lng());
        }
        if (request != null && request.location() != null && !request.location().isBlank()) {
            return kakaoMapService.resolveLocation(request.location().trim());
        }
        if (session.getLat() != null && session.getLng() != null) {
            String label = (session.getLocationQuery() != null && !session.getLocationQuery().isBlank())
                    ? session.getLocationQuery().trim()
                    : "출발 위치";
            return new ResolvedLocation(label, label, label, session.getLat(), session.getLng());
        }
        if (session.getLocationQuery() != null && !session.getLocationQuery().isBlank()) {
            return kakaoMapService.resolveLocation(session.getLocationQuery().trim());
        }
        return null;
    }

    private GroupLikeContext buildGroupLikeContext(String sessionId, int budget, boolean includeGeneralistFallback) {
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId).stream()
                .sorted(Comparator.comparing(SessionParticipant::getJoinedAt)
                        .thenComparing(SessionParticipant::getParticipantId))
                .toList();
        List<SwipeResponse> swipes = swipeResponseRepository.findBySessionId(sessionId).stream()
                .sorted(Comparator.comparingInt(SwipeResponse::getRound).thenComparing(SwipeResponse::getMenuId))
                .toList();
        Map<Long, Menu> allMenuMap = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));

        Map<String, List<SwipeResponse>> byParticipant = swipes.stream()
                .collect(Collectors.groupingBy(SwipeResponse::getParticipantId));

        Map<String, List<String>> likesByParticipant = new LinkedHashMap<>();
        Map<String, String> superLikesByParticipant = new LinkedHashMap<>();
        Map<String, Integer> superKeywordCounts = new LinkedHashMap<>();
        List<List<String>> perParticipantKeywords = new ArrayList<>();
        Set<String> usedLabels = new HashSet<>();

        for (SessionParticipant p : participants) {
            String baseLabel = (p.getNickname() != null && !p.getNickname().isBlank())
                    ? p.getNickname().trim() : p.getParticipantId();
            String label = baseLabel;
            int suffix = 2;
            while (!usedLabels.add(label)) {
                label = baseLabel + " (" + suffix++ + ")";
            }
            List<SwipeResponse> pSwipes = byParticipant.getOrDefault(p.getParticipantId(), List.of());
            List<String> likedNames = new ArrayList<>();
            List<String> likedKeywords = new ArrayList<>();
            for (SwipeResponse r : pSwipes) {
                if (!r.isLiked()) continue;
                Menu m = allMenuMap.get(r.getMenuId());
                if (m == null) continue;

                if (!likedNames.contains(m.getName())) likedNames.add(m.getName());
                String kw = (m.getSearchKeyword() != null && !m.getSearchKeyword().isBlank())
                        ? m.getSearchKeyword().trim() : m.getName();
                if (!likedKeywords.contains(kw)) likedKeywords.add(kw);
                if (r.isSuperLiked()) {
                    superLikesByParticipant.put(label, m.getName());
                    superKeywordCounts.merge(kw, 1, Integer::sum);
                }
            }
            // 전부 싫어요를 누른 참여자도 분모에 포함한다.
            likesByParticipant.put(label, likedNames);
            if (!likedKeywords.isEmpty()) perParticipantKeywords.add(likedKeywords);
        }

        VenueMatch common = findCommonVenueType(byParticipant, allMenuMap);
        String commonSpecialist = null;
        if (common != null && common.matchedParticipants == participants.size()
                && !"종합분식".equals(common.venueType) && !"분식".equals(common.venueType)) {
            commonSpecialist = common.searchKeyword;
        }
        List<String> queries = GroupRestaurantRanking.planQueries(commonSpecialist, superKeywordCounts,
                perParticipantKeywords, budget, includeGeneralistFallback);

        return new GroupLikeContext(likesByParticipant, superLikesByParticipant, queries);
    }

    private EvaluationOutcome upgradeOutcomeToRealVenueMatch(EvaluationOutcome base, RestaurantItem best) {
        List<String> matched = (best.matchedMenus() != null && !best.matchedMenus().isEmpty())
                ? best.matchedMenus()
                : base.matchedMenuNames;
        String kind = best.generalist() ? "함께 즐길 수 있는 식당" : "모두의 메뉴를 함께 파는 전문 식당";
        String reason = "참여자 전원(" + best.coveredCount() + "명)이 원하는 메뉴를 한 곳에서 해결할 수 있는 " + kind + "('" + best.name() + "' 등)을 찾았습니다.";
        if (best.superLikeTotal() > 0) {
            reason += " 슈퍼 좋아요 " + best.superLikeCoveredCount() + "/" + best.superLikeTotal() + "명 충족.";
        }
        return new EvaluationOutcome(
                "VENUE_COMPROMISE",
                reason,
                base.searchKeyword,
                best.generalist() ? "종합식당" : "전문식당",
                matched,
                base.totalParticipants,
                base.respondedParticipants,
                base.recommendedMenu,
                base.alternatives,
                true
        );
    }

    private Long nextProposal(GroupSession session) {
        String id = session.getSessionId();
        Set<Long> rated = swipeResponseRepository.findBySessionId(id).stream()
                .map(SwipeResponse::getMenuId).collect(Collectors.toSet());
        Set<String> rejected = new HashSet<>(Arrays.asList(
                (session.getRejectedProposalIds() == null ? "" : session.getRejectedProposalIds()).split(",")));
        Set<String> allergens = collectGroupAllergens(id);
        return menuRepository.findAll().stream()
                .filter(m -> !rated.contains(m.getId()) && !rejected.contains(m.getId().toString()))
                .filter(m -> isSafe(m, allergens)).map(Menu::getId).findFirst().orElse(null);
    }

    @Transactional
    public SessionStatusResponse settings(String id, SettingsRequest request) {
        GroupSession session = lockSession(id);
        validateHost(session, new HostActionRequest(request.participantId(), request.actionToken()));
        if (isRoundDecision(session) || (session.getStatus() != Status.WAITING && session.getStatus() != Status.DONE))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "진행 중 위치를 수정할 수 없습니다.");
        if (request.location() == null || request.location().isBlank() || request.location().length() > 255
                || request.radiusMeters() == null || !List.of(500, 1000, 2000).contains(request.radiusMeters()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "위치와 거리를 확인해 주세요.");
        if ((request.lat() == null) != (request.lng() == null) ||
                (request.lat() != null && (!Double.isFinite(request.lat()) || Math.abs(request.lat()) > 90
                        || !Double.isFinite(request.lng()) || Math.abs(request.lng()) > 180)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 좌표입니다.");
        session.configure(request.location().trim(), request.lat(), request.lng(), request.radiusMeters());
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse kick(String id, KickRequest request) {
        GroupSession session = lockSession(id);
        validateHost(session, new HostActionRequest(request.participantId(), request.actionToken()));
        if (session.getStatus() != Status.WAITING || session.getHostParticipantId().equals(request.targetParticipantId()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "대기 중인 다른 참여자만 내보낼 수 있습니다.");
        participantRepository.delete(participantRepository.findBySessionIdAndParticipantId(id, request.targetParticipantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "참여자를 찾을 수 없습니다.")));
        participantRepository.flush();
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse finish(String id, HostActionRequest request) {
        GroupSession session = lockSession(id);
        validateHost(session, request);
        if (session.getStatus() == Status.WAITING)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "아직 시작하지 않았습니다.");
        if (session.getStatus() != Status.DONE) finalizeSession(session);
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse decideRound(String id, DecisionRequest request) {
        GroupSession session = lockSession(id);
        if (request == null || request.choice() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "결정 유형이 필요합니다.");
        }
        validateHost(session, new HostActionRequest(request.participantId(), request.actionToken()));
        if (!isRoundDecision(session) || request.round() != session.getCurrentRound()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 라운드 결정이 변경되었습니다.");
        }
        switch (request.choice()) {
            case "CONTINUE" -> resumeNextRound(session, true);
            case "TOGETHER", "SPLIT" -> {
                EvaluationOutcome outcome = evaluateSession(id);
                // 기존 검색 캐시를 사용하며, 후보 데이터가 만료되었으면 조건을 다시 검증한다.
                GroupRoundOptions options = inspectGroupOptions(session, outcome, true);
                if ("SPLIT".equals(request.choice())) {
                    if (options.split == null) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "현재 전원 만족 분할안을 확인할 수 없습니다.");
                    }
                    finalizeSession(session, options.split);
                } else {
                    finalizeSession(session, options.together != null ? options.together : outcome);
                }
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바르지 않은 결정 유형입니다.");
        }
        return buildStatusResponse(session);
    }

    private void resumeNextRound(GroupSession session, boolean group) {
        if (group && session.getCurrentRound() >= RoundDecisionPolicy.MAX_GROUP_ROUNDS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "추가 카드 평가 한도에 도달했습니다.");
        }
        int next = session.getCurrentRound() + 1;
        if (generateAndSaveRoundCards(session.getSessionId(), next) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "더 선택할 수 있는 메뉴가 없습니다.");
        }
        session.startRound(next);
        groupSessionRepository.save(session);
    }

    @Transactional
    public SessionStatusResponse approve(String id, HostActionRequest request) {
        GroupSession session = lockSession(id);
        validateHost(session, request);
        if (session.getStatus() != Status.DONE || (!"UNANIMOUS".equals(session.getMatchType()) && !isGroupVenueMatch(session.getMatchType())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "메뉴에 합의해야 합니다.");
        session.approveSearch();
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse agreement(String id, ProposalRequest request) {
        GroupSession session = lockSession(id);
        if (session.getStatus() != Status.DONE || session.getProposalMenuId() == null ||
                !session.getProposalMenuId().equals(request.menuId()) || Boolean.TRUE.equals(session.getSearchApproved()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "제안이 변경되었습니다.");
        SessionParticipant participant = validateParticipant(id, request.participantId(), request.actionToken());
        participant.agree(request.menuId());
        if (participantRepository.findBySessionId(id).stream()
                .allMatch(p -> request.menuId().equals(p.getAgreedProposalId()))) session.approveSearch();
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse otherProposal(String id, ProposalRequest request) {
        GroupSession session = lockSession(id);
        validateParticipant(id, request.participantId(), request.actionToken());
        if (session.getStatus() != Status.DONE || session.getProposalMenuId() == null ||
                !session.getProposalMenuId().equals(request.menuId()) || Boolean.TRUE.equals(session.getSearchApproved()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "제안이 변경되었습니다.");
        session.rejectProposal();
        session.propose(nextProposal(session));
        return buildStatusResponse(session);
    }

    @Transactional
    public SessionStatusResponse retry(String id, HostActionRequest request) {
        GroupSession session = lockSession(id);
        validateHost(session, request);
        if (session.getStatus() != Status.DONE || Boolean.TRUE.equals(session.getSearchApproved()) || isRoundDecision(session))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "다시 선택할 수 없는 상태입니다.");
        resumeNextRound(session, participantRepository.findBySessionId(id).size() >= 2);
        return buildStatusResponse(session);
    }

    private GroupSession lockSession(String id) {
        return groupSessionRepository.lockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 세션입니다."));
    }

    private List<Menu> availableMenuCandidates(String sessionId) {
        Set<String> restrictedAllergens = collectGroupAllergens(sessionId);
        Set<Long> alreadyShownIds = roundCardRepository.findBySessionIdOrderByRoundAscCardOrderAsc(sessionId)
                .stream()
                .map(SessionRoundCard::getMenuId)
                .collect(Collectors.toSet());

        GroupSession session = findSessionOrThrow(sessionId);
        Set<String> rejected = new HashSet<>(Arrays.asList(
                (session.getRejectedProposalIds() == null ? "" : session.getRejectedProposalIds()).split(",")));
        return menuRepository.findAll().stream()
                .filter(m -> !rejected.contains(m.getId().toString()))
                .filter(m -> isSafe(m, restrictedAllergens))
                .filter(m -> !alreadyShownIds.contains(m.getId()))
                .collect(Collectors.toCollection(ArrayList::new));

    }

    private int generateAndSaveRoundCards(String sessionId, int round) {
        if (roundCardRepository.existsBySessionIdAndRound(sessionId, round)) {
            return roundCardRepository.findBySessionIdAndRoundOrderByCardOrderAsc(sessionId, round).size();
        }

        List<Menu> candidates = availableMenuCandidates(sessionId);

        if (candidates.isEmpty()) {
            return 0;
        }

        List<SelectedCard> picked = (round == 1)
                ? selectRound1Cards(sessionId, candidates)
                : selectAdaptiveCards(sessionId, candidates, round);

        List<SessionRoundCard> entities = new ArrayList<>();
        for (int i = 0; i < picked.size(); i++) {
            SelectedCard c = picked.get(i);
            entities.add(new SessionRoundCard(sessionId, round, i, c.menu.getId(), c.reason));
        }
        roundCardRepository.saveAll(entities);
        return entities.size();
    }

    // 1라운드: 누적 취향(n >= 5)이 있으면 취향 상위 3장 + 신규 탐색 2장, 없으면 5개 카테고리 탐색
    private List<SelectedCard> selectRound1Cards(String sessionId, List<Menu> candidates) {
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        List<String> userKeys = participants.stream().map(SessionParticipant::getUserKey).toList();
        Map<Long, Menu> allMenuMap = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));
        TasteService.GroupPastProfile past = tasteService.buildGroupPastProfile(userKeys, allMenuMap);
        Map<Long, long[]> globalFeedback = tasteService.loadGlobalFeedbackMap();

        List<Menu> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled);

        List<SelectedCard> picked = new ArrayList<>();
        Set<Long> usedIds = new HashSet<>();
        Set<String> coveredFeatures = new HashSet<>();
        Map<String, Integer> pickedCategoryCount = new HashMap<>();
        Map<String, Integer> pickedCarbCount = new HashMap<>();

        if (past.avgPastSwipes() >= TasteService.PERSONALIZED_MIN_SWIPES) {
            int tasteQuota = Math.min(3, Math.min(CARDS_PER_ROUND, shuffled.size()));
            while (picked.size() < tasteQuota) {
                Menu best = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (Menu m : shuffled) {
                    if (usedIds.contains(m.getId())) continue;
                    double base = tasteService.scoreMenu(m, past.avgPastSwipes(), 0, Map.of(), past.featureScores(), null, globalFeedback);
                    int sameCat = pickedCategoryCount.getOrDefault(m.getCategory(), 0);
                    int sameCarb = (m.getCarbType() == null || "기타".equals(m.getCarbType()))
                            ? 0 : pickedCarbCount.getOrDefault(m.getCarbType(), 0);
                    double adjusted = base
                            - (sameCat >= 2 ? 0.35 * (sameCat - 1) : 0.0)
                            - (sameCarb >= 3 ? 0.35 * (sameCarb - 2) : 0.0);
                    if (adjusted > bestScore) {
                        bestScore = adjusted;
                        best = m;
                    }
                }
                if (best == null) break;
                usedIds.add(best.getId());
                pickedCategoryCount.merge(best.getCategory(), 1, Integer::sum);
                if (best.getCarbType() != null && !"기타".equals(best.getCarbType())) {
                    pickedCarbCount.merge(best.getCarbType(), 1, Integer::sum);
                }
                coveredFeatures.addAll(extractFeatures(best));
                picked.add(new SelectedCard(best, "이전 취향 반영 추천"));
            }

            while (picked.size() < CARDS_PER_ROUND && usedIds.size() < shuffled.size()) {
                Comparator<Menu> exploreCmp = Comparator
                        .comparingInt((Menu m) -> countNewFeatures(m, coveredFeatures))
                        .thenComparingDouble(m -> tasteService.scoreMenu(m, 0, 0, Map.of(), Map.of(), null, globalFeedback));
                Menu best = shuffled.stream()
                        .filter(m -> !usedIds.contains(m.getId()))
                        .filter(m -> pickedCategoryCount.getOrDefault(m.getCategory(), 0) < 2)
                        .filter(m -> m.getCarbType() == null || "기타".equals(m.getCarbType())
                                || pickedCarbCount.getOrDefault(m.getCarbType(), 0) < 3)
                        .max(exploreCmp)
                        .orElseGet(() -> shuffled.stream()
                                .filter(m -> !usedIds.contains(m.getId()))
                                .max(exploreCmp)
                                .orElse(null));
                if (best == null) break;
                usedIds.add(best.getId());
                pickedCategoryCount.merge(best.getCategory(), 1, Integer::sum);
                if (best.getCarbType() != null && !"기타".equals(best.getCarbType())) {
                    pickedCarbCount.merge(best.getCarbType(), 1, Integer::sum);
                }
                coveredFeatures.addAll(extractFeatures(best));
                picked.add(new SelectedCard(best, "새로운 취향 탐색 카드"));
            }
            return picked;
        }

        for (String category : CATEGORIES) {
            Optional<Menu> match = shuffled.stream()
                    .filter(m -> !usedIds.contains(m.getId()) && category.equals(m.getCategory()))
                    .max(Comparator.comparingInt((Menu m) -> countNewFeatures(m, coveredFeatures))
                            .thenComparingDouble(m -> tasteService.scoreMenu(m, 0, 0, Map.of(), Map.of(), null, globalFeedback)));
            if (match.isPresent()) {
                Menu m = match.get();
                picked.add(new SelectedCard(m, category + " 대표 탐색 카드"));
                usedIds.add(m.getId());
                coveredFeatures.addAll(extractFeatures(m));
            }
            if (picked.size() == CARDS_PER_ROUND) break;
        }

        for (Menu m : shuffled) {
            if (picked.size() == CARDS_PER_ROUND) break;
            if (usedIds.add(m.getId())) {
                picked.add(new SelectedCard(m, "초기 탐색 카드"));
            }
        }
        return picked;
    }

    // 탐색/동점판정 공통: X 도배 감쇠 + 태그별 감점 하한(-1.5) 적용된 태그 취향 점수
    private Map<String, Double> computeFeatureScores(List<SwipeResponse> responses, Map<Long, Menu> allMenuMap) {
        Map<String, List<SwipeResponse>> byParticipant = responses.stream()
                .collect(Collectors.groupingBy(SwipeResponse::getParticipantId));
        Map<String, Double> exploreDislikePenalty = new HashMap<>();
        for (var entry : byParticipant.entrySet()) {
            List<SwipeResponse> list = entry.getValue();
            long dislikes = list.stream().filter(r -> !r.isLiked()).count();
            double xRate = list.isEmpty() ? 0.0 : (double) dislikes / list.size();
            exploreDislikePenalty.put(entry.getKey(), 1.0 * (1.0 - xRate * 0.8));
        }

        Map<String, Double> rawScores = new HashMap<>();
        for (SwipeResponse r : responses) {
            Menu menu = allMenuMap.get(r.getMenuId());
            if (menu == null) continue;
            double delta = r.isSuperLiked() ? 4.5 : (r.isLiked() ? 2.0 : -exploreDislikePenalty.getOrDefault(r.getParticipantId(), 1.0));
            for (String feature : extractFeatures(menu)) {
                rawScores.merge(feature, delta, Double::sum);
            }
        }

        Map<String, Double> clamped = new HashMap<>();
        for (var entry : rawScores.entrySet()) {
            clamped.put(entry.getKey(), Math.max(-1.5, Math.min(6.0, entry.getValue())));
        }
        return clamped;
    }

    private Map<String, Double> normalizeNowScores(Map<String, Double> rawClamped) {
        Map<String, Double> norm = new HashMap<>();
        for (var entry : rawClamped.entrySet()) {
            double v = entry.getValue();
            double scaled = (v >= 0.0) ? Math.min(1.0, v / 4.0) : Math.max(-1.0, v / 1.5);
            norm.put(entry.getKey(), scaled);
        }
        return norm;
    }

    // 다음 라운드: 미충족 참여자 우선 탐색 + 기존 그룹 하이브리드 추천.
    private List<SelectedCard> selectAdaptiveCards(String sessionId, List<Menu> candidates, int round) {
        List<SwipeResponse> responses = swipeResponseRepository.findBySessionId(sessionId);
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        Map<Long, Menu> allMenuMap = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));

        Map<String, Double> nowNorm = normalizeNowScores(computeFeatureScores(responses, allMenuMap));
        List<String> userKeys = participants.stream().map(SessionParticipant::getUserKey).toList();
        Map<String, TasteService.UserPastProfile> individualPast = tasteService.buildIndividualPastProfiles(userKeys, allMenuMap);
        TasteService.GroupPastProfile past = TasteService.combinePastProfiles(individualPast);
        Map<Long, long[]> globalFeedback = tasteService.loadGlobalFeedbackMap();
        LocalTime nowKst = LocalTime.now(ZoneId.of("Asia/Seoul"));

        int responderCount = Math.max(1, (int) responses.stream()
                .map(SwipeResponse::getParticipantId).distinct().count());
        int currentSwipesPerUser = responses.size() / responderCount;

        List<Menu> pool = new ArrayList<>(candidates);
        Collections.shuffle(pool);
        int cardLimit = Math.min(CARDS_PER_ROUND, pool.size());

        Map<String, List<SwipeResponse>> byParticipant = responses.stream()
                .collect(Collectors.groupingBy(SwipeResponse::getParticipantId));

        // 미응답은 싫어요가 아니다. 슈퍼 좋아요를 포함하여 한 번이라도 좋아요가
        // 있으면 탐색 우선 대상에서 제외한다. 공용 카드와 알레르기 필터는 유지한다.
        List<SessionParticipant> uncovered = participants.stream()
                .filter(p -> AdaptiveCardPlanner.needsExploration(byParticipant
                        .getOrDefault(p.getParticipantId(), List.of()).stream()
                        .map(SwipeResponse::isLiked).toList()))
                .sorted(Comparator.comparing(SessionParticipant::getJoinedAt)
                        .thenComparing(SessionParticipant::getParticipantId))
                .toList();
        int quota = AdaptiveCardPlanner.explorationQuota(uncovered.size(), participants.size(), cardLimit);
        List<SessionParticipant> targetOrder = AdaptiveCardPlanner.targetOrder(uncovered, round, quota);

        Map<Long, Set<String>> featuresByMenu = new HashMap<>();
        Map<Long, Double> groupScores = new HashMap<>();
        for (Menu m : pool) {
            featuresByMenu.put(m.getId(), extractFeatures(m));
            groupScores.put(m.getId(), tasteService.scoreMenu(
                    m, past.avgPastSwipes(), currentSwipesPerUser, nowNorm, past.featureScores(), nowKst, globalFeedback));
        }

        // 그룹 평균에 묻혔던 개인의 누적 취향을 가져오고, 이미 거부한 메뉴와
        // 비슷한 카드는 낮게 평가하되 알레르기와 달리 절대 제외하지 않는다.
        Map<String, Map<Long, Double>> personalScores = new HashMap<>();
        Map<Long, Double> uncoveredSums = new HashMap<>();
        for (SessionParticipant p : uncovered) {
            List<SwipeResponse> swipes = byParticipant.getOrDefault(p.getParticipantId(), List.of());
            String userKey = p.getUserKey();
            TasteService.UserPastProfile profile = userKey == null ? null : individualPast.get(userKey.trim());
            int effectivePast = profile == null ? 0 : profile.effectiveSwipes();
            Map<String, Double> pastScores = profile == null ? Map.of() : profile.featureScores();
            Map<String, Double> current = normalizeNowScores(computeFeatureScores(swipes, allMenuMap));
            List<Set<String>> rejectedFeatures = swipes.stream()
                    .filter(r -> !r.isLiked())
                    .map(r -> allMenuMap.get(r.getMenuId()))
                    .filter(m -> m != null)
                    .map(this::extractFeatures)
                    .toList();

            Map<Long, Double> scores = new HashMap<>();
            for (Menu m : pool) {
                double hybrid = tasteService.scoreMenu(m, effectivePast, swipes.size(), current, pastScores,
                        nowKst, globalFeedback);
                double novelty = AdaptiveCardPlanner.novelty(featuresByMenu.get(m.getId()), rejectedFeatures);
                double score = AdaptiveCardPlanner.individualScore(hybrid, novelty);
                scores.put(m.getId(), score);
                uncoveredSums.merge(m.getId(), score, Double::sum);
            }
            personalScores.put(p.getParticipantId(), scores);
        }

        List<SelectedCard> picked = new ArrayList<>();
        Set<Long> usedIds = new HashSet<>();
        Map<String, Integer> pickedCategoryCount = new HashMap<>();
        Map<String, Integer> pickedCarbCount = new HashMap<>();
        List<Set<String>> pickedFeatures = new ArrayList<>();

        while (picked.size() < cardLimit) {
            SessionParticipant target = picked.size() < targetOrder.size()
                    ? targetOrder.get(picked.size()) : null;
            Menu best = null;
            double bestScore = Double.NEGATIVE_INFINITY;

            for (Menu m : pool) {
                if (usedIds.contains(m.getId())) continue;
                double score = groupScores.get(m.getId());
                if (target != null) {
                    double individual = personalScores.get(target.getParticipantId()).get(m.getId());
                    double average = uncoveredSums.get(m.getId()) / uncovered.size();
                    score = AdaptiveCardPlanner.targetedScore(individual, average, score);
                    // 같은 라운드에서 사실상 유사한 메뉴만 반복하지 않도록 약한 감점.
                    score -= 0.12 * (1.0 - AdaptiveCardPlanner.novelty(featuresByMenu.get(m.getId()), pickedFeatures));
                }
                int sameCat = pickedCategoryCount.getOrDefault(m.getCategory(), 0);
                int sameCarb = (m.getCarbType() == null || "기타".equals(m.getCarbType()))
                        ? 0 : pickedCarbCount.getOrDefault(m.getCarbType(), 0);
                double adjusted = score
                        - (sameCat >= 2 ? 0.35 * (sameCat - 1) : 0.0)
                        - (sameCarb >= 3 ? 0.35 * (sameCarb - 2) : 0.0);
                if (adjusted > bestScore) {
                    bestScore = adjusted;
                    best = m;
                }
            }

            if (best == null) break;
            usedIds.add(best.getId());
            pickedFeatures.add(featuresByMenu.get(best.getId()));
            pickedCategoryCount.merge(best.getCategory(), 1, Integer::sum);
            if (best.getCarbType() != null && !"기타".equals(best.getCarbType())) {
                pickedCarbCount.merge(best.getCarbType(), 1, Integer::sum);
            }
            String reason = target != null ? "아직 선택하지 못한 취향 맞춤 탐색"
                    : (past.avgPastSwipes() >= TasteService.PERSONALIZED_MIN_SWIPES)
                    ? "이전·현재 취향 통합 추천"
                    : ((round == 2) ? "1라운드 취향 반영 추천" : "누적 취향 기반 결선 추천");
            picked.add(new SelectedCard(best, reason));
        }
        return picked;
    }

    // ==================== 최종 평가 (X 도배 감쇠 + venueTypes 교집합) ====================

    private EvaluationOutcome evaluateSession(String sessionId) {
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        List<SwipeResponse> responses = swipeResponseRepository.findBySessionId(sessionId);
        List<SessionRoundCard> shownCards =
                roundCardRepository.findBySessionIdOrderByRoundAscCardOrderAsc(sessionId);

        Map<Long, Menu> allMenuMap = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));

        List<Menu> exposedMenus = shownCards.stream()
                .map(rc -> allMenuMap.get(rc.getMenuId()))
                .filter(m -> m != null)
                .distinct()
                .toList();

        Set<String> respondedParticipants = responses.stream()
                .map(SwipeResponse::getParticipantId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (responses.isEmpty() || exposedMenus.isEmpty()) {
            Menu fallback = exposedMenus.isEmpty() ? null : exposedMenus.get(0);
            String kw = (fallback == null) ? "맛집" : fallback.getSearchKeyword();
            return new EvaluationOutcome(
                    "NO_MATCH",
                    "아직 제출된 스와이프 응답이 없습니다.",
                    kw,
                    null,
                    List.of(),
                    participants.size(),
                    0,
                    fallback,
                    List.of(),
                    false
            );
        }

        if (participants.size() == 1 && responses.stream().noneMatch(SwipeResponse::isLiked)) {
            return new EvaluationOutcome("NO_MATCH", "아직 좋아요를 누른 음식이 없습니다.",
                    "맛집", null, List.of(), participants.size(), respondedParticipants.size(),
                    null, List.of(), false);
        }

        // 1) 참여자별 X 비율 계산 -> X 도배자 페널티 감쇠: 2.0 * (1 - xRate * 0.5)
        Map<String, List<SwipeResponse>> byParticipant = responses.stream()
                .collect(Collectors.groupingBy(SwipeResponse::getParticipantId));
        Map<String, Double> dislikePenaltyByParticipant = new HashMap<>();
        for (var entry : byParticipant.entrySet()) {
            List<SwipeResponse> list = entry.getValue();
            long dislikes = list.stream().filter(r -> !r.isLiked()).count();
            double xRate = list.isEmpty() ? 0.0 : (double) dislikes / list.size();
            double penalty = 2.0 * (1.0 - xRate * 0.5);
            dislikePenaltyByParticipant.put(entry.getKey(), penalty);
        }

        // 2) 노출된 카드 한정 최종 점수 계산 + 동점 시 누적 태그 취향 점수로 정렬
        Map<String, Double> featureScore = computeFeatureScores(responses, allMenuMap);
        Map<Long, List<SwipeResponse>> byMenu = responses.stream()
                .collect(Collectors.groupingBy(SwipeResponse::getMenuId));

        int respondedCount = respondedParticipants.size();
        int totalParticipants = participants.size();
        List<MenuScore> scored = new ArrayList<>();
        for (Menu menu : exposedMenus) {
            List<SwipeResponse> menuResponses = byMenu.getOrDefault(menu.getId(), List.of());
            double score = 0.0;
            int likeCount = 0;
            int dislikeCount = 0;
            int superLikeCount = 0;
            for (SwipeResponse r : menuResponses) {
                if (r.isSuperLiked()) {
                    score += 3.0;
                    likeCount++;
                    superLikeCount++;
                } else if (r.isLiked()) {
                    score += 1.0;
                    likeCount++;
                } else {
                    score -= dislikePenaltyByParticipant.getOrDefault(r.getParticipantId(), 2.0);
                    dislikeCount++;
                }
            }
            double tagAffinity = 0.0;
            for (String f : extractFeatures(menu)) {
                tagAffinity += featureScore.getOrDefault(f, 0.0);
            }
            scored.add(new MenuScore(menu, score, likeCount, dislikeCount, superLikeCount, tagAffinity));
        }

        scored.sort(Comparator
                .comparing((MenuScore ms) -> respondedCount > 0 && ms.likeCount == totalParticipants && ms.dislikeCount == 0).reversed()
                .thenComparing(Comparator.comparingDouble(MenuScore::score).reversed())
                .thenComparingInt(MenuScore::dislikeCount)
                .thenComparing(Comparator.comparingInt(MenuScore::superLikeCount).reversed())
                .thenComparing(Comparator.comparingInt(MenuScore::likeCount).reversed())
                .thenComparing(Comparator.comparingDouble(MenuScore::tagAffinity).reversed()));
        MenuScore top = scored.get(0);
        List<SelectedCard> alternatives = scored.stream()
                .skip(1)
                .limit(3)
                .map(ms -> new SelectedCard(ms.menu, buildAlternativeReason(ms, respondedCount)))
                .toList();

        boolean isUnanimous = respondedCount > 0 && top.likeCount == participants.size() && top.dislikeCount == 0;
        boolean canFinishEarly = isUnanimous
                || (respondedCount > 0 && top.dislikeCount == 0 && top.likeCount * 2 > respondedCount);

        // Case A: 전원 만장일치
        if (isUnanimous) {
            String reason;
            if (respondedCount <= 1) {
                reason = top.superLikeCount > 0
                        ? "슈퍼 좋아요를 누른 '" + top.menu.getName() + "'을(를) 최우선으로 추천합니다."
                        : "'" + top.menu.getName() + "'에 좋아요를 눌렀습니다.";
            } else {
                reason = top.superLikeCount > 0
                        ? "참여자 전원(" + respondedCount + "명)이 좋아요(슈퍼 좋아요 포함)를 누른 '" + top.menu.getName() + "'을(를) 추천합니다."
                        : "참여자 전원(" + respondedCount + "명)이 '" + top.menu.getName() + "'에 좋아요를 눌렀습니다.";
            }
            return new EvaluationOutcome(
                    "UNANIMOUS",
                    reason,
                    top.menu.getSearchKeyword(),
                    firstVenueType(top.menu),
                    List.of(top.menu.getName()),
                    participants.size(),
                    respondedCount,
                    top.menu,
                    alternatives,
                    true
            );
        }

        // Case B: 취향이 갈렸을 때 -> 참여자별 LIKE 메뉴들의 venueTypes 교집합 탐색 (전원 우선, 없으면 과반)
        if (respondedCount >= 2) {
            VenueMatch venueMatch = findCommonVenueType(byParticipant, allMenuMap);
            if (venueMatch != null) {
                String joinedMenus = String.join(", ", venueMatch.matchedMenuNames);
                String scope = (venueMatch.matchedParticipants == totalParticipants)
                        ? "각자 선택한 메뉴(" + joinedMenus + ")"
                        : "참여자 " + totalParticipants + "명 중 " + venueMatch.matchedParticipants
                                + "명이 선택한 메뉴(" + joinedMenus + ")";
                String reason = scope + "의 판매 가능성이 있는 '" + venueMatch.venueType + "' 식당 후보를 추천합니다.";
                return new EvaluationOutcome(
                        "VENUE_COMPROMISE",
                        reason,
                        venueMatch.searchKeyword,
                        venueMatch.venueType,
                        venueMatch.matchedMenuNames,
                        participants.size(),
                        respondedCount,
                        top.menu,
                        alternatives,
                        canFinishEarly
                );
            }
        }

        // Case C: 단일 최고점 메뉴 폴백
        String reason = (respondedCount <= 1)
                ? "선택하신 취향을 바탕으로 가장 잘 맞는 '" + top.menu.getName() + "'을(를) 추천합니다."
                : (top.superLikeCount > 0
                        ? String.format(
                                "슈퍼 좋아요를 포함해 가장 높은 그룹 합의 점수를 받은 '%s' (좋아요 %d / 싫어요 %d)을(를) 추천합니다.",
                                top.menu.getName(), top.likeCount, top.dislikeCount
                        )
                        : String.format(
                                "가장 높은 그룹 합의 점수를 받은 '%s' (좋아요 %d / 싫어요 %d)을(를) 추천합니다.",
                                top.menu.getName(), top.likeCount, top.dislikeCount
                        ));
        return new EvaluationOutcome(
                "COMPROMISE",
                reason,
                top.menu.getSearchKeyword(),
                firstVenueType(top.menu),
                List.of(top.menu.getName()),
                participants.size(),
                respondedCount,
                top.menu,
                alternatives,
                canFinishEarly
        );
    }

    private String buildAlternativeReason(MenuScore ms, int respondedCount) {
        String name = ms.menu.getName();
        if (respondedCount <= 1) {
            if (ms.likeCount > 0) {
                return "'" + name + "'에 좋아요를 눌렀습니다.";
            }
            return "선택하신 취향을 바탕으로 추천하는 차선 메뉴입니다.";
        }
        if (ms.likeCount == respondedCount && ms.dislikeCount == 0) {
            return "참여자 전원(" + respondedCount + "명)이 '" + name + "'에 좋아요를 눌렀습니다.";
        }
        if (ms.likeCount > 0) {
            return String.format(
                    "참여자 %d명 중 %d명이 '%s'에 좋아요를 눌렀습니다. (싫어요 %d명)",
                    respondedCount, ms.likeCount, name, ms.dislikeCount
            );
        }
        return String.format(
                "좋아요는 없었지만 그룹 취향 점수가 높은 차선 후보입니다. (싫어요 %d명)",
                ms.dislikeCount
        );
    }

    private String firstVenueType(Menu menu) {
        if (menu == null) {
            return null;
        }
        List<String> venues = splitCsv(menu.getVenueTypes());
        return venues.isEmpty() ? menu.getCategory() : venues.get(0);
    }

    private VenueMatch findCommonVenueType(
            Map<String, List<SwipeResponse>> byParticipant,
            Map<Long, Menu> allMenuMap
    ) {
        List<Set<String>> participantVenueSets = new ArrayList<>();

        for (List<SwipeResponse> list : byParticipant.values()) {
            Set<String> venues = new HashSet<>();
            for (SwipeResponse r : list) {
                if (!r.isLiked()) {
                    continue;
                }
                Menu menu = allMenuMap.get(r.getMenuId());
                if (menu == null) {
                    continue;
                }
                venues.addAll(splitCsv(menu.getVenueTypes()));
            }
            if (!venues.isEmpty()) {
                participantVenueSets.add(venues);
            }
        }

        int totalLikedParticipants = participantVenueSets.size();
        if (totalLikedParticipants < 2) {
            return null;
        }

        Map<String, Integer> venueCounts = new HashMap<>();
        for (Set<String> venues : participantVenueSets) {
            for (String v : venues) {
                venueCounts.merge(v, 1, Integer::sum);
            }
        }

        int maxCount = venueCounts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        // 2명이면 2명 전원, 3명이면 2명+, 4명이면 3명+ 이상 겹칠 때만 통합 식당 추천
        if (maxCount < 2 || maxCount * 2 <= totalLikedParticipants) {
            return null;
        }

        String chosenVenue = venueCounts.entrySet().stream()
                .filter(e -> e.getValue() == maxCount)
                .map(Map.Entry::getKey)
                .min(Comparator.comparingInt(v -> {
                    int idx = VENUE_SPECIFICITY_ORDER.indexOf(v);
                    return idx == -1 ? Integer.MAX_VALUE : idx;
                }))
                .orElse(null);

        if (chosenVenue == null) {
            return null;
        }

        List<String> matchedNames = new ArrayList<>();
        for (List<SwipeResponse> list : byParticipant.values()) {
            for (SwipeResponse r : list) {
                if (!r.isLiked()) {
                    continue;
                }
                Menu menu = allMenuMap.get(r.getMenuId());
                if (menu != null && splitCsv(menu.getVenueTypes()).contains(chosenVenue)) {
                    if (!matchedNames.contains(menu.getName())) {
                        matchedNames.add(menu.getName());
                    }
                    break;
                }
            }
        }

        String searchKeyword = VENUE_SEARCH_KEYWORDS.getOrDefault(chosenVenue, chosenVenue);
        return new VenueMatch(chosenVenue, searchKeyword, matchedNames, maxCount, totalLikedParticipants);
    }

    // ==================== 헬퍼 메서드 ====================

    private SessionStatusResponse buildStatusResponse(GroupSession session) {
        String sessionId = session.getSessionId();
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        List<SwipeResponse> allResponses = swipeResponseRepository.findBySessionId(sessionId);

        Map<Integer, Integer> roundCardCounts = new HashMap<>();
        for (int r = 1; r <= Math.max(MAX_ROUNDS, session.getCurrentRound()); r++) {
            roundCardCounts.put(r, roundCardRepository.findBySessionIdAndRoundOrderByCardOrderAsc(sessionId, r).size());
        }

        Map<String, Map<Integer, Long>> countsByParticipantAndRound = new HashMap<>();
        Set<String> superLikedParticipants = new HashSet<>();
        for (SwipeResponse r : allResponses) {
            countsByParticipantAndRound
                    .computeIfAbsent(r.getParticipantId(), k -> new HashMap<>())
                    .merge(r.getRound(), 1L, Long::sum);
            if (r.isSuperLiked()) {
                superLikedParticipants.add(r.getParticipantId());
            }
        }

        int currentRoundDoneCount = 0;
        List<ParticipantSummary> summaries = new ArrayList<>();
        for (SessionParticipant p : participants) {
            Map<Integer, Long> perRound = countsByParticipantAndRound.getOrDefault(p.getParticipantId(), Map.of());
            boolean r1Done = isRoundDone(perRound, roundCardCounts, 1);
            boolean r2Done = isRoundDone(perRound, roundCardCounts, 2);
            boolean r3Done = isRoundDone(perRound, roundCardCounts, 3);

            boolean currentDone = switch (session.getCurrentRound()) {
                case 1 -> r1Done;
                case 2 -> r2Done;
                case 3 -> r3Done;
                default -> isRoundDone(perRound, roundCardCounts, session.getCurrentRound());
            };
            if (session.getStatus() == Status.DONE && participants.size() == 1
                    && allResponses.stream().anyMatch(r -> r.getParticipantId().equals(p.getParticipantId())
                            && r.isSuperLiked() && r.getRound() == session.getCurrentRound()
                            && r.getMenuId().equals(session.getFinalMenuId()))) {
                currentDone = true;
            }
            if (currentDone) {
                currentRoundDoneCount++;
            }

            summaries.add(new ParticipantSummary(
                    p.getParticipantId(),
                    p.getNickname(),
                    splitCsv(p.getAllergens()),
                    p.getParticipantId().equals(session.getHostParticipantId()),
                    r1Done,
                    r2Done,
                    r3Done,
                    currentDone,
                    p.getAgreedProposalId(),
                    superLikedParticipants.contains(p.getParticipantId())
            ));
        }

        return new SessionStatusResponse(
                session.getSessionId(),
                session.getInviteCode(),
                session.getStatus().name(),
                session.getCurrentRound(),
                session.getHostParticipantId(),
                participants.size(),
                currentRoundDoneCount,
                summaries,
                session.getFinalMenuId(),
                session.getFinalSearchKeyword(),
                session.getMatchType(),
                session.getLocationQuery(), session.getLat(), session.getLng(), session.getRadiusMeters(),
                Boolean.TRUE.equals(session.getSearchApproved()),
                session.getProposalMenuId() == null ? null : menuRepository.findById(session.getProposalMenuId())
                        .map(menu -> toDto(menu, "아직 평가하지 않은 절충 메뉴")).orElse(null)
        );
    }

    private boolean isRoundDone(Map<Integer, Long> perRound, Map<Integer, Integer> roundCardCounts, int round) {
        int required = roundCardCounts.getOrDefault(round, 0);
        return required > 0 && perRound.getOrDefault(round, 0L) >= required;
    }

    private boolean isAllParticipantsDoneForRound(String sessionId, int round, int requiredCards) {
        if (requiredCards <= 0) {
            return false;
        }
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        if (participants.isEmpty()) {
            return false;
        }
        Map<String, Long> submittedCounts = swipeResponseRepository.findBySessionIdAndRound(sessionId, round)
                .stream()
                .collect(Collectors.groupingBy(SwipeResponse::getParticipantId, Collectors.counting()));

        for (SessionParticipant p : participants) {
            if (submittedCounts.getOrDefault(p.getParticipantId(), 0L) < requiredCards) {
                return false;
            }
        }
        return true;
    }

    private void validateHost(GroupSession session, HostActionRequest request) {
        if (request == null || request.participantId() == null ||
                !request.participantId().equals(session.getHostParticipantId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "방장만 실행할 수 있습니다.");
        }
        validateParticipant(session.getSessionId(), request.participantId(), request.actionToken());
    }

    private SessionParticipant validateParticipant(String id, String participantId, String token) {
        SessionParticipant p = participantRepository.findBySessionIdAndParticipantId(id, participantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "참여자가 아닙니다."));
        if (token == null || p.getActionToken() == null || !p.getActionToken().equals(token))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "참여 권한이 만료되었습니다. 새 방으로 참여해 주세요.");
        return p;
    }

    private GroupSession findSessionOrThrow(String sessionId) {
        return groupSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 세션입니다: " + sessionId));
    }

    private Set<String> collectGroupAllergens(String sessionId) {
        Set<String> result = new LinkedHashSet<>();
        for (SessionParticipant p : participantRepository.findBySessionId(sessionId)) {
            result.addAll(splitCsv(p.getAllergens()));
        }
        return result;
    }

    private boolean isSafe(Menu menu, Set<String> restrictedAllergens) {
        if (restrictedAllergens.isEmpty()) {
            return true;
        }
        for (String a : splitCsv(menu.getAllergens())) {
            if (restrictedAllergens.contains(a)) {
                return false;
            }
        }
        return true;
    }

    private Set<String> extractFeatures(Menu menu) {
        Set<String> features = new LinkedHashSet<>();
        features.add("cat:" + menu.getCategory());
        features.add("carb:" + menu.getCarbType());
        features.add("cook:" + menu.getCooking());
        for (String t : splitCsv(menu.getTastes())) {
            features.add("taste:" + t);
        }
        for (String ing : splitCsv(menu.getIngredients())) {
            features.add("ing:" + ing);
        }
        return features;
    }

    private int countNewFeatures(Menu menu, Set<String> coveredFeatures) {
        int count = 0;
        for (String f : extractFeatures(menu)) {
            if (!coveredFeatures.contains(f)) {
                count++;
            }
        }
        return count;
    }

    private MenuCardDto toDto(Menu menu, String reason) {
        return new MenuCardDto(
                menu.getId(),
                menu.getName(),
                menu.getCategory(),
                menu.getCarbType(),
                splitCsv(menu.getTastes()),
                splitCsv(menu.getIngredients()),
                menu.getCooking(),
                splitCsv(menu.getAllergens()),
                splitCsv(menu.getVenueTypes()),
                menu.getSearchKeyword(),
                menu.getImageUrl(),
                reason
        );
    }

    private List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private String joinCsv(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        return values.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining(","));
    }

    private record SelectedCard(Menu menu, String reason) {
    }

    private record MenuScore(Menu menu, double score, int likeCount, int dislikeCount, int superLikeCount, double tagAffinity) {
    }

    private record VenueMatch(String venueType, String searchKeyword, List<String> matchedMenuNames, int matchedParticipants, int totalLikedParticipants) {
    }

    private record EvaluationOutcome(
            String matchType,
            String reason,
            String searchKeyword,
            String recommendedVenueType,
            List<String> matchedMenuNames,
            int totalParticipants,
            int respondedParticipants,
            Menu recommendedMenu,
            List<SelectedCard> alternatives,
            boolean canFinishEarly
    ) {
    }
}
