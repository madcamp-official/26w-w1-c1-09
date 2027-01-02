package com.madcamp.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class Stage4AdaptiveCardTests {
    @Test
    void onlyRespondentsWithNoLikesNeedExploration() {
        assertFalse(AdaptiveCardPlanner.needsExploration(List.of()));
        assertFalse(AdaptiveCardPlanner.needsExploration(List.of(false, true, false)));
        assertFalse(AdaptiveCardPlanner.needsExploration(List.of(true)));
        assertTrue(AdaptiveCardPlanner.needsExploration(List.of(false, false, false)));
    }

    @Test
    void quotaProtectsBothUncoveredAndSatisfiedParticipants() {
        assertEquals(0, AdaptiveCardPlanner.explorationQuota(0, 4, 5));
        assertEquals(2, AdaptiveCardPlanner.explorationQuota(1, 4, 5));
        assertEquals(3, AdaptiveCardPlanner.explorationQuota(1, 2, 5));
        assertEquals(4, AdaptiveCardPlanner.explorationQuota(19, 20, 5));
        assertEquals(5, AdaptiveCardPlanner.explorationQuota(20, 20, 5));
        assertEquals(5, AdaptiveCardPlanner.explorationQuota(1, 1, 5));
        assertEquals(1, AdaptiveCardPlanner.explorationQuota(1, 4, 1));
        assertEquals(0, AdaptiveCardPlanner.explorationQuota(1, 4, 0));
    }

    @Test
    void largeGroupRotatesTargetsBetweenRounds() {
        List<Integer> twenty = IntStream.range(0, 20).boxed().toList();
        assertEquals(List.of(0, 1, 2, 3, 4), AdaptiveCardPlanner.targetOrder(twenty, 2, 5));
        assertEquals(List.of(5, 6, 7, 8, 9), AdaptiveCardPlanner.targetOrder(twenty, 3, 5));
        assertEquals(List.of(0, 1, 0, 1, 0), AdaptiveCardPlanner.targetOrder(List.of(0, 1), 2, 5));
        assertEquals(List.of(1, 0, 1, 0, 1), AdaptiveCardPlanner.targetOrder(List.of(0, 1), 3, 5));
    }

    @Test
    void unknownFlavorsRankHigherThanNearDuplicateRejectedMenus() {
        Set<String> spicyNoodles = Set.of("cat:한식", "carb:면", "taste:매운맛");
        Set<String> mildRice = Set.of("cat:일식", "carb:밥", "taste:담백한맛");
        assertEquals(0.0, AdaptiveCardPlanner.novelty(spicyNoodles, List.of(spicyNoodles)), 1e-9);
        assertEquals(1.0, AdaptiveCardPlanner.novelty(mildRice, List.of(spicyNoodles)), 1e-9);
        double partial = AdaptiveCardPlanner.novelty(Set.of("cat:한식", "carb:밥", "taste:매운맛"), List.of(spicyNoodles));
        assertEquals(0.5, partial, 1e-9);
        assertTrue(AdaptiveCardPlanner.individualScore(0.0, 1.0)
                > AdaptiveCardPlanner.individualScore(0.0, 0.0));
        // 이전 취향이 강하면 비슷한 메뉴도 완전히 배제되지는 않는다.
        assertTrue(AdaptiveCardPlanner.individualScore(0.8, 0.0)
                > AdaptiveCardPlanner.individualScore(0.0, 1.0));
    }

    @Test
    void targetedCardPrefersIndividualEvenWhenGroupPrefersAnotherMenu() {
        assertTrue(AdaptiveCardPlanner.targetedScore(0.8, 0.1, 0.1)
                > AdaptiveCardPlanner.targetedScore(0.1, 0.8, 0.8));
    }

    @Test
    void batchingPreservesOldGroupProfileAveraging() {
        var profile = TasteService.combinePastProfiles(Map.of(
                "a", new TasteService.UserPastProfile(10, Map.of("taste:매운맛", 0.8, "carb:면", -0.4)),
                "b", new TasteService.UserPastProfile(4, Map.of("taste:매운맛", -0.2))
        ));
        assertEquals(7, profile.avgPastSwipes());
        assertEquals(0.3, profile.featureScores().get("taste:매운맛"), 1e-9);
        assertEquals(-0.2, profile.featureScores().get("carb:면"), 1e-9);
        assertEquals(Map.of(), TasteService.combinePastProfiles(Map.of()).featureScores());
    }
}
