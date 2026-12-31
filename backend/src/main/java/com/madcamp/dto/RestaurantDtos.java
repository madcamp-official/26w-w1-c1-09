package com.madcamp.dto;

import java.util.List;

public final class RestaurantDtos {

    private RestaurantDtos() {
    }

    public record RestaurantSearchRequest(
            String location,      // 필수: 예) "KAIST", "대전 유성구 대학로 291"
            Integer radiusMeters, // 선택: 기본 1000 (100~20000)
            String menuName,      // 선택: 생략 시 세션 최종 추천 메뉴 자동 사용
            String sort           // 선택: "distance"(기본) 또는 "accuracy"
    ) {
    }

    public record ResolvedLocation(
            String inputQuery,
            String placeName,
            String addressName,
            double lat,
            double lng
    ) {
    }

    public record RestaurantItem(
            String id,
            String name,
            String category,
            String address,
            String roadAddress,
            String phone,
            Integer distanceMeters,
            double lat,
            double lng,
            String placeUrl
    ) {
    }

    public record RestaurantSearchResponse(
            String sessionId,
            String menuName,
            int radiusMeters,
            String sort,
            ResolvedLocation origin,
            int count,
            List<RestaurantItem> restaurants
    ) {
    }
}
