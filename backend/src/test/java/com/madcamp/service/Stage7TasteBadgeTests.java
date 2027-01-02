package com.madcamp.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Stage7TasteBadgeTests {

    @Test
    void spicyRiceCakePreferenceIsNotMisclassifiedAsMeat() {
        List<TasteBadgeClassifier.Vote> votes = List.of(
                vote(true, "cat:분식", "carb:떡", "taste:매운맛", "taste:단맛", "cook:끓이기", "ing:어묵"),
                vote(true, "cat:분식", "carb:떡", "taste:매운맛", "taste:단맛", "cook:끓이기", "ing:어묵", "ing:유제품"),
                vote(true, "cat:분식", "carb:면", "taste:매운맛", "taste:단맛", "cook:끓이기", "ing:어묵"),
                vote(true, "cat:한식", "carb:밥", "taste:매운맛", "cook:볶음", "ing:돼지고기"),
                vote(false, "cat:한식", "carb:기타", "cook:구이", "ing:돼지고기"),
                vote(false, "cat:한식", "carb:기타", "cook:구이", "ing:소고기"),
                vote(false, "cat:일식", "carb:면", "cook:국물", "ing:돼지고기"),
                vote(false, "cat:양식", "carb:빵", "cook:구이", "ing:소고기"),
                vote(false, "cat:한식", "carb:밥", "cook:국물", "ing:두부")
        );
        assertEquals("매콤달콤 분식파", classify(votes).title());
        assertFalse(classify(votes).topTags().contains("돼지고기"));
    }

    @Test
    void meatFocusedFoodsReallyCanWin() {
        List<TasteBadgeClassifier.Vote> votes = List.of(
                vote(true, "cat:한식", "carb:기타", "cook:구이", "ing:돼지고기"),
                vote(true, "cat:한식", "carb:기타", "cook:구이", "ing:소고기"),
                vote(true, "cat:양식", "carb:기타", "cook:구이", "ing:소고기"),
                vote(false, "cat:한식", "carb:밥", "cook:국물", "ing:돼지고기"),
                vote(false, "cat:분식", "carb:떡", "taste:매운맛", "cook:끓이기"),
                vote(false, "cat:일식", "carb:밥", "cook:튀김", "ing:돼지고기")
        );
        assertEquals("든든한 고기파", classify(votes).title());
    }

    @Test
    void likingSpicyFoodAndSoupSeparatelyDoesNotImplySpicySoup() {
        List<TasteBadgeClassifier.Vote> votes = List.of(
                vote(true, "taste:매운맛", "cat:분식", "carb:떡", "taste:단맛", "cook:끓이기"),
                vote(true, "taste:매운맛", "cat:분식", "carb:떡", "taste:단맛", "cook:끓이기"),
                vote(true, "cook:국물", "cat:한식", "carb:밥"),
                vote(true, "cook:국물", "cat:한식", "carb:밥"),
                vote(false, "taste:매운맛", "cook:국물", "cat:중식", "carb:면"),
                vote(false, "taste:매운맛", "cook:국물", "cat:중식", "carb:면")
        );
        assertNotEquals("얼큰한 국물파", classify(votes).title());
    }

    @Test
    void allLikesAndAllDislikesAreNotAssignedArbitraryPersonas() {
        List<TasteBadgeClassifier.Vote> allLikes = List.of(
                vote(true, "cat:한식", "taste:매운맛"),
                vote(true, "cat:분식", "taste:매운맛"),
                vote(true, "cat:일식", "cook:튀김"),
                vote(true, "cat:양식", "carb:빵"),
                vote(true, "cat:중식", "carb:면")
        );
        assertEquals("다채로운 미식가", classify(allLikes).title());
        assertTrue(classify(allLikes).topTags().isEmpty());
        var allDislikes = allLikes.stream()
                .map(v -> new TasteBadgeClassifier.Vote(v.features(), false, v.weight())).toList();
        assertEquals("취향 탐색 중", classify(allDislikes).title());
        assertTrue(classify(allDislikes).summary().contains("아직 좋아요를 누른 음식이 없어요"));
    }

    @Test
    void oneLikedFoodDoesNotEstablishPermanentBadge() {
        List<TasteBadgeClassifier.Vote> votes = List.of(
                vote(true, "cat:한식", "cook:국물", "taste:매운맛"),
                vote(false, "cat:일식", "carb:밥"),
                vote(false, "cat:양식", "carb:빵"),
                vote(false, "cat:분식", "taste:매운맛"),
                vote(false, "cat:중식", "carb:면")
        );
        assertEquals("취향 탐색 중", classify(votes).title());
    }

    @Test
    void tooFewVotesRemainInExploration() {
        assertEquals("취향 탐색 중", classify(List.of(vote(true, "cat:일식"), vote(true, "cat:일식"))).title());
    }

    @Test
    void explicitTasteTestOutweighsIncidentalSessionVotes() {
        List<TasteBadgeClassifier.Vote> votes = new ArrayList<>();
        votes.add(vote(true, "cat:분식", "carb:떡", "taste:매운맛", "taste:단맛", "cook:끓이기"));
        votes.add(vote(true, "cat:분식", "carb:떡", "taste:매운맛", "taste:단맛", "cook:끓이기"));
        votes.add(vote(false, "cat:한식", "carb:기타", "cook:구이", "ing:돼지고기"));
        votes.add(vote(false, "cat:한식", "carb:기타", "cook:구이", "ing:소고기"));
        votes.add(vote(false, "cat:일식", "carb:밥"));
        for (int i = 0; i < 3; i++) {
            votes.add(new TasteBadgeClassifier.Vote(Set.of("cat:한식", "carb:기타", "cook:구이", "ing:소고기"), true, 0.35));
        }
        assertEquals("매콤달콤 분식파", classify(votes).title());
    }

    private TasteBadgeClassifier.Vote vote(boolean liked, String... features) {
        return new TasteBadgeClassifier.Vote(Set.of(features), liked, 1.0);
    }

    private TasteBadgeClassifier.Result classify(List<TasteBadgeClassifier.Vote> votes) {
        return TasteBadgeClassifier.classify(votes, 5);
    }
}
