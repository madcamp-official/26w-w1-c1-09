package com.madcamp.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage2MenuMatchingTests {

    @Test
    void exactNamesAndSynonymsRankBeforeVariants() {
        assertEquals(List.of("돈까스", "로스카츠", "수제 등심돈까스"),
                KakaoMapService.findMatchedMenus(
                        List.of("수제 등심돈까스", "로스카츠", "돈까스"), "돈까스"));
    }

    @Test
    void unrelatedDishesAndExtrasDoNotCount() {
        assertTrue(KakaoMapService.findMatchedMenus(
                List.of("돈까스김밥", "돈까스덮밥", "돈까스 소스", "치킨카츠"), "돈까스").isEmpty());
        assertTrue(KakaoMapService.findMatchedMenus(
                List.of("우동사리", "우동사리 (2,000원)", "우동 추가"), "우동").isEmpty());
        assertTrue(KakaoMapService.findMatchedMenus(
                List.of("떡볶이소스", "떡볶이 소스(매운맛)"), "떡볶이").isEmpty());
        assertTrue(KakaoMapService.findMatchedMenus(
                List.of("카레우동", "카레 소스"), "카레라이스").isEmpty());
    }

    @Test
    void chickenNamesDistinguishFlavorsAndOtherMeals() {
        assertEquals(List.of("후라이드", "프라이드치킨", "후라이드 한마리"),
                KakaoMapService.findMatchedMenus(
                        List.of("후라이드새우", "후라이드", "양념치킨", "프라이드치킨", "후라이드 한마리",
                                "후라이드치킨버거", "후라이드치킨 소스"), "후라이드치킨"));
        assertEquals(List.of("양념치킨", "순살양념"),
                KakaoMapService.findMatchedMenus(
                        List.of("양념갈비", "간장치킨", "양념치킨", "순살양념"), "양념치킨"));
        assertEquals(List.of("간장치킨"),
                KakaoMapService.findMatchedMenus(
                        List.of("간장치킨", "간장", "양념치킨"), "간장치킨"));
    }

    @Test
    void normalMealVariantsStillMatch() {
        assertEquals(List.of("김밥세트"),
                KakaoMapService.findMatchedMenus(List.of("김밥세트"), "김밥"));
        assertEquals(List.of("등심돈까스 정식", "돈까스+우동 세트"),
                KakaoMapService.findMatchedMenus(
                        List.of("등심돈까스 정식", "돈까스+우동 세트"), "돈까스"));
        assertEquals(List.of("모듬회"),
                KakaoMapService.findMatchedMenus(List.of("모듬회"), "모둠회"));
        assertTrue(KakaoMapService.findMatchedMenus(List.of("돼지갈비찜"), "갈비찜").isEmpty());
    }

    @Test
    void emptyInputsReturnNoMatches() {
        assertTrue(KakaoMapService.findMatchedMenus(List.of("돈까스"), "").isEmpty());
        assertTrue(KakaoMapService.findMatchedMenus(null, "돈까스").isEmpty());
    }
}
