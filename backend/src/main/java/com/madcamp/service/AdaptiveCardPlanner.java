package com.madcamp.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 다음 라운드의 공용 카드 중 일부를 아직 좋아요가 없는 참여자에게 배정한다.
 * 음식이 마음에 들지 않았다는 사실을 모든 재료/태그에 대한 거부로 단정하지 않는다.
 */
final class AdaptiveCardPlanner {

    private AdaptiveCardPlanner() {
    }

    static boolean needsExploration(List<Boolean> likes) {
        return !likes.isEmpty() && likes.stream().noneMatch(Boolean.TRUE::equals);
    }

    static int explorationQuota(int uncoveredCount, int participantCount, int availableCards) {
        if (uncoveredCount <= 0 || participantCount <= 0 || availableCards <= 0) return 0;
        if (uncoveredCount >= participantCount) return availableCards;
        if (availableCards == 1) return 1;

        // 최소 2장(풀이 작으면 가능한 만큼), 충족된 참여자용으로 최소 1장 보존.
        int proportional = (int) Math.ceil((double) availableCards * uncoveredCount / participantCount);
        return Math.min(availableCards - 1, Math.max(2, proportional));
    }

    static <T> List<T> targetOrder(List<T> uncovered, int round, int quota) {
        if (uncovered.isEmpty() || quota <= 0) return List.of();
        // 참여자 순서와 할당량이 같으면 다음 라운드에서 다음 사람부터 시작한다.
        int start = Math.floorMod((long) Math.max(0, round - 2) * quota, uncovered.size());
        List<T> order = new ArrayList<>();
        for (int i = 0; i < quota; i++) {
            order.add(uncovered.get((start + i) % uncovered.size()));
        }
        return order;
    }

    // 미평가 메뉴와 거절된 메뉴 사이의 가장 높은 Jaccard 유사도를 비교.
    // 완전히 동일한 특징에는 0, 겹치는 특징이 없으면 1. 하드 필터로 사용하지 않는다.
    static double novelty(Set<String> features, List<Set<String>> rejectedFeatures) {
        double maxSimilarity = 0.0;
        for (Set<String> rejected : rejectedFeatures) {
            long shared = features.stream().filter(rejected::contains).count();
            long union = (long) features.size() + rejected.size() - shared;
            if (union > 0) maxSimilarity = Math.max(maxSimilarity, (double) shared / union);
        }
        return 1.0 - maxSimilarity;
    }

    static double individualScore(double hybridScore, double novelty) {
        return 0.70 * hybridScore + 0.30 * novelty;
    }

    static double targetedScore(double individualScore, double uncoveredAverage, double groupScore) {
        return 0.70 * individualScore + 0.15 * uncoveredAverage + 0.15 * groupScore;
    }
}
