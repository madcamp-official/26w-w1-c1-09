package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class Stage5GroupSplitTests {
    @Test
    void fullSingleRestaurantWinsEvenIfGeneralist() {
        var whole = place("whole", true, true, Set.of("A", "B", "C"), Set.of(), 50);
        var a = place("specialist1", true, false, Set.of("A", "B"), Set.of(), 20);
        var b = place("specialist2", true, false, Set.of("C"), Set.of(), 20);
        assertTrue(GroupSplitPlanner.plan(List.of(a, b, whole), Set.of("A", "B", "C"), Set.of()).isEmpty());
    }

    @Test
    void minimumGroupsWinsOverGreedyFirstRestaurantAndAssignsEachMemberOnce() {
        Set<String> people = Set.of("A", "B", "C", "D", "E", "F");
        // 첫 식당은 4명을 커버하지만 이를 고르면 나머지 두 식당이 모두 필요하다.
        var first = place("first", true, false, Set.of("A", "B", "C", "D"), Set.of(), 20);
        var left = place("left", true, false, Set.of("A", "B", "E"), Set.of("E"), 40);
        var right = place("right", true, false, Set.of("C", "D", "F"), Set.of("F"), 40);
        var plan = GroupSplitPlanner.plan(List.of(first, left, right), people, Set.of("E", "F")).orElseThrow();
        assertEquals(6, plan.coveredCount());
        assertEquals(2, plan.groups().size());
        assertEquals(2, plan.superLikeCoveredCount());
        assertEquals(Set.of("left", "right"), plan.groups().stream().map(g -> g.restaurant().id()).collect(Collectors.toSet()));
        var members = plan.groups().stream().flatMap(g -> g.memberMenus().keySet().stream()).toList();
        assertEquals(people, Set.copyOf(members));
        assertEquals(people.size(), members.size());
    }

    @Test
    void specialistAndSuperLikesBreakTiesAndOverlapIsNotDoubleCounted() {
        Set<String> people = Set.of("A", "B", "C", "D");
        var generalist = place("generalist", true, true, Set.of("A", "B", "C"), Set.of("A", "B"), 1);
        var ordinary = place("ordinary", true, false, Set.of("A", "B"), Set.of(), 10);
        var superA = place("superA", true, false, Set.of("A", "B", "C"), Set.of("A", "B"), 100);
        var superB = place("superB", true, false, Set.of("B", "C", "D"), Set.of("B", "D"), 100);
        var plan = GroupSplitPlanner.plan(List.of(generalist, ordinary, superA, superB), people, Set.of("A", "B", "D")).orElseThrow();
        assertEquals(2, plan.groups().size());
        assertEquals(3, plan.superLikeCoveredCount());
        assertEquals(3, plan.superLikeTotal());
        assertTrue(plan.groups().stream().noneMatch(g -> g.restaurant().generalist()));
        assertEquals(4, plan.groups().stream().mapToInt(g -> g.memberMenus().size()).sum());
    }

    @Test
    void unknownMenuAndAllDislikePeopleAreNeverAssigned() {
        Set<String> people = Set.of("A", "B", "C");
        var unverified = place("unknown", false, false, Set.of("C"), Set.of("C"), 10);
        var a = place("a", true, false, Set.of("A"), Set.of(), 10);
        var b = place("b", true, false, Set.of("B"), Set.of(), 10);
        var plan = GroupSplitPlanner.plan(List.of(unverified, a, b), people, Set.of("C")).orElseThrow();
        assertEquals(2, plan.coveredCount());
        assertEquals(List.of("C"), plan.unassignedParticipants());
        assertEquals(0, plan.superLikeCoveredCount());
        assertEquals(1, plan.superLikeTotal());
    }

    @Test
    void twentyParticipantsAndRareRestaurantBeyondFirstFifteenStillGetCovered() {
        Set<String> people = IntStream.range(0, 20).mapToObj(i -> "p" + i)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> common = IntStream.range(0, 19).mapToObj(i -> "p" + i).collect(Collectors.toSet());
        List<RestaurantItem> ranked = new ArrayList<>();
        for (int i = 0; i < 20; i++) ranked.add(place("common" + i, true, false, common, Set.of(), i));
        ranked.add(place("rare", true, false, Set.of("p19"), Set.of(), 100));
        var plan = GroupSplitPlanner.plan(ranked, people, Set.of()).orElseThrow();
        assertEquals(20, plan.coveredCount());
        assertEquals(2, plan.groups().size());
        assertTrue(plan.unassignedParticipants().isEmpty());
        assertTrue(plan.groups().stream().anyMatch(g -> g.restaurant().id().equals("rare")));
    }

    @Test
    void doesNotRecommendSplitWhenItAddsNoCoverage() {
        var a = place("a", true, false, Set.of("A"), Set.of(), 10);
        var b = place("b", true, false, Set.of("A"), Set.of(), 20);
        assertTrue(GroupSplitPlanner.plan(List.of(a, b), Set.of("A", "B"), Set.of()).isEmpty());
    }

    private RestaurantItem place(String id, boolean verified, boolean generalist, Set<String> covers,
                                 Set<String> supers, int distance) {
        Map<String, String> matches = new LinkedHashMap<>();
        Map<String, String> superMatches = new LinkedHashMap<>();
        covers.forEach(p -> matches.put(p, "menu for " + p));
        supers.forEach(p -> superMatches.put(p, "menu for " + p));
        return new RestaurantItem(id, id, "음식점", "", "", "", distance, 0, 0, "", null, null,
                verified, List.copyOf(matches.values()), covers.size(), 20,
                generalist, matches, superMatches.size(), supers.size(), superMatches);
    }
}
