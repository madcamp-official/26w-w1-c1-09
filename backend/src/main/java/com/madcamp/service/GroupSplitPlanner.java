package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.GroupSplitPlan;
import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import com.madcamp.dto.RestaurantDtos.SplitGroup;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 검증된 메뉴판 후보만 사용한다. 후보 최대 15개에 대해 가능한 조합을
 * 비교하므로 참가자 수의 거듭제곱이 아니라 식당 후보 수에 의해 계산량이 제한된다.
 */
final class GroupSplitPlanner {
    private static final int MAX_CANDIDATES = 15;

    private GroupSplitPlanner() {
    }

    static Optional<GroupSplitPlan> plan(List<RestaurantItem> ranked, Set<String> participants,
                                         Set<String> superParticipants) {
        if (participants.size() < 2) return Optional.empty();
        List<String> people = new ArrayList<>(participants);
        Set<String> placeIds = new HashSet<>();
        List<Candidate> candidates = new ArrayList<>();
        for (RestaurantItem item : ranked) {
            if (!item.menuVerified() || item.participantMatches() == null || !placeIds.add(item.id())) continue;
            BitSet covers = new BitSet(people.size());
            BitSet supers = new BitSet(people.size());
            for (int i = 0; i < people.size(); i++) {
                String person = people.get(i);
                if (!item.participantMatches().containsKey(person)) continue;
                covers.set(i);
                if (superParticipants.contains(person) && item.superLikeMatches() != null
                        && item.superLikeMatches().containsKey(person)) supers.set(i);
            }
            // 한 식당으로 전원 만족할 수 있으면 분할하지 않는다.
            if (covers.cardinality() == people.size()) return Optional.empty();
            if (!covers.isEmpty()) candidates.add(new Candidate(item, covers, supers));
        }

        List<Candidate> pool = diversePool(candidates);
        if (pool.size() < 2) return Optional.empty();
        Best best = null;
        for (int mask = 1; mask < (1 << pool.size()); mask++) {
            int groups = Integer.bitCount(mask);
            BitSet covered = new BitSet();
            BitSet supers = new BitSet();
            int generalists = 0;
            long distance = 0;
            for (int i = 0; i < pool.size(); i++) {
                if ((mask & (1 << i)) == 0) continue;
                Candidate c = pool.get(i);
                covered.or(c.covers);
                supers.or(c.supers);
                if (c.item.generalist()) generalists++;
                distance += c.item.distanceMeters() == null ? 20001L : c.item.distanceMeters();
            }
            Best choice = new Best(mask, covered.cardinality(), groups, generalists, supers.cardinality(), distance);
            if (best == null || choice.betterThan(best)) best = choice;
        }
        if (best == null || best.groups < 2) return Optional.empty();

        List<Candidate> selected = new ArrayList<>();
        List<Map<String, String>> menus = new ArrayList<>();
        List<Map<String, String>> superMenus = new ArrayList<>();
        for (int i = 0; i < pool.size(); i++) {
            if ((best.mask & (1 << i)) != 0) {
                selected.add(pool.get(i));
                menus.add(new LinkedHashMap<>());
                superMenus.add(new LinkedHashMap<>());
            }
        }
        List<String> unassigned = new ArrayList<>();
        // 선택지가 적은 참가자를 먼저 배정한 뒤, 슈퍼 좋아요/전문점/균형을 우선한다.
        List<Integer> assignmentOrder = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) assignmentOrder.add(i);
        assignmentOrder.sort(java.util.Comparator.comparingInt(i ->
                (int) selected.stream().filter(c -> c.covers.get(i)).count()));

        for (int personIndex : assignmentOrder) {
            String person = people.get(personIndex);
            int assigned = -1;
            for (int j = 0; j < selected.size(); j++) {
                Candidate c = selected.get(j);
                if (!c.covers.get(personIndex)) continue;
                if (assigned == -1 || betterAssignment(c, selected.get(assigned), personIndex,
                        menus.get(j).size(), menus.get(assigned).size())) assigned = j;
            }
            if (assigned == -1) {
                unassigned.add(person);
                continue;
            }
            Candidate c = selected.get(assigned);
            menus.get(assigned).put(person, c.item.participantMatches().get(person));
            if (c.supers.get(personIndex)) {
                superMenus.get(assigned).put(person, c.item.superLikeMatches().get(person));
            }
        }

        List<SplitGroup> groups = new ArrayList<>();
        int superCovered = 0;
        for (int i = 0; i < selected.size(); i++) {
            if (menus.get(i).isEmpty()) continue;
            groups.add(new SplitGroup(selected.get(i).item, menus.get(i), superMenus.get(i)));
            superCovered += superMenus.get(i).size();
        }
        if (groups.size() < 2) return Optional.empty();
        return Optional.of(new GroupSplitPlan(groups, unassigned, people.size() - unassigned.size(),
                people.size(), superCovered, superParticipants.size()));
    }

    // 캐시된 메뉴판 후보가 15개보다 많아도 희소 취향을 커버하는 식당을 먼저 확보한다.
    // 같은 커버 이득이면 기존 정렬 순서(전문점/슈퍼 좋아요/평점)를 따른다.
    private static List<Candidate> diversePool(List<Candidate> ranked) {
        if (ranked.size() <= MAX_CANDIDATES) return ranked;
        List<Candidate> chosen = new ArrayList<>();
        BitSet covered = new BitSet();
        while (chosen.size() < MAX_CANDIDATES) {
            Candidate best = null;
            int gain = 0;
            for (Candidate c : ranked) {
                if (chosen.contains(c)) continue;
                BitSet extra = (BitSet) c.covers.clone();
                extra.andNot(covered);
                if (extra.cardinality() > gain) {
                    best = c;
                    gain = extra.cardinality();
                }
            }
            if (best == null) break;
            chosen.add(best);
            covered.or(best.covers);
        }
        for (Candidate c : ranked) {
            if (chosen.size() == MAX_CANDIDATES) break;
            if (!chosen.contains(c)) chosen.add(c);
        }
        return ranked.stream().filter(chosen::contains).toList();
    }

    private static boolean betterAssignment(Candidate a, Candidate b, int person, int aSize, int bSize) {
        if (a.supers.get(person) != b.supers.get(person)) return a.supers.get(person);
        if (a.item.generalist() != b.item.generalist()) return !a.item.generalist();
        return aSize < bSize;
    }

    private record Candidate(RestaurantItem item, BitSet covers, BitSet supers) {
    }

    private record Best(int mask, int coverage, int groups, int generalists, int supers, long distance) {
        boolean betterThan(Best other) {
            if (coverage != other.coverage) return coverage > other.coverage;
            if (groups != other.groups) return groups < other.groups;
            if (generalists != other.generalists) return generalists < other.generalists;
            if (supers != other.supers) return supers > other.supers;
            return distance < other.distance;
        }
    }
}
