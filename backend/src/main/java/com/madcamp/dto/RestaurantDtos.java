package com.madcamp.dto;

import java.util.List;
import java.util.Map;

public final class RestaurantDtos {

    private RestaurantDtos() {
    }

    public record RestaurantSearchRequest(
            String location,      // 선택(lat/lng 미입력 시 필수): 예) "KAIST", "대전 유성구 대학로 291"
            Double lat,           // 선택(location 미입력 시 필수): 현재 위치 위도
            Double lng,           // 선택(location 미입력 시 필수): 현재 위치 경도
            Integer radiusMeters, // 선택: 기본 1000 (100~20000)
            String menuName,      // 선택: 생략 시 세션 최종 추천 메뉴 자동 사용
            String sort,          // 선택: "distance" 또는 "accuracy"(기본)
            Boolean groupSearch   // 선택: 합의 메뉴 대신 그룹별 후보를 탐색
    ) {
        public RestaurantSearchRequest(String location, Double lat, Double lng, Integer radiusMeters,
                                       String menuName, String sort) {
            this(location, lat, lng, radiusMeters, menuName, sort, null);
        }

        public RestaurantSearchRequest(String location, Integer radiusMeters, String menuName, String sort) {
            this(location, null, null, radiusMeters, menuName, sort, null);
        }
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
            String placeUrl,
            Double rating,
            Integer reviewCount,
            boolean menuVerified,
            List<String> matchedMenus,
            int coveredCount,
            int totalParticipants,
            boolean generalist,
            Map<String, String> participantMatches,
            int superLikeCoveredCount,
            int superLikeTotal,
            Map<String, String> superLikeMatches
    ) {
        public RestaurantItem(
                String id, String name, String category, String address, String roadAddress,
                String phone, Integer distanceMeters, double lat, double lng, String placeUrl,
                Double rating, Integer reviewCount, boolean menuVerified, List<String> matchedMenus,
                int coveredCount, int totalParticipants, boolean generalist,
                Map<String, String> participantMatches
        ) {
            this(id, name, category, address, roadAddress, phone, distanceMeters, lat, lng,
                    placeUrl, rating, reviewCount, menuVerified, matchedMenus, coveredCount,
                    totalParticipants, generalist, participantMatches, 0, 0, Map.of());
        }

        public RestaurantItem(
                String id,
                String name,
                String category,
                String address,
                String roadAddress,
                String phone,
                Integer distanceMeters,
                double lat,
                double lng,
                String placeUrl,
                Double rating,
                Integer reviewCount,
                boolean menuVerified,
                List<String> matchedMenus
        ) {
            this(
                    id, name, category, address, roadAddress, phone,
                    distanceMeters, lat, lng, placeUrl, rating, reviewCount,
                    menuVerified, matchedMenus,
                    menuVerified ? 1 : 0, 1, false, Map.of()
            );
        }
    }

    public record SplitGroup(
            RestaurantItem restaurant,
            Map<String, String> memberMenus,
            Map<String, String> memberSuperLikes
    ) {
    }

    public record GroupSplitPlan(
            List<SplitGroup> groups,
            List<String> unassignedParticipants,
            int coveredCount,
            int totalParticipants,
            int superLikeCoveredCount,
            int superLikeTotal
    ) {
    }

    public record RestaurantSearchResponse(
            String sessionId,
            String menuName,
            int radiusMeters,
            String sort,
            ResolvedLocation origin,
            int count,
            List<RestaurantItem> restaurants,
            GroupSplitPlan splitPlan
    ) {
        public RestaurantSearchResponse(String sessionId, String menuName, int radiusMeters,
                                        String sort, ResolvedLocation origin, int count,
                                        List<RestaurantItem> restaurants) {
            this(sessionId, menuName, radiusMeters, sort, origin, count, restaurants, null);
        }
    }
}
