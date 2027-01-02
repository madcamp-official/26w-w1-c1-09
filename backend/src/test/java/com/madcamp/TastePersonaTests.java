package com.madcamp;

import com.madcamp.dto.SessionDtos.CardsResponse;
import com.madcamp.dto.SessionDtos.HostActionRequest;
import com.madcamp.dto.SessionDtos.JoinRequest;
import com.madcamp.dto.SessionDtos.JoinResponse;
import com.madcamp.dto.SessionDtos.MenuCardDto;
import com.madcamp.dto.SessionDtos.SessionCreateResponse;
import com.madcamp.dto.SessionDtos.SwipeBatchRequest;
import com.madcamp.dto.SessionDtos.SwipeItem;
import com.madcamp.dto.TasteDtos.TasteCardsResponse;
import com.madcamp.dto.TasteDtos.TasteProfileResponse;
import com.madcamp.dto.TasteDtos.TasteSubmitRequest;
import com.madcamp.entity.Menu;
import com.madcamp.repository.MenuRepository;
import com.madcamp.service.SessionService;
import com.madcamp.service.TasteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class TastePersonaTests {

    @Autowired
    private TasteService tasteService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private MenuRepository menuRepository;

    @Test
    void tasteTest15CardsCoverAllCategories() {
        TasteCardsResponse res = tasteService.getTasteTestCards("persona-check");
        assertThat(res.count()).isEqualTo(15);
        Set<String> cats = res.cards().stream().map(MenuCardDto::category).collect(Collectors.toSet());
        System.out.println("[PERSONA] 15장 카테고리 분포: " + cats);
        assertThat(cats).containsExactlyInAnyOrder("한식", "중식", "일식", "양식", "분식");
    }

    @Test
    void threePersonasAndGroupRecommendationFlow() {
        String keyA = "test-persona-spicy-soup";
        String keyB = "test-persona-japanese-mild";
        String keyC = "test-persona-western-mild";

        // A: 매운맛 + 국물 선호
        TasteProfileResponse profA = completeTasteTest(keyA, c ->
                c.tastes().contains("매운맛") || "국물".equals(c.cooking()));

        // B: 일식/튀김 선호, 매운맛 비선호
        TasteProfileResponse profB = completeTasteTest(keyB, c ->
                ("일식".equals(c.category()) || "튀김".equals(c.cooking())) && !c.tastes().contains("매운맛"));

        // C: 양식/구이 선호, 매운맛·국물 비선호
        TasteProfileResponse profC = completeTasteTest(keyC, c ->
                ("양식".equals(c.category()) || "구이".equals(c.cooking()))
                        && !c.tastes().contains("매운맛") && !"국물".equals(c.cooking()));

        System.out.println("[PERSONA] A: " + profA.tasteType() + " | top=" + profA.topTags() + " | dislike=" + profA.dislikedTags());
        System.out.println("[PERSONA] B: " + profB.tasteType() + " | top=" + profB.topTags() + " | dislike=" + profB.dislikedTags());
        System.out.println("[PERSONA] C: " + profC.tasteType() + " | top=" + profC.topTags() + " | dislike=" + profC.dislikedTags());

        assertThat(profA.personalized()).isTrue();
        assertThat(profB.personalized()).isTrue();
        assertThat(profC.personalized()).isTrue();

        // 개인 재방문 1라운드 (취향 3장 + 탐색 2장)
        SessionCreateResponse solo = sessionService.createSession();
        JoinResponse soloJoin = sessionService.joinSession(solo.sessionId(),
                new JoinRequest(null, "얼큰이", List.of(), null, keyA));
        sessionService.startSession(solo.sessionId(),
                new HostActionRequest(soloJoin.participantId(), soloJoin.actionToken()));

        CardsResponse soloR1 = sessionService.getCards(solo.sessionId(), 1);
        long tasteCount = soloR1.cards().stream()
                .filter(c -> "이전 취향 반영 추천".equals(c.selectionReason())).count();
        long exploreCount = soloR1.cards().stream()
                .filter(c -> "새로운 취향 탐색 카드".equals(c.selectionReason())).count();

        System.out.println("[PERSONA] 개인(A) 1라운드: " + formatCards(soloR1.cards()));
        assertThat(tasteCount).isEqualTo(3);
        assertThat(exploreCount).isEqualTo(2);

        // 그룹 모드 (A + B + C)
        SessionCreateResponse group = sessionService.createSession();
        JoinResponse jA = sessionService.joinSession(group.sessionId(),
                new JoinRequest(null, "A", List.of(), null, keyA));
        JoinResponse jB = sessionService.joinSession(group.sessionId(),
                new JoinRequest(null, "B", List.of(), null, keyB));
        JoinResponse jC = sessionService.joinSession(group.sessionId(),
                new JoinRequest(null, "C", List.of(), null, keyC));
        sessionService.startSession(group.sessionId(),
                new HostActionRequest(jA.participantId(), jA.actionToken()));

        CardsResponse groupR1 = sessionService.getCards(group.sessionId(), 1);
        System.out.println("[PERSONA] 그룹(A+B+C) 1라운드: " + formatCards(groupR1.cards()));

        // 1라운드에서 A·B만 양식·비매운맛 좋아요(C는 X로 1라운드 만장일치 조기종료 방지) -> 2라운드 오늘 기분 반영 확인
        for (JoinResponse member : List.of(jA, jB, jC)) {
            boolean allowLike = !member.participantId().equals(jC.participantId());
            List<SwipeItem> items = groupR1.cards().stream()
                    .map(c -> new SwipeItem(c.id(), allowLike && !c.tastes().contains("매운맛") && "양식".equals(c.category())))
                    .toList();
            sessionService.submitSwipes(group.sessionId(),
                    new SwipeBatchRequest(member.participantId(), member.actionToken(), 1, items));
        }

        CardsResponse groupR2 = sessionService.getCards(group.sessionId(), 2);
        System.out.println("[PERSONA] 그룹(A+B+C) 2라운드: " + formatCards(groupR2.cards()));
        assertThat(groupR2.cards()).isNotEmpty();
    }

    @Test
    void lunchTimeSlotPenalizesHeavyDinnerMenus() {
        List<Menu> all = menuRepository.findAll();
        Menu samgyeopsal = all.stream().filter(m -> m.getName().contains("삼겹살")).findFirst().orElseThrow();
        Menu kimchi = all.stream().filter(m -> m.getName().contains("김치찌개")).findFirst().orElseThrow();

        double lunchMeat = tasteService.timeSlotBonus(samgyeopsal, LocalTime.of(12, 0));
        double lunchKimchi = tasteService.timeSlotBonus(kimchi, LocalTime.of(12, 0));
        double dinnerMeat = tasteService.timeSlotBonus(samgyeopsal, LocalTime.of(19, 0));

        System.out.println("[PERSONA] 시간대 보정 -> 점심 삼겹살=" + lunchMeat + ", 점심 김치찌개=" + lunchKimchi + ", 저녁 삼겹살=" + dinnerMeat);
        assertThat(lunchMeat).isLessThan(0.0);
        assertThat(lunchKimchi).isGreaterThan(0.0);
        assertThat(dinnerMeat).isGreaterThan(0.0);
    }

    @Test
    void firstTasteStartIncludesCardsAndReturningProfileSkipsDeck() {
        String key = "stage9-start-profile";
        var first = tasteService.getTasteStart(key);
        assertThat(first.profile().personalized()).isFalse();
        assertThat(first.cards()).isNotNull();
        assertThat(first.cards().cards()).hasSize(15);

        List<SwipeItem> votes = first.cards().cards().stream()
                .map(c -> new SwipeItem(c.id(), true)).toList();
        tasteService.submitTasteTest(new TasteSubmitRequest(key, votes));

        var returning = tasteService.getTasteStart(key);
        assertThat(returning.profile().personalized()).isTrue();
        assertThat(returning.profile().totalSwipes()).isEqualTo(15);
        assertThat(returning.cards()).isNull();
    }

    @Test
    void repeatedVoteForOneFoodDoesNotCountAsFiveDistinctFoods() {
        Menu menu = menuRepository.findAll().get(0);
        String key = "stage7-repeated-menu";
        TasteProfileResponse profile = null;
        for (int i = 0; i < 5; i++) {
            profile = tasteService.submitTasteTest(new TasteSubmitRequest(key,
                    List.of(new SwipeItem(menu.getId(), true))));
        }
        assertThat(profile.totalSwipes()).isEqualTo(5);
        assertThat(profile.personalized()).isFalse();
        assertThat(profile.tasteType()).isEqualTo("취향 탐색 중");
    }

    @Test
    void spicyRiceCakeBadgeUsesActualSeedMenus() {
        Set<String> liked = Set.of("떡볶이", "로제떡볶이", "라볶이", "제육볶음");
        Set<String> disliked = Set.of("삼겹살구이", "소갈비살", "라멘", "수제버거", "된장찌개");
        List<SwipeItem> votes = menuRepository.findAll().stream()
                .filter(m -> liked.contains(m.getName()) || disliked.contains(m.getName()))
                .map(m -> new SwipeItem(m.getId(), liked.contains(m.getName())))
                .toList();
        assertThat(votes).hasSize(9);
        TasteProfileResponse profile = tasteService.submitTasteTest(
                new TasteSubmitRequest("stage7-rice-cake", votes));
        assertThat(profile.tasteType()).isEqualTo("매콤달콤 분식파");
    }

    private TasteProfileResponse completeTasteTest(String userKey, Predicate<MenuCardDto> likeRule) {
        TasteCardsResponse cards = tasteService.getTasteTestCards(userKey);
        List<SwipeItem> items = cards.cards().stream()
                .map(c -> new SwipeItem(c.id(), likeRule.test(c)))
                .toList();
        return tasteService.submitTasteTest(new TasteSubmitRequest(userKey, items));
    }

    private String formatCards(List<MenuCardDto> cards) {
        return cards.stream()
                .map(c -> c.name() + "(" + c.category() + "/" + c.cooking() + "," + c.selectionReason() + ")")
                .collect(Collectors.joining(", "));
    }
}