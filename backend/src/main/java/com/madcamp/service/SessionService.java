package com.madcamp.service;

import com.madcamp.dto.SessionDtos.CardsResponse;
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
import com.madcamp.entity.Menu;
import com.madcamp.entity.SessionParticipant;
import com.madcamp.entity.SwipeResponse;
import com.madcamp.repository.GroupSessionRepository;
import com.madcamp.repository.MenuRepository;
import com.madcamp.repository.SessionParticipantRepository;
import com.madcamp.repository.SwipeResponseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SessionService {

    private static final List<String> CATEGORIES = List.of("한식", "중식", "일식", "양식", "분식");

    private final GroupSessionRepository groupSessionRepository;
    private final SessionParticipantRepository participantRepository;
    private final MenuRepository menuRepository;
    private final SwipeResponseRepository swipeResponseRepository;

    @Transactional
    public SessionCreateResponse createSession() {
        String sessionId;
        do {
            sessionId = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        } while (groupSessionRepository.existsById(sessionId));

        GroupSession session = new GroupSession(sessionId);
        groupSessionRepository.save(session);
        return new SessionCreateResponse(session.getSessionId(), session.getStatus().name());
    }

    @Transactional(readOnly = true)
    public SessionStatusResponse getSessionStatus(String sessionId) {
        GroupSession session = findSessionOrThrow(sessionId);
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        List<SwipeResponse> responses = swipeResponseRepository.findBySessionId(sessionId);

        Map<String, Set<Integer>> roundsByParticipant = new HashMap<>();
        for (SwipeResponse r : responses) {
            roundsByParticipant
                    .computeIfAbsent(r.getParticipantId(), k -> new HashSet<>())
                    .add(r.getRound());
        }

        List<ParticipantSummary> summaries = participants.stream()
                .map(p -> {
                    Set<Integer> rounds = roundsByParticipant.getOrDefault(p.getParticipantId(), Set.of());
                    return new ParticipantSummary(
                            p.getParticipantId(),
                            p.getNickname(),
                            splitCsv(p.getAllergens()),
                            rounds.contains(1),
                            rounds.contains(2)
                    );
                })
                .toList();

        return new SessionStatusResponse(
                session.getSessionId(),
                session.getStatus().name(),
                summaries.size(),
                summaries,
                session.getFinalMenuId()
        );
    }

    @Transactional
    public JoinResponse joinSession(String sessionId, JoinRequest request) {
        findSessionOrThrow(sessionId);
        if (request == null || request.nickname() == null || request.nickname().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "닉네임은 필수입니다.");
        }

        String nickname = request.nickname().trim();
        String allergensCsv = joinCsv(request.allergens());

        SessionParticipant participant;
        if (request.participantId() != null && !request.participantId().isBlank()) {
            String pid = request.participantId().trim();
            participant = participantRepository.findBySessionIdAndParticipantId(sessionId, pid)
                    .map(existing -> {
                        existing.updateInfo(nickname, allergensCsv);
                        return existing;
                    })
                    .orElseGet(() -> participantRepository.save(
                            new SessionParticipant(sessionId, pid, nickname, allergensCsv)
                    ));
        } else {
            String newPid = UUID.randomUUID().toString();
            participant = participantRepository.save(
                    new SessionParticipant(sessionId, newPid, nickname, allergensCsv)
            );
        }

        return new JoinResponse(
                sessionId,
                participant.getParticipantId(),
                participant.getNickname(),
                splitCsv(participant.getAllergens())
        );
    }

    @Transactional
    public CardsResponse getCards(String sessionId, int round) {
        GroupSession session = findSessionOrThrow(sessionId);
        if (round != 1 && round != 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "round는 1 또는 2만 가능합니다.");
        }

        Set<String> restrictedAllergens = collectGroupAllergens(sessionId);
        List<Menu> safeMenus = menuRepository.findAll().stream()
                .filter(menu -> isSafe(menu, restrictedAllergens))
                .toList();

        List<MenuCardDto> cards;
        if (round == 1) {
            cards = selectRound1Cards(sessionId, safeMenus);
            if (session.getStatus() == GroupSession.Status.WAITING) {
                session.changeStatus(GroupSession.Status.ROUND1);
            }
        } else {
            cards = selectRound2Cards(sessionId, safeMenus);
            if (session.getStatus() != GroupSession.Status.DONE) {
                session.changeStatus(GroupSession.Status.ROUND2);
            }
        }

        return new CardsResponse(sessionId, round, new ArrayList<>(restrictedAllergens), cards);
    }

    @Transactional
    public SwipeBatchResponse submitSwipes(String sessionId, SwipeBatchRequest request) {
        findSessionOrThrow(sessionId);
        if (request == null || request.participantId() == null || request.participantId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "participantId는 필수입니다.");
        }
        if (request.round() != 1 && request.round() != 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "round는 1 또는 2만 가능합니다.");
        }
        if (request.responses() == null || request.responses().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "스와이프 응답이 비어 있습니다.");
        }

        String participantId = request.participantId().trim();
        participantRepository.findBySessionIdAndParticipantId(sessionId, participantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션에 참여하지 않은 사용자입니다."));

        Set<Long> validMenuIds = menuRepository.findAll().stream()
                .map(Menu::getId)
                .collect(Collectors.toSet());

        Map<Long, SwipeResponse> existingMap = new HashMap<>();
        for (SwipeResponse existing : swipeResponseRepository.findBySessionIdAndParticipantId(sessionId, participantId)) {
            existingMap.put(existing.getMenuId(), existing);
        }

        List<SwipeResponse> toSave = new ArrayList<>();
        for (SwipeItem item : request.responses()) {
            if (item == null || item.menuId() == null || !validMenuIds.contains(item.menuId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "존재하지 않는 menuId가 포함되어 있습니다.");
            }
            SwipeResponse existing = existingMap.get(item.menuId());
            if (existing != null) {
                existing.updateLiked(request.round(), item.liked());
                toSave.add(existing);
            } else {
                SwipeResponse created = new SwipeResponse(sessionId, participantId, item.menuId(), request.round(), item.liked());
                existingMap.put(item.menuId(), created);
                toSave.add(created);
            }
        }

        swipeResponseRepository.saveAll(toSave);
        return new SwipeBatchResponse(sessionId, participantId, request.round(), toSave.size());
    }

    @Transactional(readOnly = true)
    public ResultResponse getResult(String sessionId) {
        findSessionOrThrow(sessionId);
        List<SessionParticipant> participants = participantRepository.findBySessionId(sessionId);
        List<SwipeResponse> responses = swipeResponseRepository.findBySessionId(sessionId);

        if (responses.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "아직 스와이프 응답이 없습니다.");
        }

        Set<String> restrictedAllergens = collectGroupAllergens(sessionId);
        List<Menu> allMenus = menuRepository.findAll();
        Map<Long, Menu> menuById = allMenus.stream().collect(Collectors.toMap(Menu::getId, m -> m));

        Set<String> respondedParticipants = new LinkedHashSet<>();
        Set<Long> evaluatedMenuIds = new HashSet<>();
        Set<Long> dislikedMenuIds = new HashSet<>();
        Map<Long, Set<String>> likesByMenu = new HashMap<>();
        Map<String, Map<String, Integer>> featureNetByParticipant = new HashMap<>();

        for (SwipeResponse r : responses) {
            respondedParticipants.add(r.getParticipantId());
            evaluatedMenuIds.add(r.getMenuId());

            if (r.isLiked()) {
                likesByMenu.computeIfAbsent(r.getMenuId(), k -> new HashSet<>()).add(r.getParticipantId());
            } else {
                dislikedMenuIds.add(r.getMenuId());
            }

            Menu menu = menuById.get(r.getMenuId());
            if (menu != null) {
                Map<String, Integer> featureNet = featureNetByParticipant
                        .computeIfAbsent(r.getParticipantId(), k -> new HashMap<>());
                int delta = r.isLiked() ? 1 : -1;
                for (String feature : extractFeatures(menu)) {
                    featureNet.merge(feature, delta, Integer::sum);
                }
            }
        }

        int totalParticipants = participants.isEmpty() ? respondedParticipants.size() : participants.size();
        int respondedCount = respondedParticipants.size();

        Comparator<Menu> fairRankComparator = (a, b) -> {
            int minA = minParticipantScore(a, respondedParticipants, featureNetByParticipant);
            int minB = minParticipantScore(b, respondedParticipants, featureNetByParticipant);
            if (minA != minB) {
                return Integer.compare(minB, minA);
            }
            int sumA = totalParticipantScore(a, respondedParticipants, featureNetByParticipant);
            int sumB = totalParticipantScore(b, respondedParticipants, featureNetByParticipant);
            if (sumA != sumB) {
                return Integer.compare(sumB, sumA);
            }
            return Long.compare(a.getId(), b.getId());
        };

        List<Menu> unanimousMenus = allMenus.stream()
                .filter(m -> isSafe(m, restrictedAllergens))
                .filter(m -> evaluatedMenuIds.contains(m.getId()))
                .filter(m -> !dislikedMenuIds.contains(m.getId()))
                .filter(m -> likesByMenu.getOrDefault(m.getId(), Set.of()).size() == respondedCount)
                .sorted(fairRankComparator)
                .toList();

        if (!unanimousMenus.isEmpty()) {
            MenuCardDto best = toDto(unanimousMenus.get(0), "전원 O 공통 선호");
            List<MenuCardDto> alternatives = unanimousMenus.stream()
                    .skip(1)
                    .limit(3)
                    .map(m -> toDto(m, "전원 O 후보"))
                    .toList();
            return new ResultResponse(
                    sessionId,
                    "UNANIMOUS",
                    "참여자 전원이 O를 선택한 공통 선호 메뉴를 최저 선호도·총점 순으로 선정했습니다.",
                    totalParticipants,
                    respondedCount,
                    new ArrayList<>(restrictedAllergens),
                    best,
                    alternatives
            );
        }

        List<Menu> compromiseMenus = allMenus.stream()
                .filter(m -> isSafe(m, restrictedAllergens))
                .filter(m -> !evaluatedMenuIds.contains(m.getId()))
                .sorted(fairRankComparator)
                .toList();

        if (!compromiseMenus.isEmpty()) {
            MenuCardDto best = toDto(compromiseMenus.get(0), "미평가 절충안");
            List<MenuCardDto> alternatives = compromiseMenus.stream()
                    .skip(1)
                    .limit(2)
                    .map(m -> toDto(m, "미평가 절충 후보"))
                    .toList();
            return new ResultResponse(
                    sessionId,
                    "COMPROMISE",
                    "전원 O 메뉴가 없어 알레르기·비선호를 피한 미평가 메뉴 중 최저 선호도가 가장 높은 절충안을 제시합니다.",
                    totalParticipants,
                    respondedCount,
                    new ArrayList<>(restrictedAllergens),
                    best,
                    alternatives
            );
        }

        return new ResultResponse(
                sessionId,
                "NO_MATCH",
                "알레르기 및 비선호 조건을 모두 만족하는 메뉴가 없습니다. 각자 주문할 수 있는 장소를 탐색해 보세요.",
                totalParticipants,
                respondedCount,
                new ArrayList<>(restrictedAllergens),
                null,
                List.of()
        );
    }

    private List<MenuCardDto> selectRound1Cards(String sessionId, List<Menu> safeMenus) {
        List<Menu> shuffled = new ArrayList<>(safeMenus);
        Collections.shuffle(shuffled, new Random(sessionId.hashCode()));

        List<Menu> picked = new ArrayList<>();
        Set<Long> pickedIds = new HashSet<>();
        Set<String> coveredFeatures = new HashSet<>();

        for (String category : CATEGORIES) {
            Menu best = shuffled.stream()
                    .filter(m -> m.getCategory().equals(category))
                    .filter(m -> !pickedIds.contains(m.getId()))
                    .max(Comparator.comparingInt(m -> countNewFeatures(m, coveredFeatures)))
                    .orElse(null);

            if (best != null) {
                picked.add(best);
                pickedIds.add(best.getId());
                coveredFeatures.addAll(extractFeatures(best));
            }
        }

        while (picked.size() < 5) {
            Menu filler = shuffled.stream()
                    .filter(m -> !pickedIds.contains(m.getId()))
                    .max(Comparator.comparingInt(m -> countNewFeatures(m, coveredFeatures)))
                    .orElse(null);
            if (filler == null) {
                break;
            }
            picked.add(filler);
            pickedIds.add(filler.getId());
            coveredFeatures.addAll(extractFeatures(filler));
        }

        return picked.stream()
                .map(m -> toDto(m, "1차 탐색 (분류별 다양성)"))
                .toList();
    }

    private List<MenuCardDto> selectRound2Cards(String sessionId, List<Menu> safeMenus) {
        List<SwipeResponse> round1Responses = swipeResponseRepository.findBySessionIdAndRound(sessionId, 1);
        if (round1Responses.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "1차 스와이프 응답이 아직 없습니다.");
        }

        Map<Long, Menu> menuById = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));

        Set<Long> round1MenuIds = new HashSet<>();
        Map<Long, Integer> likesByMenu = new HashMap<>();
        Map<Long, Integer> dislikesByMenu = new HashMap<>();
        Map<String, Integer> featureNetScore = new HashMap<>();

        for (SwipeResponse r : round1Responses) {
            round1MenuIds.add(r.getMenuId());
            if (r.isLiked()) {
                likesByMenu.merge(r.getMenuId(), 1, Integer::sum);
            } else {
                dislikesByMenu.merge(r.getMenuId(), 1, Integer::sum);
            }
            Menu menu = menuById.get(r.getMenuId());
            if (menu != null) {
                int delta = r.isLiked() ? 1 : -1;
                for (String feature : extractFeatures(menu)) {
                    featureNetScore.merge(feature, delta, Integer::sum);
                }
            }
        }

        Set<String> likedFeatures = new HashSet<>();
        Set<String> dislikedFeatures = new HashSet<>();
        Map<String, Integer> featureSeenCount = new HashMap<>();

        for (Long menuId : round1MenuIds) {
            Menu menu = menuById.get(menuId);
            if (menu == null) {
                continue;
            }
            Set<String> features = extractFeatures(menu);
            for (String f : features) {
                featureSeenCount.merge(f, 1, Integer::sum);
            }

            int likes = likesByMenu.getOrDefault(menuId, 0);
            int dislikes = dislikesByMenu.getOrDefault(menuId, 0);
            if (likes > 0 && dislikes == 0) {
                likedFeatures.addAll(features);
            }
            if (dislikes > 0) {
                dislikedFeatures.addAll(features);
            }
        }

        if (likedFeatures.isEmpty()) {
            for (Long menuId : round1MenuIds) {
                if (likesByMenu.getOrDefault(menuId, 0) > 0 && menuById.containsKey(menuId)) {
                    likedFeatures.addAll(extractFeatures(menuById.get(menuId)));
                }
            }
        }

        List<Menu> remaining = safeMenus.stream()
                .filter(m -> !round1MenuIds.contains(m.getId()))
                .collect(Collectors.toCollection(ArrayList::new));
        Collections.shuffle(remaining, new Random((sessionId + ":R2").hashCode()));

        Map<Menu, String> picked = new LinkedHashMap<>();

        // 1) 공통 선호 확장 (2개)
        for (int i = 0; i < 2; i++) {
            Menu best = remaining.stream()
                    .filter(m -> !picked.containsKey(m))
                    .max(Comparator
                            .comparingInt((Menu m) -> countOverlap(extractFeatures(m), likedFeatures))
                            .thenComparingInt(m -> sumFeatureScore(m, featureNetScore)))
                    .orElse(null);
            if (best != null) {
                picked.put(best, "공통 선호 확장");
            }
        }

        // 2) 대조·검증 (2개)
        for (int i = 0; i < 2; i++) {
            Menu best = remaining.stream()
                    .filter(m -> !picked.containsKey(m))
                    .max(Comparator
                            .comparingInt((Menu m) -> contrastScore(extractFeatures(m), likedFeatures, dislikedFeatures))
                            .thenComparingInt(m -> countOverlap(extractFeatures(m), dislikedFeatures)))
                    .orElse(null);
            if (best != null) {
                picked.put(best, "대조·검증");
            }
        }

        // 3) 미탐색 특성 (1개)
        while (picked.size() < 5) {
            Menu best = remaining.stream()
                    .filter(m -> !picked.containsKey(m))
                    .max(Comparator
                            .comparingInt((Menu m) -> countUnseenFeatures(m, featureSeenCount))
                            .thenComparingInt(m -> sumFeatureScore(m, featureNetScore)))
                    .orElse(null);
            if (best == null) {
                break;
            }
            picked.put(best, "미탐색 특성");
        }

        return picked.entrySet().stream()
                .map(entry -> toDto(entry.getKey(), entry.getValue()))
                .toList();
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
        for (String allergen : splitCsv(menu.getAllergens())) {
            if (restrictedAllergens.contains(allergen)) {
                return false;
            }
        }
        return true;
    }

    private Set<String> extractFeatures(Menu menu) {
        Set<String> features = new HashSet<>();
        features.add("CAT:" + menu.getCategory());
        features.add("CARB:" + menu.getCarbType());
        features.add("COOK:" + menu.getCooking());
        for (String taste : splitCsv(menu.getTastes())) {
            features.add("TASTE:" + taste);
        }
        for (String ing : splitCsv(menu.getIngredients())) {
            features.add("ING:" + ing);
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

    private int countOverlap(Set<String> a, Set<String> b) {
        int count = 0;
        for (String f : a) {
            if (b.contains(f)) {
                count++;
            }
        }
        return count;
    }

    private int contrastScore(Set<String> features, Set<String> liked, Set<String> disliked) {
        int likeOverlap = countOverlap(features, liked);
        int dislikeOverlap = countOverlap(features, disliked);
        int bothBonus = (likeOverlap > 0 && dislikeOverlap > 0) ? 100 : 0;
        return bothBonus + Math.min(likeOverlap, dislikeOverlap) * 10 + likeOverlap + dislikeOverlap;
    }

    private int countUnseenFeatures(Menu menu, Map<String, Integer> featureSeenCount) {
        int count = 0;
        for (String f : extractFeatures(menu)) {
            if (featureSeenCount.getOrDefault(f, 0) == 0) {
                count++;
            }
        }
        return count;
    }

    private int sumFeatureScore(Menu menu, Map<String, Integer> featureNetScore) {
        int score = 0;
        for (String f : extractFeatures(menu)) {
            score += featureNetScore.getOrDefault(f, 0);
        }
        return score;
    }

    private int minParticipantScore(Menu menu, Set<String> participants, Map<String, Map<String, Integer>> netMap) {
        Set<String> features = extractFeatures(menu);
        int min = Integer.MAX_VALUE;
        for (String pid : participants) {
            Map<String, Integer> net = netMap.getOrDefault(pid, Map.of());
            int score = 0;
            for (String f : features) {
                score += net.getOrDefault(f, 0);
            }
            if (score < min) {
                min = score;
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    private int totalParticipantScore(Menu menu, Set<String> participants, Map<String, Map<String, Integer>> netMap) {
        Set<String> features = extractFeatures(menu);
        int sum = 0;
        for (String pid : participants) {
            Map<String, Integer> net = netMap.getOrDefault(pid, Map.of());
            for (String f : features) {
                sum += net.getOrDefault(f, 0);
            }
        }
        return sum;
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
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.joining(","));
    }
}