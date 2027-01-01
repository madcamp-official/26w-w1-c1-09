package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.ResolvedLocation;
import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchRequest;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchResponse;
import com.madcamp.dto.SessionDtos.ResultResponse;
import com.madcamp.entity.GroupSession;
import com.madcamp.repository.GroupSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class KakaoMapService {

    private static final int DEFAULT_RADIUS_METERS = 1000;
    private static final int MIN_RADIUS_METERS = 100;
    private static final int MAX_RADIUS_METERS = 20000;
    private static final int MAX_RESULTS = 15;

    private static final Map<String, String> SEARCH_QUERY_OVERRIDES = Map.of(
            "중식 볶음밥", "볶음밥",
            "삼겹살구이", "삼겹살"
    );

    private static final Map<String, List<String>> MENU_KEYWORDS = Map.of(
            "돈까스", List.of("돈까스", "돈카츠", "카츠"),
            "가츠동", List.of("가츠동", "카츠동", "돈부리", "덮밥"),
            "삼겹살구이", List.of("삼겹살", "육류", "고기"),
            "중식 볶음밥", List.of("볶음밥", "중식", "중국"),
            "불고기덮밥", List.of("불고기", "덮밥"),
            "크림파스타", List.of("파스타", "이탈리안"),
            "토마토파스타", List.of("파스타", "이탈리안"),
            "수제버거", List.of("수제버거", "버거", "햄버거"),
            "물냉면", List.of("물냉면", "냉면")
    );

    private final GroupSessionRepository groupSessionRepository;
    private final SessionService sessionService;
    private final String kakaoRestApiKey;
    private final RestClient restClient;

    public KakaoMapService(
            GroupSessionRepository groupSessionRepository,
            SessionService sessionService,
            @Value("${kakao.rest-api-key:}") String kakaoRestApiKey
    ) {
        this.groupSessionRepository = groupSessionRepository;
        this.sessionService = sessionService;
        this.kakaoRestApiKey = (kakaoRestApiKey == null) ? "" : kakaoRestApiKey.trim();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        this.restClient = RestClient.builder()
                .baseUrl("https://dapi.kakao.com")
                .requestFactory(requestFactory)
                .build();
    }

    public RestaurantSearchResponse searchRestaurants(String sessionId, RestaurantSearchRequest request) {
        if (kakaoRestApiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "KAKAO_REST_API_KEY 환경 변수가 설정되지 않았습니다."
            );
        }

        GroupSession session = groupSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 세션입니다: " + sessionId));

        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "요청 본문이 비어 있습니다.");
        }

        boolean hasLat = request.lat() != null;
        boolean hasLng = request.lng() != null;
        if (hasLat != hasLng) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "lat과 lng는 함께 전달해야 합니다.");
        }

        boolean hasCoords = hasLat && hasLng;
        boolean hasLocation = request.location() != null && !request.location().isBlank();
        if (!hasCoords && !hasLocation) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "location(출발 위치 문자열) 또는 lat/lng 좌표 중 하나는 필수입니다."
            );
        }

        int radius = (request.radiusMeters() == null) ? DEFAULT_RADIUS_METERS : request.radiusMeters();
        if (radius < MIN_RADIUS_METERS || radius > MAX_RADIUS_METERS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "radiusMeters는 " + MIN_RADIUS_METERS + "~" + MAX_RADIUS_METERS + " 사이여야 합니다."
            );
        }

        String sort = normalizeSort(request.sort());
        String menuName = resolveMenuName(sessionId, request.menuName());

        ResolvedLocation origin;
        if (hasCoords) {
            double lat = request.lat();
            double lng = request.lng();
            if (Double.isNaN(lat) || Double.isInfinite(lat) || lat < -90.0 || lat > 90.0
                    || Double.isNaN(lng) || Double.isInfinite(lng) || lng < -180.0 || lng > 180.0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "유효하지 않은 위도/경도 값입니다.");
            }
            String label = hasLocation ? request.location().trim() : "현재 위치";
            origin = new ResolvedLocation(label, label, "현재 위치", lat, lng);
        } else {
            origin = resolveLocation(request.location().trim());
        }
        
        session.setLocation(origin.lat(), origin.lng(), radius);
        groupSessionRepository.save(session);

        List<RestaurantItem> restaurants = fetchNearbyRestaurants(menuName, origin, radius, sort);

        return new RestaurantSearchResponse(
                sessionId,
                menuName,
                radius,
                sort,
                origin,
                restaurants.size(),
                restaurants
        );
    }

    private String normalizeSort(String rawSort) {
        if (rawSort == null || rawSort.isBlank()) {
            return "accuracy";
        }
        String sort = rawSort.trim().toLowerCase(Locale.ROOT);
        if (!sort.equals("distance") && !sort.equals("accuracy")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sort는 distance 또는 accuracy만 가능합니다.");
        }
        return sort;
    }

    private String resolveMenuName(String sessionId, String requestedMenuName) {
        if (requestedMenuName != null && !requestedMenuName.isBlank()) {
            return requestedMenuName.trim();
        }
        ResultResponse result = sessionService.getResult(sessionId);
        if (result.searchKeyword() != null && !result.searchKeyword().isBlank()) {
            return result.searchKeyword();
        }
        if (result.recommendedMenu() == null || result.recommendedMenu().name() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "추천된 최종 메뉴가 없습니다. menuName을 직접 지정해 주세요."
            );
        }
        return result.recommendedMenu().name();
    }

    private ResolvedLocation resolveLocation(String locationQuery) {
        KakaoKeywordResponse keywordRes = callKakaoKeyword(locationQuery, null, null, null, null, null);
        if (keywordRes != null && keywordRes.documents() != null && !keywordRes.documents().isEmpty()) {
            KakaoKeywordDoc doc = keywordRes.documents().get(0);
            String address = isNotBlank(doc.road_address_name()) ? doc.road_address_name() : safe(doc.address_name());
            return new ResolvedLocation(
                    locationQuery,
                    safe(doc.place_name()),
                    address,
                    parseDouble(doc.y(), "위도(y)"),
                    parseDouble(doc.x(), "경도(x)")
            );
        }

        KakaoAddressResponse addressRes = callKakaoAddress(locationQuery);
        if (addressRes != null && addressRes.documents() != null && !addressRes.documents().isEmpty()) {
            KakaoAddressDoc doc = addressRes.documents().get(0);
            String displayName = (doc.road_address() != null && isNotBlank(doc.road_address().building_name()))
                    ? doc.road_address().building_name()
                    : safe(doc.address_name());
            String address = (doc.road_address() != null && isNotBlank(doc.road_address().address_name()))
                    ? doc.road_address().address_name()
                    : safe(doc.address_name());
            return new ResolvedLocation(
                    locationQuery,
                    displayName,
                    address,
                    parseDouble(doc.y(), "위도(y)"),
                    parseDouble(doc.x(), "경도(x)")
            );
        }

        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "입력한 출발 위치를 찾을 수 없습니다: " + locationQuery);
    }

    private List<RestaurantItem> fetchNearbyRestaurants(
            String menuName,
            ResolvedLocation origin,
            int radius,
            String sort
    ) {
        String searchQuery = SEARCH_QUERY_OVERRIDES.getOrDefault(menuName, menuName);

        KakaoKeywordResponse response = callKakaoKeyword(
                searchQuery,
                "FD6",
                String.valueOf(origin.lng()),
                String.valueOf(origin.lat()),
                radius,
                sort
        );

        if (response == null || response.documents() == null) {
            return List.of();
        }

        List<RestaurantItem> items = response.documents().stream()
                .map(doc -> new RestaurantItem(
                        safe(doc.id()),
                        safe(doc.place_name()),
                        safe(doc.category_name()),
                        safe(doc.address_name()),
                        safe(doc.road_address_name()),
                        safe(doc.phone()),
                        parseDistance(doc.distance()),
                        parseDouble(doc.y(), "위도(y)"),
                        parseDouble(doc.x(), "경도(x)"),
                        safe(doc.place_url())
                ))
                .toList();

        if ("accuracy".equals(sort)) {
            return rerankByRelevance(items, menuName, searchQuery);
        }
        return items;
    }

    private List<RestaurantItem> rerankByRelevance(List<RestaurantItem> items, String menuName, String searchQuery) {
        List<String> keywords = buildKeywords(menuName, searchQuery);
        List<RestaurantItem> sorted = new ArrayList<>(items);
        sorted.sort((a, b) -> {
            int scoreCmp = Integer.compare(relevanceScore(b, keywords), relevanceScore(a, keywords));
            if (scoreCmp != 0) {
                return scoreCmp;
            }
            int da = (a.distanceMeters() == null) ? Integer.MAX_VALUE : a.distanceMeters();
            int db = (b.distanceMeters() == null) ? Integer.MAX_VALUE : b.distanceMeters();
            return Integer.compare(da, db);
        });
        return sorted;
    }

    private List<String> buildKeywords(String menuName, String searchQuery) {
        Set<String> keywords = new LinkedHashSet<>();
        keywords.add(menuName);
        keywords.add(searchQuery);
        keywords.addAll(MENU_KEYWORDS.getOrDefault(menuName, List.of()));
        return List.copyOf(keywords);
    }

    private int relevanceScore(RestaurantItem item, List<String> keywords) {
        String cat = item.category().toLowerCase(Locale.ROOT);
        String name = item.name().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");

        int score = 0;
        boolean catMatched = false;
        boolean nameMatched = false;

        for (String kw : keywords) {
            String k = kw.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            if (k.isEmpty()) {
                continue;
            }
            if (!catMatched && cat.contains(k)) {
                score += 3;
                catMatched = true;
            }
            if (!nameMatched && name.contains(k)) {
                score += 2;
                nameMatched = true;
            }
        }

        if (cat.contains("술집") || cat.contains("카페") || cat.contains("디저트")) {
            score -= 5;
        }
        return score;
    }

    private KakaoKeywordResponse callKakaoKeyword(
            String query,
            String categoryGroupCode,
            String x,
            String y,
            Integer radius,
            String sort
    ) {
        try {
            return restClient.get()
                    .uri(uriBuilder -> {
                        var b = uriBuilder
                                .path("/v2/local/search/keyword.json")
                                .queryParam("query", query)
                                .queryParam("size", (x == null) ? 1 : MAX_RESULTS);
                        if (categoryGroupCode != null) {
                            b.queryParam("category_group_code", categoryGroupCode);
                        }
                        if (x != null && y != null) {
                            b.queryParam("x", x).queryParam("y", y);
                        }
                        if (radius != null) {
                            b.queryParam("radius", radius);
                        }
                        if (sort != null) {
                            b.queryParam("sort", sort);
                        }
                        return b.build();
                    })
                    .header("Authorization", "KakaoAK " + kakaoRestApiKey)
                    .retrieve()
                    .body(KakaoKeywordResponse.class);
        } catch (RestClientResponseException e) {
            throw translateKakaoError(e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 로컬 API 연결에 실패했습니다.");
        }
    }

    private KakaoAddressResponse callKakaoAddress(String query) {
        try {
            return restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v2/local/search/address.json")
                            .queryParam("query", query)
                            .queryParam("size", 1)
                            .build())
                    .header("Authorization", "KakaoAK " + kakaoRestApiKey)
                    .retrieve()
                    .body(KakaoAddressResponse.class);
        } catch (RestClientResponseException e) {
            throw translateKakaoError(e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 주소 검색 API 연결에 실패했습니다.");
        }
    }

    private ResponseStatusException translateKakaoError(RestClientResponseException e) {
        int code = e.getStatusCode().value();
        String hint = switch (code) {
            case 401 -> "REST API 키가 올바르지 않거나 공백이 섞였습니다(Admin 키 사용 여부 확인).";
            case 403 -> "카카오 디벨로퍼스에서 카카오맵 활성화 상태가 ON인지 확인하세요.";
            default -> "카카오 응답을 확인하세요.";
        };
        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "카카오 API 호출 실패 (HTTP " + code + "): " + hint
        );
    }

    private double parseDouble(String raw, String fieldLabel) {
        try {
            return Double.parseDouble(raw);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "카카오 좌표 파싱 실패: " + fieldLabel);
        }
    }

    private Integer parseDistance(String raw) {
        if (!isNotBlank(raw)) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean isNotBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String safe(String s) {
        return (s == null) ? "" : s;
    }

    record KakaoKeywordResponse(List<KakaoKeywordDoc> documents) {
    }

    record KakaoKeywordDoc(
            String id,
            String place_name,
            String category_name,
            String phone,
            String address_name,
            String road_address_name,
            String x,
            String y,
            String place_url,
            String distance
    ) {
    }

    record KakaoAddressResponse(List<KakaoAddressDoc> documents) {
    }

    record KakaoAddressDoc(
            String address_name,
            String x,
            String y,
            KakaoRoadAddress road_address
    ) {
    }

    record KakaoRoadAddress(
            String address_name,
            String building_name
    ) {
    }
}
