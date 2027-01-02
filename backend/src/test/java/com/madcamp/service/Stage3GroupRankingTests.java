package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class Stage3GroupRankingTests {
    @Test
    void firstFifteenUncachedPlacesAreSharedAcrossThreeQueries() {
        List<List<String>> pages = List.of("a", "b", "c").stream()
                .map(prefix -> IntStream.range(0, 15).mapToObj(i -> prefix + i).toList())
                .toList();
        List<String> first = GroupRestaurantRanking.interleaveDistinct(pages, s -> s).subList(0, 15);
        for (String prefix : List.of("a", "b", "c")) {
            assertEquals(5L, first.stream().filter(s -> s.startsWith(prefix)).count());
        }
    }

    @Test
    void overlappingQueriesDoNotWasteCandidateSlots() {
        assertEquals(List.of("a", "c", "e", "b", "d"), GroupRestaurantRanking.interleaveDistinct(
                List.of(List.of("a", "b"), List.of("a", "c", "d"), List.of("c", "e")), s -> s));
    }

    @Test
    void queriesPrioritizeSpecialistAndSuperLikesAndReserveFallback() {
        Map<String, Integer> supers = new LinkedHashMap<>();
        supers.put("치킨", 1);
        supers.put("중국집", 2);
        List<List<String>> ordinary = List.of(List.of("국밥", "분식"), List.of("돈까스", "치킨"));
        assertEquals(List.of("중식", "중국집", "치킨"),
                GroupRestaurantRanking.planQueries("중식", supers, ordinary, 3, false));
        assertEquals(List.of("중식", "중국집", "치킨", "국밥", "분식"),
                GroupRestaurantRanking.planQueries("중식", supers, ordinary, 5, true));
        assertEquals(List.of("국밥", "돈까스", "분식"),
                GroupRestaurantRanking.planQueries(null, Map.of(), ordinary, 3, false));
        assertTrue(GroupRestaurantRanking.planQueries(null, Map.of(), List.of(), 5, true).isEmpty());
    }

    @Test
    void superMenuMatchesBeforeOrdinaryLikeButMayFallBack() {
        Map<String, List<String>> likes = new LinkedHashMap<>();
        likes.put("A", List.of("짜장면", "탕수육"));
        likes.put("B", List.of("짬뽕"));
        likes.put("C", List.of());
        Map<String, String> supers = Map.of("A", "탕수육", "B", "짬뽕");
        var full = KakaoMapService.matchGroupMenus(List.of("짜장면", "탕수육", "짬뽕"), likes, supers);
        assertEquals(Map.of("A", "탕수육", "B", "짬뽕"), full.participantMatches());
        assertEquals(full.participantMatches(), full.superLikeMatches());
        assertFalse(full.participantMatches().containsKey("C"));

        var fallback = KakaoMapService.matchGroupMenus(List.of("짜장면", "짬뽕"), likes, supers);
        assertEquals(Map.of("A", "짜장면", "B", "짬뽕"), fallback.participantMatches());
        assertEquals(Map.of("B", "짬뽕"), fallback.superLikeMatches());
    }

    @Test
    void fullCoverageAndSpecialistRankBeforeSuperCountAndDistance() {
        RestaurantItem allSupers = item("all", 3, false, 3, 1000);
        RestaurantItem someSupers = item("some", 3, false, 1, 500);
        RestaurantItem none = item("none", 3, false, 0, 100);
        RestaurantItem generalist = item("generalist", 3, true, 3, 20);
        RestaurantItem partial = item("partial", 2, false, 2, 10);
        List<RestaurantItem> items = new ArrayList<>(List.of(generalist, partial, none, allSupers, someSupers));
        items.sort(GroupRestaurantRanking.comparator(Comparator.comparingInt(RestaurantItem::distanceMeters)));
        assertEquals(List.of(allSupers, someSupers, none, generalist, partial), items);
    }

    @Test
    void onlyBetterVerifiedFullCoverageCanReplaceUnanimousMenu() {
        RestaurantItem same = item("same", 3, false, 1, 100);
        RestaurantItem better = item("better", 3, false, 2, 200);
        RestaurantItem generalist = item("generalist", 3, true, 3, 20);
        RestaurantItem partial = item("partial", 2, false, 2, 10);
        assertEquals(better, GroupRestaurantRanking.bestForRound(List.of(better, same), 3, false, 1).orElseThrow());
        assertTrue(GroupRestaurantRanking.bestForRound(List.of(same, generalist, partial), 3, false, 1).isEmpty());
        assertEquals(generalist, GroupRestaurantRanking.bestForRound(List.of(same, generalist, partial), 3, true, 1).orElseThrow());
        assertTrue(GroupRestaurantRanking.bestForRound(List.of(partial), 3, true, -1).isEmpty());
        assertEquals(same, GroupRestaurantRanking.bestForRound(List.of(same), 3, false, -1).orElseThrow());
    }

    private RestaurantItem item(String id, int coverage, boolean generalist, int supers, int distance) {
        return new RestaurantItem(id, id, "음식점", "", "", "", distance, 0, 0, "", null, null,
                true, List.of("짜장면"), coverage, 3, generalist, Map.of(), supers, 3, Map.of());
    }
}
