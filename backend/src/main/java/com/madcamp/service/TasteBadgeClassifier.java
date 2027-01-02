package com.madcamp.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Classifies the most distinctive preference from actual, distinct food votes.
 * This is display-only: the restaurant and card recommendation scores are unchanged.
 */
final class TasteBadgeClassifier {
    private TasteBadgeClassifier() {}

    record Vote(Set<String> features, boolean liked, double weight) {}
    record Result(String title, List<String> topTags, List<String> dislikedTags, String summary) {}
    private record Persona(String title, Predicate<Set<String>> matches, int specificity) {}
    private record Evidence(double score, double rate, double contrast, int positiveCount, double coverage) {}
    private record RankedTag(String feature, double score) {}

    private static final String EXPLORING = "취향 탐색 중";
    private static final String VARIETY = "다채로운 미식가";
    private static final Set<String> HIDDEN = Set.of("기타", "혼합");

    private static final List<Persona> PERSONAS = List.of(
            new Persona("매콤달콤 분식파", f -> has(f, "cat:분식", "taste:매운맛")
                    && (f.contains("carb:떡") || f.contains("cook:끓이기") || f.contains("taste:단맛")), 3),
            new Persona("얼큰한 국물파", f -> has(f, "taste:매운맛", "cook:국물"), 2),
            new Persona("든든한 국밥파", f -> has(f, "cat:한식", "carb:밥", "cook:국물"), 2),
            new Persona("화끈한 면치기파", f -> has(f, "carb:면", "taste:매운맛"), 2),
            new Persona("깔끔한 면치기파", f -> f.contains("carb:면") && !f.contains("taste:매운맛"), 1),
            new Persona("바삭한 튀김파", f -> f.contains("cook:튀김"), 1),
            // A meat ingredient alone is not evidence of a meat-focused dish.
            new Persona("든든한 고기파", f -> (f.contains("ing:돼지고기")
                    || f.contains("ing:소고기") || f.contains("ing:닭고기"))
                    && f.contains("carb:기타")
                    && (f.contains("cook:구이") || f.contains("cook:찜") || f.contains("cook:볶음")), 2),
            new Persona("고소한 양식파", f -> has(f, "cat:양식", "taste:고소함"), 2),
            new Persona("담백한 일식파", f -> has(f, "cat:일식", "taste:담백함"), 2),
            new Persona("양식 애호가", f -> f.contains("cat:양식"), 1),
            new Persona("일식 애호가", f -> f.contains("cat:일식"), 1),
            new Persona("분식 애호가", f -> f.contains("cat:분식"), 1),
            new Persona("화끈한 매운맛파", f -> f.contains("taste:매운맛"), 1)
    );

    static Result classify(List<Vote> votes, int minimumVotes) {
        long likes = votes.stream().filter(Vote::liked).count();
        List<String> topTags = tags(votes, true, 3);
        List<String> dislikedTags = tags(votes, false, 2);

        if (votes.size() < minimumVotes) {
            return new Result(EXPLORING, topTags, dislikedTags, "음식을 조금 더 평가하면 취향을 찾을 수 있어요.");
        }
        if (likes == 0) {
            return new Result(EXPLORING, topTags, dislikedTags, "아직 좋아요를 누른 음식이 없어요. 다른 음식도 탐색해 보세요.");
        }
        if (likes == votes.size()) {
            return new Result(VARIETY, List.of(), List.of(), "평가한 음식을 골고루 좋아하는 편이에요.");
        }

        String winner = null;
        double best = Double.NEGATIVE_INFINITY;
        for (Persona persona : PERSONAS) {
            Evidence e = evidence(votes, persona.matches(), true);
            if (!qualified(e)) continue;
            // A more specific identity can beat its broader parent only when it
            // represents a substantial fraction of the user's positive votes.
            double score = e.score() + 0.15 * (persona.specificity() - 1) * e.coverage();
            if (score > best) {
                best = score;
                winner = persona.title();
            }
        }

        boolean noWinner = winner == null;
        if (noWinner) {
            winner = likes >= votes.size() * 0.6 ? VARIETY : EXPLORING;
        }
        List<String> parts = new ArrayList<>();
        if (!topTags.isEmpty()) parts.add(String.join(", ", topTags) + " 스타일을 선호해요.");
        if (!dislikedTags.isEmpty()) parts.add(String.join(", ", dislikedTags) + " 계열은 덜 찾는 편이에요.");
        if (noWinner) {
            parts.add(winner.equals(VARIETY)
                    ? "아직 한 가지 유형으로 뚜렷하게 치우치지 않았어요."
                    : "특정 취향 유형을 확정할 만큼의 좋아요가 아직 부족해요.");
        }
        if (parts.isEmpty()) parts.add("좋아요를 누른 음식에서 이 취향의 공통점이 나타났어요.");
        return new Result(winner, topTags, dislikedTags, String.join(" ", parts));
    }

    private static boolean has(Set<String> features, String... required) {
        for (String feature : required) if (!features.contains(feature)) return false;
        return true;
    }

    // Compare the preferred proportion of matching foods against all other evaluated
    // foods. Smoothing and support prevent a single incidental ingredient from winning.
    private static Evidence evidence(List<Vote> votes, Predicate<Set<String>> matches, boolean positive) {
        double inside = 0, outside = 0, insidePositive = 0, outsidePositive = 0;
        int positiveCount = 0;
        for (Vote vote : votes) {
            boolean target = vote.liked() == positive;
            if (matches.test(vote.features())) {
                inside += vote.weight();
                if (target) {
                    insidePositive += vote.weight();
                    positiveCount++;
                }
            } else {
                outside += vote.weight();
                if (target) outsidePositive += vote.weight();
            }
        }
        if (inside == 0 || outside == 0) return new Evidence(0, 0, 0, 0, 0);
        double rate = (insidePositive + 0.5) / (inside + 1.0);
        double otherRate = (outsidePositive + 0.5) / (outside + 1.0);
        double contrast = rate - otherRate;
        double coverage = insidePositive / Math.max(0.001, insidePositive + outsidePositive);
        double score = contrast * (0.70 + 0.30 * Math.sqrt(coverage));
        return new Evidence(score, rate, contrast, positiveCount, coverage);
    }

    private static boolean qualified(Evidence e) {
        return e.positiveCount() >= 2 && e.rate() >= 0.60 && e.contrast() >= 0.12;
    }

    private static List<String> tags(List<Vote> votes, boolean positive, int limit) {
        return votes.stream().flatMap(v -> v.features().stream()).distinct()
                .filter(f -> !HIDDEN.contains(display(f)))
                .map(f -> {
                    Evidence e = evidence(votes, fs -> fs.contains(f), positive);
                    return new RankedTag(f, qualified(e) ? e.score() : -1);
                })
                .filter(t -> t.score() >= 0)
                .sorted(Comparator.comparingDouble(RankedTag::score).reversed().thenComparing(RankedTag::feature))
                .map(t -> display(t.feature())).distinct().limit(limit).toList();
    }

    private static String display(String feature) {
        int colon = feature.indexOf(':');
        return colon < 0 ? feature : feature.substring(colon + 1);
    }
}
