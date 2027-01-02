package com.madcamp.service;

import com.madcamp.dto.SessionDtos.MenuCardDto;
import com.madcamp.dto.SessionDtos.SwipeItem;
import com.madcamp.dto.TasteDtos.TasteCardsResponse;
import com.madcamp.dto.TasteDtos.TasteProfileResponse;
import com.madcamp.dto.TasteDtos.TasteSubmitRequest;
import com.madcamp.entity.Menu;
import com.madcamp.entity.UserTasteSwipe;
import com.madcamp.repository.MenuRepository;
import com.madcamp.repository.UserTasteSwipeRepository;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TasteService {

    public static final int TASTE_TEST_CARD_COUNT = 15;
    public static final int PERSONALIZED_MIN_SWIPES = 5;

    private static final List<String> CATEGORIES = List.of("한식", "중식", "일식", "양식", "분식");
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int MAX_HISTORY_PER_USER = 60;
    private static final Set<String> HIDDEN_DISPLAY_TAGS = Set.of("기타", "혼합");

    private static final Set<String> HIGH_POPULARITY_NAMES = Set.of(
            "김치찌개", "제육볶음", "비빔밥", "불고기덮밥", "된장찌개", "순대국밥", "물냉면",
            "짜장면", "짬뽕", "볶음밥", "탕수육",
            "돈까스", "우동", "라멘", "초밥", "규동", "가츠동",
            "파스타", "피자", "햄버거", "리조또",
            "떡볶이", "김밥", "라면", "칼국수", "만두",
            "후라이드치킨", "양념치킨", "간장치킨", "닭강정", "감자탕", "돼지갈비", "갈비찜",
            "중식 볶음밥", "수제버거", "크림파스타", "토마토파스타"
    );

    private static final Set<String> NICHE_NAMES = Set.of(
            "마라탕", "마라샹궈", "훠궈", "곱창", "막창", "포케", "샐러드", "쌀국수", "분짜", "커리"
    );

    private static final Set<String> HEAVY_DINNER_NAMES = Set.of(
            "삼겹살구이", "보쌈", "족발", "소갈비살", "곱창구이", "양꼬치", "바베큐폭립", "닭갈비",
            "후라이드치킨", "양념치킨", "간장치킨", "감자탕", "돼지갈비", "갈비찜", "닭발", "모둠회", "훠궈"
    );

    private final MenuRepository menuRepository;
    private final UserTasteSwipeRepository tasteSwipeRepository;

    @Transactional(readOnly = true)
    public TasteCardsResponse getTasteTestCards(String userKey) {
        List<Menu> allMenus = new ArrayList<>(menuRepository.findAll());
        if (allMenus.isEmpty()) {
            return new TasteCardsResponse(0, List.of());
        }
        Collections.shuffle(allMenus);

        Map<Long, Boolean> latestByMenu = new HashMap<>();
        if (userKey != null && !userKey.isBlank()) {
            for (UserTasteSwipe sw : tasteSwipeRepository.findByUserKeyOrderByCreatedAtDesc(userKey.trim())) {
                latestByMenu.putIfAbsent(sw.getMenuId(), sw.isLiked());
            }
        }
        List<Menu> unseen = allMenus.stream().filter(m -> !latestByMenu.containsKey(m.getId())).toList();
        List<Menu> likedPrev = allMenus.stream().filter(m -> Boolean.TRUE.equals(latestByMenu.get(m.getId()))).toList();
        List<Menu> dislikedPrev = allMenus.stream().filter(m -> Boolean.FALSE.equals(latestByMenu.get(m.getId()))).toList();

        List<Menu> picked = new ArrayList<>();
        Set<Long> usedIds = new HashSet<>();
        Set<String> coveredFeatures = new HashSet<>();
        int targetCount = Math.min(TASTE_TEST_CARD_COUNT, allMenus.size());

        for (List<Menu> pool : List.of(unseen, likedPrev, dislikedPrev)) {
            if (picked.size() >= targetCount || pool.isEmpty()) continue;
            for (int pass = 0; pass < 3 && picked.size() < targetCount; pass++) {
                for (String category : CATEGORIES) {
                    if (picked.size() >= targetCount) break;
                    Optional<Menu> best = pool.stream()
                            .filter(m -> !usedIds.contains(m.getId()) && category.equals(m.getCategory()))
                            .max(Comparator.comparingInt(m -> countNewFeatures(m, coveredFeatures)));
                    if (best.isPresent()) {
                        Menu m = best.get();
                        picked.add(m);
                        usedIds.add(m.getId());
                        coveredFeatures.addAll(extractFeatures(m));
                    }
                }
            }
            while (picked.size() < targetCount) {
                Optional<Menu> best = pool.stream()
                        .filter(m -> !usedIds.contains(m.getId()))
                        .max(Comparator.comparingInt(m -> countNewFeatures(m, coveredFeatures)));
                if (best.isEmpty()) break;
                Menu m = best.get();
                picked.add(m);
                usedIds.add(m.getId());
                coveredFeatures.addAll(extractFeatures(m));
            }
        }

        List<MenuCardDto> cards = picked.stream()
                .map(m -> toCardDto(m, "내 취향 탐색 카드"))
                .toList();
        return new TasteCardsResponse(cards.size(), cards);
    }

    @Transactional
    public TasteProfileResponse submitTasteTest(TasteSubmitRequest request) {
        if (request == null || request.userKey() == null || request.userKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userKey가 필요합니다.");
        }
        if (request.responses() == null || request.responses().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "응답 목록이 비어 있습니다.");
        }
        String cleanKey = request.userKey().trim();
        recordSwipesInternal(cleanKey, request.responses(), "TASTE_TEST");
        return getProfile(cleanKey);
    }

    @Transactional
    public void recordSessionSwipes(String userKey, List<SwipeItem> items) {
        if (userKey == null || userKey.isBlank() || items == null || items.isEmpty()) {
            return;
        }
        recordSwipesInternal(userKey.trim(), items, "SESSION");
    }

    private void recordSwipesInternal(String userKey, List<SwipeItem> items, String source) {
        Set<Long> validMenuIds = menuRepository.findAll().stream()
                .map(Menu::getId)
                .collect(Collectors.toSet());
        List<UserTasteSwipe> toSave = new ArrayList<>();
        for (SwipeItem item : items) {
            if (item == null || item.menuId() == null || !validMenuIds.contains(item.menuId())) {
                continue;
            }
            toSave.add(new UserTasteSwipe(userKey, item.menuId(), item.liked(), source));
        }
        if (!toSave.isEmpty()) {
            tasteSwipeRepository.saveAll(toSave);
        }
    }

    @Transactional(readOnly = true)
    public TasteProfileResponse getProfile(String userKey) {
        if (userKey == null || userKey.isBlank()) {
            return emptyProfile("");
        }
        String cleanKey = userKey.trim();
        List<UserTasteSwipe> history = tasteSwipeRepository.findByUserKeyOrderByCreatedAtDesc(cleanKey);
        if (history.isEmpty()) {
            return emptyProfile(cleanKey);
        }

        Map<Long, Menu> allMenuMap = menuRepository.findAll().stream()
                .collect(Collectors.toMap(Menu::getId, m -> m));
        Map<String, Double> featureScores = computeSingleUserFeatureScores(history, allMenuMap);

        int totalSwipes = history.size();
        boolean personalized = totalSwipes >= PERSONALIZED_MIN_SWIPES;

        List<String> topTags = featureScores.entrySet().stream()
                .filter(e -> e.getValue() > 0.15)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> stripPrefix(e.getKey()))
                .filter(tag -> !tag.isBlank() && !HIDDEN_DISPLAY_TAGS.contains(tag))
                .distinct()
                .limit(3)
                .toList();

        List<String> dislikedTags = featureScores.entrySet().stream()
                .filter(e -> e.getValue() < -0.20)
                .sorted(Map.Entry.comparingByValue())
                .map(e -> stripPrefix(e.getKey()))
                .filter(tag -> !tag.isBlank() && !HIDDEN_DISPLAY_TAGS.contains(tag))
                .distinct()
                .limit(2)
                .toList();

        String tasteType = deriveTasteType(featureScores);
        String summary = buildSummary(topTags, dislikedTags);
        String badgeText = personalized
                ? "이전 취향 반영 · 현재 입맛: " + tasteType
                : "취향 데이터 수집 중 (" + totalSwipes + "/" + PERSONALIZED_MIN_SWIPES + ")";

        return new TasteProfileResponse(
                cleanKey, totalSwipes, personalized, tasteType, summary, topTags, dislikedTags, badgeText
        );
    }

    public GroupPastProfile buildGroupPastProfile(List<String> userKeys, Map<Long, Menu> allMenuMap) {
        return combinePastProfiles(buildIndividualPastProfiles(userKeys, allMenuMap));
    }

    // 한 번의 일괄 조회로 그룹 평균과 개별 취향을 모두 계산할 수 있도록 분리한다.
    Map<String, UserPastProfile> buildIndividualPastProfiles(List<String> userKeys, Map<Long, Menu> allMenuMap) {
        List<String> cleanKeys = userKeys == null ? List.of() : userKeys.stream()
                .filter(k -> k != null && !k.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (cleanKeys.isEmpty()) return Map.of();

        List<UserTasteSwipe> allHistory = tasteSwipeRepository.findByUserKeyInOrderByCreatedAtDesc(cleanKeys);
        Map<String, List<UserTasteSwipe>> byUser = allHistory.stream()
                .collect(Collectors.groupingBy(UserTasteSwipe::getUserKey));
        Map<String, UserPastProfile> profiles = new LinkedHashMap<>();

        for (String key : cleanKeys) {
            List<UserTasteSwipe> history = byUser.getOrDefault(key, List.of());
            if (history.isEmpty()) continue;
            double effectiveSwipes = 0.0;
            int seen = 0;
            for (UserTasteSwipe sw : history) {
                if (++seen > MAX_HISTORY_PER_USER) break;
                effectiveSwipes += "SESSION".equals(sw.getSource()) ? 0.35 : 1.0;
            }
            profiles.put(key, new UserPastProfile((int) Math.round(effectiveSwipes),
                    computeSingleUserFeatureScores(history, allMenuMap)));
        }
        return profiles;
    }

    static GroupPastProfile combinePastProfiles(Map<String, UserPastProfile> profiles) {
        if (profiles.isEmpty()) return new GroupPastProfile(0, Map.of());

        int totalSwipesSum = 0;
        Map<String, Double> featureSums = new HashMap<>();
        for (UserPastProfile profile : profiles.values()) {
            totalSwipesSum += profile.effectiveSwipes();
            profile.featureScores().forEach((feature, value) -> featureSums.merge(feature, value, Double::sum));
        }
        featureSums.replaceAll((feature, sum) -> clamp(sum / profiles.size(), -1.0, 1.0));
        return new GroupPastProfile(totalSwipesSum / profiles.size(), featureSums);
    }

    record UserPastProfile(int effectiveSwipes, Map<String, Double> featureScores) {
    }

    public Map<Long, long[]> loadGlobalFeedbackMap() {
        Map<Long, long[]> map = new HashMap<>();
        for (Object[] row : tasteSwipeRepository.countGlobalFeedbackByMenu()) {
            if (row[0] == null) continue;
            Long menuId = ((Number) row[0]).longValue();
            boolean liked = Boolean.TRUE.equals(row[1]);
            long cnt = ((Number) row[2]).longValue();
            long[] pair = map.computeIfAbsent(menuId, k -> new long[2]);
            if (liked) pair[0] += cnt;
            else pair[1] += cnt;
        }
        return map;
    }

    public double scoreMenu(
            Menu menu,
            int avgPastSwipes,
            int currentSessionSwipesPerUser,
            Map<String, Double> nowFeatureScores,
            Map<String, Double> pastFeatureScores,
            LocalTime nowKst
    ) {
        return scoreMenu(menu, avgPastSwipes, currentSessionSwipesPerUser, nowFeatureScores, pastFeatureScores, nowKst, loadGlobalFeedbackMap());
    }

    public double scoreMenu(
            Menu menu,
            int avgPastSwipes,
            int currentSessionSwipesPerUser,
            Map<String, Double> nowFeatureScores,
            Map<String, Double> pastFeatureScores,
            LocalTime nowKst,
            Map<Long, long[]> feedbackMap
    ) {
        double sBase = basePopularityScore(menu, feedbackMap);
        double sNow = averageFeatureScore(menu, nowFeatureScores);
        double sPast = averageFeatureScore(menu, pastFeatureScores);
        double sTime = timeSlotBonus(menu, nowKst != null ? nowKst : LocalTime.now(KST));

        double rBase = 0.25;
        double rTime = 0.25;
        double rPast = 0.62 * (avgPastSwipes / (avgPastSwipes + 6.0));
        double rNow = 0.88 * (currentSessionSwipesPerUser / (currentSessionSwipesPerUser + 2.5));
        double total = rBase + rTime + rPast + rNow;

        double wBase = rBase / total;
        double wTime = rTime / total;
        double wPast = rPast / total;
        double wNow = rNow / total;

        return (wBase * sBase) + (wTime * sTime) + (wNow * sNow) + (wPast * sPast);
    }

    public double basePopularityScore(Menu menu) {
        return basePopularityScore(menu, loadGlobalFeedbackMap());
    }

    public double basePopularityScore(Menu menu, Map<Long, long[]> feedbackMap) {
        String name = menu.getName();
        double prior = HIGH_POPULARITY_NAMES.contains(name) ? 0.75
                : (NICHE_NAMES.contains(name) ? 0.45 : 0.60);
        long[] pair = (menu.getId() != null && feedbackMap != null) ? feedbackMap.get(menu.getId()) : null;
        long likes = pair != null ? pair[0] : 0L;
        long dislikes = pair != null ? pair[1] : 0L;
        double up = 0.20 * (likes / (likes + 8.0));
        double down = 0.55 * (dislikes / (dislikes + 4.0));
        return clamp(prior + up - down, 0.10, 0.95);
    }

    public double timeSlotBonus(Menu menu, LocalTime time) {
        int hour = time.getHour();
        boolean heavyDinner = isHeavyDinnerMenu(menu);

        if (hour >= 11 && hour < 15) return heavyDinner ? -0.80 : 0.60;
        if (hour >= 17 && hour < 22) return heavyDinner ? 0.60 : 0.20;
        if (hour >= 22 || hour < 4) {
            boolean lateNoodle = Set.of("라멘", "츠케멘", "우동", "짬뽕", "짜장면", "마라탕", "칼국수").contains(menu.getName());
            if (heavyDinner || "분식".equals(menu.getCategory()) || lateNoodle) {
                return 0.60;
            }
        }
        return 0.0;
    }

    private boolean isHeavyDinnerMenu(Menu menu) {
        return HEAVY_DINNER_NAMES.contains(menu.getName());
    }

    private Map<String, Double> computeSingleUserFeatureScores(
            List<UserTasteSwipe> historyDesc,
            Map<Long, Menu> allMenuMap
    ) {
        Map<Long, UserTasteSwipe> latestByMenu = new LinkedHashMap<>();
        for (UserTasteSwipe sw : historyDesc) {
            latestByMenu.putIfAbsent(sw.getMenuId(), sw);
            if (latestByMenu.size() >= MAX_HISTORY_PER_USER) break;
        }

        long dislikeCount = latestByMenu.values().stream().filter(sw -> !sw.isLiked()).count();
        double xRate = latestByMenu.isEmpty() ? 0.0 : (double) dislikeCount / latestByMenu.size();
        double dislikePenalty = 1.2 * (1.0 - xRate * 0.5);

        Map<String, Double> sumMap = new HashMap<>();
        Map<String, Double> weightMap = new HashMap<>();

        for (UserTasteSwipe sw : latestByMenu.values()) {
            Menu menu = allMenuMap.get(sw.getMenuId());
            if (menu == null) continue;
            double srcWeight = "SESSION".equals(sw.getSource()) ? 0.35 : 1.0;
            double delta = (sw.isLiked() ? 1.0 : -dislikePenalty) * srcWeight;
            for (String f : extractFeatures(menu)) {
                sumMap.merge(f, delta, Double::sum);
                weightMap.merge(f, srcWeight, Double::sum);
            }
        }

        Map<String, Double> normalized = new HashMap<>();
        for (var entry : sumMap.entrySet()) {
            double w = weightMap.getOrDefault(entry.getKey(), 1.0);
            normalized.put(entry.getKey(), clamp(entry.getValue() / (w + 1.0), -1.0, 1.0));
        }
        return normalized;
    }

    private double averageFeatureScore(Menu menu, Map<String, Double> featureScores) {
        if (featureScores == null || featureScores.isEmpty()) return 0.0;
        Set<String> features = extractFeatures(menu);
        if (features.isEmpty()) return 0.0;
        double sum = 0.0;
        for (String f : features) {
            double v = featureScores.getOrDefault(f, 0.0);
            sum += v;
        }
        return clamp(sum / features.size(), -1.0, 1.0);
    }

    private String deriveTasteType(Map<String, Double> scores) {
        double spicy = scores.getOrDefault("taste:매운맛", 0.0);
        double soup = scores.getOrDefault("cook:국물", 0.0);
        double noodle = scores.getOrDefault("carb:면", 0.0);
        double fry = scores.getOrDefault("cook:튀김", 0.0);
        double meat = Math.max(
                scores.getOrDefault("ing:돼지고기", 0.0),
                Math.max(scores.getOrDefault("ing:소고기", 0.0), scores.getOrDefault("ing:닭고기", 0.0))
        );
        double western = scores.getOrDefault("cat:양식", 0.0);
        double japanese = scores.getOrDefault("cat:일식", 0.0);
        double korean = scores.getOrDefault("cat:한식", 0.0);
        double snack = scores.getOrDefault("cat:분식", 0.0);

        if (spicy > 0.25 && soup > 0.25) return "얼큰한 국물파";
        if (soup > 0.30 && korean > 0.20) return "든든한 국밥파";
        if (noodle > 0.30 && spicy > 0.20) return "화끈한 면치기파";
        if (noodle > 0.30) return "깔끔한 면치기파";
        if (fry > 0.30) return "바삭한 튀김파";
        if (meat > 0.30) return "든든한 고기파";
        if (western > 0.30) return "고소한 양식파";
        if (japanese > 0.30) return "담백한 일식파";
        if (snack > 0.30) return "매콤달콤 분식파";
        if (spicy > 0.25) return "화끈한 매운맛파";
        return "다채로운 미식가";
    }

    private String buildSummary(List<String> topTags, List<String> dislikedTags) {
        if (topTags.isEmpty() && dislikedTags.isEmpty()) {
            return "아직 뚜렷한 편식 없이 골고루 잘 드시는 편이에요.";
        }
        StringBuilder sb = new StringBuilder();
        if (!topTags.isEmpty()) sb.append(String.join(", ", topTags)).append(" 스타일을 선호해요.");
        if (!dislikedTags.isEmpty()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(String.join(", ", dislikedTags)).append(" 계열은 덜 찾는 편이에요.");
        }
        return sb.toString();
    }

    private TasteProfileResponse emptyProfile(String userKey) {
        return new TasteProfileResponse(
                userKey, 0, false, "취향 탐색 전",
                "내 취향 확인하기(15장)를 완료하면 입맛에 맞춰 추천해드려요.",
                List.of(), List.of(), null
        );
    }

    public static Set<String> extractFeatures(Menu menu) {
        Set<String> features = new LinkedHashSet<>();
        features.add("cat:" + menu.getCategory());
        features.add("carb:" + menu.getCarbType());
        features.add("cook:" + menu.getCooking());
        for (String t : splitCsv(menu.getTastes())) features.add("taste:" + t);
        for (String ing : splitCsv(menu.getIngredients())) features.add("ing:" + ing);
        return features;
    }

    public static int countNewFeatures(Menu menu, Set<String> coveredFeatures) {
        int count = 0;
        for (String f : extractFeatures(menu)) {
            if (!coveredFeatures.contains(f)) count++;
        }
        return count;
    }

    private static List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static String stripPrefix(String feature) {
        int idx = feature.indexOf(':');
        return idx >= 0 ? feature.substring(idx + 1) : feature;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private MenuCardDto toCardDto(Menu menu, String reason) {
        return new MenuCardDto(
                menu.getId(), menu.getName(), menu.getCategory(), menu.getCarbType(),
                splitCsv(menu.getTastes()), splitCsv(menu.getIngredients()), menu.getCooking(),
                splitCsv(menu.getAllergens()), splitCsv(menu.getVenueTypes()),
                menu.getSearchKeyword(), menu.getImageUrl(), reason
        );
    }

    public record GroupPastProfile(
            int avgPastSwipes,
            Map<String, Double> featureScores
    ) {
    }
}
