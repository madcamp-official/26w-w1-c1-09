package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.RestaurantItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

final class GroupRestaurantRanking {

    private GroupRestaurantRanking() {
    }

    // 각 검색 결과에서 한 번에 하나의 새로운 음식점을 가져온다.
    // 중복 음식점은 다음 순번을 소모하지 않도록 건너뛴다.
    static <T, K> List<T> interleaveDistinct(List<List<T>> pages, Function<T, K> key) {
        List<Iterator<T>> iterators = new ArrayList<>();
        for (List<T> page : pages) {
            if (page != null) iterators.add(page.iterator());
        }
        Set<K> seen = new HashSet<>();
        List<T> result = new ArrayList<>();
        boolean added;
        do {
            added = false;
            for (Iterator<T> iterator : iterators) {
                while (iterator.hasNext()) {
                    T candidate = iterator.next();
                    if (seen.add(key.apply(candidate))) {
                        result.add(candidate);
                        added = true;
                        break;
                    }
                }
            }
        } while (added);
        return result;
    }

    static List<String> planQueries(String commonSpecialist,
                                    Map<String, Integer> superKeywords,
                                    List<List<String>> participantKeywords,
                                    int budget,
                                    boolean generalistFallback) {
        if (budget <= 0) return List.of();
        LinkedHashSet<String> prioritized = new LinkedHashSet<>();
        if (commonSpecialist != null && !commonSpecialist.isBlank()) {
            prioritized.add(commonSpecialist.trim());
        }
        superKeywords.entrySet().stream()
                .filter(e -> e.getKey() != null && !e.getKey().isBlank())
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .forEach(prioritized::add);
        prioritized.addAll(interleaveDistinct(participantKeywords, Function.identity()));
        prioritized.removeIf(s -> s == null || s.isBlank());
        if (prioritized.isEmpty()) return List.of();

        if (generalistFallback) {
            // 최종 라운드에서는 종합분식 검색용 한 자리를 확보한다.
            prioritized.remove("분식");
            List<String> result = new ArrayList<>(prioritized.stream().limit(budget - 1L).toList());
            result.add("분식");
            return result;
        }
        return prioritized.stream().limit(budget).toList();
    }

    static Comparator<RestaurantItem> comparator(Comparator<RestaurantItem> base) {
        return Comparator.comparingInt(RestaurantItem::coveredCount).reversed()
                .thenComparing(RestaurantItem::generalist)
                .thenComparing(Comparator.comparingInt(RestaurantItem::superLikeCoveredCount).reversed())
                .thenComparing(base);
    }

    // 만장일치 음식이 이미 있으면 그 음식보다 슈퍼 좋아요를
    // 더 많이 충족시키는 전원 만족 식당이 발견될 때만 합의를 대체한다.
    static Optional<RestaurantItem> bestForRound(List<RestaurantItem> ranked,
                                                int totalParticipants,
                                                boolean allowGeneralist,
                                                int unanimousSuperLikes) {
        return ranked.stream()
                .filter(RestaurantItem::menuVerified)
                .filter(item -> item.coveredCount() >= totalParticipants)
                .filter(item -> allowGeneralist || !item.generalist())
                .filter(item -> unanimousSuperLikes < 0 || item.superLikeCoveredCount() > unanimousSuperLikes)
                .findFirst();
    }
}
