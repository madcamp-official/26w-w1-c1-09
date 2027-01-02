package com.madcamp.service;

import com.madcamp.dto.RestaurantDtos.ResolvedLocation;
import com.madcamp.dto.RestaurantDtos.RestaurantItem;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchRequest;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchResponse;
import com.madcamp.dto.SessionDtos.ResultResponse;
import com.madcamp.entity.GroupSession;
import com.madcamp.entity.PlaceDetailCache;
import com.madcamp.repository.GroupSessionRepository;
import com.madcamp.repository.PlaceDetailCacheRepository;
import java.util.HashSet;
import java.util.LinkedHashMap;
import com.madcamp.repository.MenuRepository;
import com.madcamp.entity.Menu;
import jakarta.annotation.PreDestroy;
import tools.jackson.databind.JsonNode;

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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class KakaoMapService {

    private static final int DEFAULT_RADIUS_METERS = 1000;
    private static final int MIN_RADIUS_METERS = 100;
    private static final int MAX_RADIUS_METERS = 20000;
    private static final int MAX_RESULTS = 15;
    private static final long CACHE_TTL_DAYS = 7;
    private static final int FULL_MENU_THRESHOLD = 7;
    private static final int MIN_VERIFIED_COUNT = 3;
    private static final int MAX_NEW_PANEL_FETCH = 15;

    // request.menuName()을 직접 넘겼을 때 카카오 로컬 검색용으로 변환 (공백 제거 키)
    private static final Map<String, String> SEARCH_QUERY_OVERRIDES = Map.ofEntries(
            Map.entry("후라이드치킨", "치킨"),
            Map.entry("양념치킨", "치킨"),
            Map.entry("간장치킨", "치킨"),
            Map.entry("모둠회", "횟집"),
            Map.entry("불고기덮밥", "불고기"),
            Map.entry("삼겹살구이", "삼겹살"),
            Map.entry("물냉면", "냉면"),
            Map.entry("비빔냉면", "냉면"),
            Map.entry("고등어구이", "생선구이"),
            Map.entry("잔치국수", "국수"),
            Map.entry("소갈비살", "소고기"),
            Map.entry("곱창구이", "곱창"),
            Map.entry("중식볶음밥", "중국집"),
            Map.entry("간짜장", "짜장면"),
            Map.entry("쟁반짜장", "짜장면"),
            Map.entry("잡채밥", "중국집"),
            Map.entry("마파두부덮밥", "중국집"),
            Map.entry("깐풍기", "중국집"),
            Map.entry("유린기", "중국집"),
            Map.entry("칠리새우", "중국집"),
            Map.entry("군만두", "중국집"),
            Map.entry("카레라이스", "카레"),
            Map.entry("부타동", "덮밥"),
            Map.entry("츠케멘", "라멘"),
            Map.entry("히레카츠", "돈까스"),
            Map.entry("카레우동", "카레"),
            Map.entry("크림파스타", "파스타"),
            Map.entry("토마토파스타", "파스타"),
            Map.entry("알리오올리오", "파스타"),
            Map.entry("로제파스타", "파스타"),
            Map.entry("봉골레파스타", "파스타"),
            Map.entry("라자냐", "파스타"),
            Map.entry("뇨끼", "파스타"),
            Map.entry("치킨버거", "버거"),
            Map.entry("브런치플래터", "브런치"),
            Map.entry("시저샐러드", "샐러드"),
            Map.entry("바베큐폭립", "패밀리레스토랑"),
            Map.entry("라면", "분식"),
            Map.entry("쫄면", "분식"),
            Map.entry("순대", "분식"),
            Map.entry("치즈돈까스", "돈까스"),
            Map.entry("로제떡볶이", "떡볶이"),
            Map.entry("라볶이", "떡볶이"),
            Map.entry("참치김밥", "김밥"),
            Map.entry("돈까스김밥", "김밥"),
            Map.entry("튀김모둠", "분식"),
            Map.entry("어묵탕", "분식"),
            Map.entry("비빔국수", "국수"),
            Map.entry("김치볶음밥", "분식"),
            Map.entry("치킨마요덮밥", "덮밥"),
            Map.entry("만두국", "만두")
    );

    // 메뉴판 텍스트 검증 전용 동의어 (공백 제거 키, 동일 음식의 표기 변형만 포함)
    private static final Map<String, List<String>> MENU_ITEM_SYNONYMS = Map.ofEntries(
            // 한식
            Map.entry("후라이드치킨", List.of("후라이드치킨", "프라이드치킨", "후라이드순살", "순살후라이드", "후라이드한마리", "후라이드반마리", "후라이드", "프라이드")),
            Map.entry("양념치킨", List.of("양념치킨", "순살양념치킨", "양념순살", "순살양념", "양념한마리")),
            Map.entry("간장치킨", List.of("간장치킨", "순살간장치킨", "간장순살", "간장한마리")),
            Map.entry("닭강정", List.of("닭강정", "순살닭강정")),
            Map.entry("돼지갈비", List.of("돼지갈비", "돼지양념갈비", "돼지왕갈비")),
            Map.entry("갈비찜", List.of("갈비찜", "소갈비찜")),
            Map.entry("모둠회", List.of("모둠회", "모듬회", "회모둠", "회모듬")),
            Map.entry("훠궈", List.of("훠궈", "훠궈샤브")),
            Map.entry("가라아게", List.of("가라아게", "카라아게", "가라아게정식")),
            Map.entry("장어덮밥", List.of("장어덮밥", "우나기동", "히츠마부시")),
            Map.entry("불고기덮밥", List.of("불고기덮밥", "소불고기덮밥")),
            Map.entry("순대국밥", List.of("순대국밥", "순대국", "순댓국")),
            Map.entry("삼겹살구이", List.of("삼겹살", "생삼겹")),
            Map.entry("물냉면", List.of("물냉면", "물냉")),
            Map.entry("비빔냉면", List.of("비빔냉면", "비냉")),
            Map.entry("순두부찌개", List.of("순두부찌개", "순두부")),
            Map.entry("설렁탕", List.of("설렁탕", "설농탕")),
            Map.entry("뼈해장국", List.of("뼈해장국", "뼈다귀해장국")),
            Map.entry("육개장", List.of("육개장", "육계장")),
            Map.entry("닭볶음탕", List.of("닭볶음탕", "닭도리탕")),
            Map.entry("고등어구이", List.of("고등어구이", "고등어정식", "자반고등어", "고등어")),
            Map.entry("소갈비살", List.of("소갈비살", "갈비살", "갈빗살")),
            Map.entry("곱창구이", List.of("곱창구이", "소곱창", "한우곱창", "곱창")),
            // 중식
            Map.entry("짜장면", List.of("짜장면", "자장면", "유니짜장", "옛날짜장")),
            Map.entry("중식볶음밥", List.of("볶음밥")),
            Map.entry("마라샹궈", List.of("마라샹궈", "마라상궈")),
            Map.entry("꿔바로우", List.of("꿔바로우", "꿔바로")),
            Map.entry("간짜장", List.of("간짜장", "간자장")),
            Map.entry("쟁반짜장", List.of("쟁반짜장", "쟁반자장")),
            Map.entry("마파두부덮밥", List.of("마파두부덮밥", "마파두부밥", "마파두부")),
            // 일식
            Map.entry("돈까스", List.of("돈까스", "돈가스", "돈카츠", "로스카츠", "등심카츠", "안심카츠", "히레카츠")),
            Map.entry("가츠동", List.of("가츠동", "카츠동", "까스동", "돈까스덮밥", "돈가스덮밥")),
            Map.entry("연어덮밥", List.of("연어덮밥", "사케동")),
            Map.entry("초밥", List.of("초밥", "스시")),
            Map.entry("소바", List.of("소바", "모밀", "메밀국수")),
            Map.entry("카레라이스", List.of("카레라이스", "카레덮밥", "카레", "커리")),
            Map.entry("규동", List.of("규동", "소고기덮밥")),
            Map.entry("텐동", List.of("텐동", "튀김덮밥")),
            Map.entry("부타동", List.of("부타동", "돼지고기덮밥")),
            Map.entry("마제소바", List.of("마제소바", "마제면")),
            Map.entry("츠케멘", List.of("츠케멘", "츠케면")),
            Map.entry("샤브샤브", List.of("샤브샤브", "샤부샤부")),
            Map.entry("히레카츠", List.of("히레카츠", "히레까스", "히레가스", "안심카츠", "안심돈까스", "안심돈가스")),
            Map.entry("카레우동", List.of("카레우동", "커리우동")),
            // 양식
            Map.entry("크림파스타", List.of("크림파스타", "크림스파게티", "까르보나라", "카르보나라", "알프레도", "투움바")),
            Map.entry("토마토파스타", List.of("토마토파스타", "토마토스파게티", "볼로네제", "뽀모도로", "포모도로", "아라비아따", "아마트리치아나")),
            Map.entry("리조또", List.of("리조또", "리조토", "리소토")),
            Map.entry("수제버거", List.of("수제버거", "버거", "햄버거")),
            Map.entry("알리오올리오", List.of("알리오올리오", "알리오에올리오", "오일파스타")),
            Map.entry("로제파스타", List.of("로제파스타", "로제스파게티")),
            Map.entry("봉골레파스타", List.of("봉골레파스타", "봉골레", "봉골레스파게티")),
            Map.entry("라자냐", List.of("라자냐", "라자니아")),
            Map.entry("뇨끼", List.of("뇨끼", "뇨키")),
            Map.entry("브런치플래터", List.of("브런치플래터", "브런치플레이트", "브런치세트", "브런치")),
            Map.entry("시저샐러드", List.of("시저샐러드", "씨저샐러드")),
            Map.entry("바베큐폭립", List.of("바베큐폭립", "바비큐폭립", "폭립", "백립")),
            // 분식
            Map.entry("떡볶이", List.of("떡볶이", "떡복이")),
            Map.entry("오므라이스", List.of("오므라이스", "오무라이스")),
            Map.entry("치즈돈까스", List.of("치즈돈까스", "치즈돈가스", "치즈카츠", "치즈돈카츠")),
            Map.entry("로제떡볶이", List.of("로제떡볶이", "로제떡복이")),
            Map.entry("돈까스김밥", List.of("돈까스김밥", "돈가스김밥", "돈카츠김밥")),
            Map.entry("튀김모둠", List.of("튀김모둠", "모둠튀김", "모듬튀김", "튀김모듬")),
            Map.entry("어묵탕", List.of("어묵탕", "오뎅탕")),
            Map.entry("치킨마요덮밥", List.of("치킨마요덮밥", "치킨마요")),
            Map.entry("만두국", List.of("만두국", "만둣국"))
    );

    private final GroupSessionRepository groupSessionRepository;
    private final PlaceDetailCacheRepository placeDetailCacheRepository;
    private final MenuRepository menuRepository;
    private volatile List<Menu> cachedCatalogMenus;
    private final String kakaoRestApiKey;
    private final RestClient restClient;
    private final RestClient panelRestClient;
    private final ExecutorService panelExecutor = Executors.newFixedThreadPool(8);

    public KakaoMapService(
            GroupSessionRepository groupSessionRepository,
            PlaceDetailCacheRepository placeDetailCacheRepository,
            MenuRepository menuRepository,
            @Value("${kakao.rest-api-key:}") String kakaoRestApiKey
    ) {
        this.groupSessionRepository = groupSessionRepository;
        this.placeDetailCacheRepository = placeDetailCacheRepository;
        this.menuRepository = menuRepository;
        this.kakaoRestApiKey = (kakaoRestApiKey == null) ? "" : kakaoRestApiKey.trim();

        SimpleClientHttpRequestFactory localFactory = new SimpleClientHttpRequestFactory();
        localFactory.setConnectTimeout(Duration.ofSeconds(5));
        localFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl("https://dapi.kakao.com")
                .requestFactory(localFactory)
                .build();

        SimpleClientHttpRequestFactory panelFactory = new SimpleClientHttpRequestFactory();
        panelFactory.setConnectTimeout(Duration.ofMillis(1500));
        panelFactory.setReadTimeout(Duration.ofMillis(2000));
        this.panelRestClient = RestClient.builder()
                .baseUrl("https://place-api.map.kakao.com")
                .requestFactory(panelFactory)
                .build();
    }

    @PreDestroy
    public void shutdownExecutor() {
        panelExecutor.shutdown();
    }

    public boolean isApiConfigured() {
        return !kakaoRestApiKey.isBlank();
    }

    public RestaurantSearchResponse searchRestaurants(String sessionId, RestaurantSearchRequest request) {
        return searchRestaurants(sessionId, request, null);
    }

    public RestaurantSearchResponse searchRestaurants(
            String sessionId,
            RestaurantSearchRequest request,
            ResultResponse sessionResult
    ) {
        if (kakaoRestApiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "KAKAO_REST_API_KEY 환경 변수가 설정되지 않았습니다."
            );
        }

        groupSessionRepository.findById(sessionId)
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
        ResolvedMenuTarget target = resolveMenuTarget(request.menuName(), sessionResult);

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

        List<RestaurantItem> restaurants = fetchNearbyRestaurants(target.menuName(), target.searchQuery(), origin, radius, sort);

        return new RestaurantSearchResponse(
                sessionId,
                target.menuName(),
                radius,
                sort,
                origin,
                restaurants.size(),
                restaurants
        );
    }

    private List<RestaurantItem> fetchNearbyRestaurants(
            String menuName,
            String searchQuery,
            ResolvedLocation origin,
            int radius,
            String sort
    ) {

        KakaoKeywordResponse response = callKakaoKeyword(
                searchQuery,
                "FD6",
                String.valueOf(origin.lng()),
                String.valueOf(origin.lat()),
                radius,
                sort
        );

        if (response == null || response.documents() == null || response.documents().isEmpty()) {
            return List.of();
        }

        List<KakaoKeywordDoc> docs = response.documents();
        List<String> placeIds = docs.stream().map(d -> safe(d.id())).filter(this::isNotBlank).toList();
        Map<String, PlaceDetailCache> detailMap = loadPlaceDetails(placeIds);

        List<RestaurantItem> tier1Verified = new ArrayList<>();
        List<RestaurantItem> tier2Ambiguous = new ArrayList<>();
        List<RestaurantItem> tier3Unmatched = new ArrayList<>();

        for (KakaoKeywordDoc doc : docs) {
            String pid = safe(doc.id());
            PlaceDetailCache detail = detailMap.get(pid);

            List<String> matchedMenus = (detail == null)
                    ? List.of()
                    : findMatchedMenus(detail.getMenuList(), menuName);
            boolean verified = !matchedMenus.isEmpty();

            boolean generalist = isGeneralist(detail, safe(doc.category_name()));
            RestaurantItem item = new RestaurantItem(
                    pid,
                    safe(doc.place_name()),
                    safe(doc.category_name()),
                    safe(doc.address_name()),
                    safe(doc.road_address_name()),
                    safe(doc.phone()),
                    parseDistance(doc.distance()),
                    parseDouble(doc.y(), "위도(y)"),
                    parseDouble(doc.x(), "경도(x)"),
                    safe(doc.place_url()),
                    detail != null ? detail.getRating() : null,
                    detail != null ? detail.getReviewCount() : null,
                    verified,
                    matchedMenus,
                    verified ? 1 : 0,
                    1,
                    generalist,
                    Map.of()
            );

            if (verified) {
                tier1Verified.add(item);
            } else if (detail == null || detail.getMenuCount() < FULL_MENU_THRESHOLD) {
                tier2Ambiguous.add(item);
            } else {
                tier3Unmatched.add(item);
            }
        }

        Comparator<RestaurantItem> comparator = buildComparator(sort);
        tier1Verified.sort(comparator);
        tier2Ambiguous.sort(comparator);
        tier3Unmatched.sort(comparator);

        List<RestaurantItem> finalResults = new ArrayList<>();
        if (tier1Verified.size() >= MIN_VERIFIED_COUNT) {
            finalResults.addAll(tier1Verified);
        } else if (!tier1Verified.isEmpty() || !tier2Ambiguous.isEmpty()) {
            finalResults.addAll(tier1Verified);
            finalResults.addAll(tier2Ambiguous);
        } else {
            finalResults.addAll(tier3Unmatched);
        }

        return finalResults;
    }

    private Map<String, PlaceDetailCache> loadPlaceDetails(List<String> placeIds) {
        Map<String, PlaceDetailCache> result = new HashMap<>();
        List<String> missingIds = new ArrayList<>();

        for (PlaceDetailCache cached : placeDetailCacheRepository.findAllById(placeIds)) {
            if (!cached.isExpired(CACHE_TTL_DAYS)) {
                result.put(cached.getPlaceId(), cached);
            }
        }
        for (String id : placeIds) {
            if (!result.containsKey(id)) {
                missingIds.add(id);
            }
        }

        if (missingIds.isEmpty()) {
            return result;
        }
        if (missingIds.size() > MAX_NEW_PANEL_FETCH) {
            missingIds = new ArrayList<>(missingIds.subList(0, MAX_NEW_PANEL_FETCH));
        }

        List<CompletableFuture<PlaceDetailCache>> futures = missingIds.stream()
                .map(id -> CompletableFuture.supplyAsync(() -> fetchFromPanel3(id), panelExecutor))
                .toList();

        List<PlaceDetailCache> toSave = new ArrayList<>();
        for (CompletableFuture<PlaceDetailCache> f : futures) {
            PlaceDetailCache fetched = f.join();
            if (fetched != null) {
                result.put(fetched.getPlaceId(), fetched);
                toSave.add(fetched);
            }
        }

        if (!toSave.isEmpty()) {
            placeDetailCacheRepository.saveAll(toSave);
        }
        return result;
    }

    private PlaceDetailCache fetchFromPanel3(String placeId) {
        try {
            Map<?, ?> root = panelRestClient.get()
                    .uri("/places/panel3/{id}", placeId)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://place.map.kakao.com/" + placeId)
                    .retrieve()
                    .body(Map.class);

            if (root == null || root.isEmpty()) {
                return null;
            }

            // 평점 & 리뷰 수 파싱
            Integer reviewCount = null;
            Double rating = null;
            Object reviewObj = root.get("kakaomap_review");
            if (reviewObj instanceof Map<?, ?> reviewMap) {
                Object scoreSetObj = reviewMap.get("score_set");
                if (scoreSetObj instanceof Map<?, ?> scoreSet) {
                    reviewCount = asInt(scoreSet.get("review_count"));
                    if (reviewCount != null && reviewCount > 0) {
                        rating = asDouble(scoreSet.get("average_score"));
                    }
                }
            }

            // 메뉴명 목록 파싱 (photos 배열 제외)
            Set<String> menus = new LinkedHashSet<>();
            collectMenuNames(root.get("menu"), menus);

            return new PlaceDetailCache(placeId, List.copyOf(menus), rating, reviewCount);
        } catch (Exception e) {
            return null;
        }
    }

    private void collectMenuNames(Object node, Set<String> out) {
        if (node == null) {
            return;
        }
        if (node instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                if ("photos".equals(key)) {
                    continue;
                }
                Object val = entry.getValue();
                if (val instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Map<?, ?>) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> itemMap) {
                            String name = extractMenuName(itemMap);
                            if (isNotBlank(name)) {
                                out.add(name.trim());
                            }
                        }
                    }
                } else {
                    collectMenuNames(val, out);
                }
            }
        } else if (node instanceof List<?> list) {
            for (Object child : list) {
                collectMenuNames(child, out);
            }
        }
    }

    private String extractMenuName(Map<?, ?> item) {
        for (String field : List.of("name", "menu", "menuName")) {
            Object val = item.get(field);
            if (val instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return null;
    }
    
    private Integer asInt(Object val) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private Double asDouble(Object val) {
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        if (val instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    // 뒤에 붙는 별도 음식 종류는 원래 메뉴의 변형으로 계산하지 않는다.
    private static final List<String> DIFFERENT_DISH_SUFFIXES = List.of(
            "김밥", "덮밥", "버거", "샌드위치", "주먹밥", "볶음밥",
            "피자", "파스타", "샐러드", "우동", "라면"
    );

    static List<String> findMatchedMenus(List<String> storeMenus, String menuName) {
        if (storeMenus == null || storeMenus.isEmpty()) return List.of();
        String normKey = normalizeText(menuName);
        if (normKey.isEmpty()) return List.of();

        Set<String> patterns = new LinkedHashSet<>();
        patterns.add(normKey);
        for (String syn : MENU_ITEM_SYNONYMS.getOrDefault(normKey, List.of())) {
            patterns.add(normalizeText(syn));
        }

        // 이름이 정확히 맞는 항목, 동의어, 일반적인 이름 변형 순으로 반환한다.
        Map<String, Integer> matched = new LinkedHashMap<>();
        for (String rawMenu : storeMenus) {
            String normMenu = normalizeText(rawMenu);
            if (normMenu.isEmpty() || isExtraMenu(normMenu)) continue;
            int rank = Integer.MAX_VALUE;
            for (String pattern : patterns) {
                if (pattern.isEmpty()) continue;
                if (normMenu.equals(pattern)) {
                    rank = Math.min(rank, pattern.equals(normKey) ? 0 : 1);
                } else if (matchesDishVariant(normMenu, normKey, pattern)) {
                    rank = Math.min(rank, 2);
                }
            }
            if (rank != Integer.MAX_VALUE) matched.merge(rawMenu, rank, Math::min);
        }
        return matched.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
    }

    private static boolean isExtraMenu(String normalizedMenu) {
        String name = normalizedMenu
                .replaceAll("\\([^)]*\\)|\\[[^]]*\\]", "")
                .replaceFirst("[0-9,]+원$", "");
        return name.startsWith("추가") || name.startsWith("토핑추가")
                || name.matches(".*(?:사리|소스|토핑|추가|리필|육수|가루|시즈닝)(?:[0-9]+(?:원|개|g|ml)?)?$");
    }

    private static boolean matchesDishVariant(String menu, String target, String pattern) {
        // '후라이드'라는 짧은 이름은 후라이드새우와 혼동하지 않도록
        // 명시적인 치킨 이름 또는 일반적인 치킨 수량/부위 표기만 허용한다.
        if (pattern.equals("후라이드") || pattern.equals("프라이드")) {
            return menu.matches("(?:순살|뼈|오리지널)?" + pattern
                    + "(?:치킨|순살|한마리|반마리|윙|콤보|정식|세트)+");
        }

        for (int start = menu.indexOf(pattern); start >= 0;
             start = menu.indexOf(pattern, start + 1)) {
            String tail = menu.substring(start + pattern.length());
            if (DIFFERENT_DISH_SUFFIXES.stream().anyMatch(suffix ->
                    tail.startsWith(suffix) && !target.endsWith(suffix))) {
                continue;
            }
            // 수제버거와 치킨버거는 별도 카탈로그 항목이므로 일반 버거 검색과 구분한다.
            if (target.equals("수제버거") && (menu.contains("치킨버거") || menu.contains("새우버거"))
                    && !menu.contains("수제버거")) continue;
            // 돼지갈비찜이 소갈비찜으로 확인되는 것을 방지한다.
            if (target.equals("갈비찜") && menu.contains("돼지")) continue;
            return true;
        }
        return false;
    }

    private Comparator<RestaurantItem> buildComparator(String sort) {
        if ("distance".equals(sort)) {
            return Comparator.comparingInt(
                    item -> item.distanceMeters() == null ? Integer.MAX_VALUE : item.distanceMeters()
            );
        }
        return (a, b) -> {
            int cmp = Double.compare(compositeScore(b), compositeScore(a));
            if (cmp != 0) {
                return cmp;
            }
            int da = (a.distanceMeters() == null) ? Integer.MAX_VALUE : a.distanceMeters();
            int db = (b.distanceMeters() == null) ? Integer.MAX_VALUE : b.distanceMeters();
            return Integer.compare(da, db);
        };
    }

    private double compositeScore(RestaurantItem item) {
        // 베이지안 보정 평점 (리뷰 0건이면 중립값 3.5)
        int v = (item.reviewCount() != null && item.reviewCount() > 0) ? item.reviewCount() : 0;
        double r = (v > 0 && item.rating() != null) ? item.rating() : 3.5;
        double bayesianRating = (v * r + 10.0 * 3.5) / (v + 10.0);

        double distKm = (item.distanceMeters() == null) ? 1.0 : item.distanceMeters() / 1000.0;
        double distPenalty = distKm * 0.3;

        String cat = item.category().toLowerCase(Locale.ROOT);
        double venuePenalty = (cat.contains("술집") || cat.contains("카페") || cat.contains("디저트")) ? -2.0 : 0.0;

        return bayesianRating - distPenalty + venuePenalty;
    }

    private static String normalizeText(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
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

    /**
     * 다중 참여자 LIKE 역매칭:
     * 여러 검색 키워드로 주변 식당을 모은 뒤, panel3 메뉴판에서 각 참여자의 LIKE 메뉴를
     * 동시에 해결할 수 있는 식당을 커버 인원, 전문점 여부, 슈퍼 좋아요 충족 인원 순으로 반환합니다.
     */
    public List<RestaurantItem> searchForGroup(
            ResolvedLocation origin,
            int radiusMeters,
            String sort,
            Map<String, List<String>> likesByParticipant,
            List<String> searchQueries
    ) {
        return searchForGroup(origin, radiusMeters, sort, likesByParticipant, Map.of(), searchQueries);
    }

    public List<RestaurantItem> searchForGroup(
            ResolvedLocation origin,
            int radiusMeters,
            String sort,
            Map<String, List<String>> likesByParticipant,
            Map<String, String> superLikesByParticipant,
            List<String> searchQueries
    ) {
        if (kakaoRestApiKey.isBlank() || origin == null
                || likesByParticipant == null || likesByParticipant.isEmpty()
                || searchQueries == null || searchQueries.isEmpty()) {
            return List.of();
        }

        int radius = Math.max(MIN_RADIUS_METERS, Math.min(MAX_RADIUS_METERS, radiusMeters));
        String normalizedSort = normalizeSort(sort);

        List<String> distinctQueries = searchQueries.stream()
                .filter(this::isNotBlank)
                .map(String::trim)
                .distinct()
                .limit(5)
                .toList();

        List<List<KakaoKeywordDoc>> queryPages = new ArrayList<>();
        for (String query : distinctQueries) {
            KakaoKeywordResponse res = callKakaoKeyword(
                    query,
                    "FD6",
                    String.valueOf(origin.lng()),
                    String.valueOf(origin.lat()),
                    radius,
                    normalizedSort
            );
            if (res == null || res.documents() == null) {
                continue;
            }
            queryPages.add(res.documents().stream()
                    .filter(doc -> doc != null && isNotBlank(safe(doc.id())))
                    .toList());
        }

        Map<String, KakaoKeywordDoc> mergedDocs = new LinkedHashMap<>();
        for (KakaoKeywordDoc doc : GroupRestaurantRanking.interleaveDistinct(queryPages, KakaoKeywordDoc::id)) {
            mergedDocs.put(doc.id(), doc);
        }

        if (mergedDocs.isEmpty()) {
            return List.of();
        }

        List<String> placeIds = new ArrayList<>(mergedDocs.keySet());
        Map<String, PlaceDetailCache> detailMap = loadPlaceDetails(placeIds);
        int totalParticipants = likesByParticipant.size();

        List<RestaurantItem> candidates = new ArrayList<>();
        for (Map.Entry<String, KakaoKeywordDoc> entry : mergedDocs.entrySet()) {
            String pid = entry.getKey();
            KakaoKeywordDoc doc = entry.getValue();
            PlaceDetailCache detail = detailMap.get(pid);
            if (detail == null || detail.getMenuList().isEmpty()) {
                continue;
            }

            GroupMenuMatches matches = matchGroupMenus(detail.getMenuList(), likesByParticipant, superLikesByParticipant);
            Map<String, String> participantMatches = matches.participantMatches();
            Set<String> matchedMenusSet = new LinkedHashSet<>(participantMatches.values());

            int covered = participantMatches.size();
            if (covered == 0) {
                continue;
            }

            boolean generalist = isGeneralist(detail, safe(doc.category_name()));
            candidates.add(new RestaurantItem(
                    pid,
                    safe(doc.place_name()),
                    safe(doc.category_name()),
                    safe(doc.address_name()),
                    safe(doc.road_address_name()),
                    safe(doc.phone()),
                    parseDistance(doc.distance()),
                    parseDouble(doc.y(), "위도(y)"),
                    parseDouble(doc.x(), "경도(x)"),
                    safe(doc.place_url()),
                    detail.getRating(),
                    detail.getReviewCount(),
                    true,
                    new ArrayList<>(matchedMenusSet),
                    covered,
                    totalParticipants,
                    generalist,
                    participantMatches,
                    matches.superLikeMatches().size(),
                    superLikesByParticipant.size(),
                    matches.superLikeMatches()
            ));
        }

        Comparator<RestaurantItem> baseComparator = buildComparator(normalizedSort);
        candidates.sort(GroupRestaurantRanking.comparator(baseComparator));

        // 분할 후보는 캐시에서 이미 확인된 식당까지 모두 활용한다.
        // 일반 결과 화면의 15개 제한은 세션 응답을 만들 때 적용한다.
        return candidates;
    }

    record GroupMenuMatches(Map<String, String> participantMatches, Map<String, String> superLikeMatches) {
    }

    static GroupMenuMatches matchGroupMenus(List<String> storeMenus,
                                           Map<String, List<String>> likesByParticipant,
                                           Map<String, String> superLikesByParticipant) {
        Map<String, String> participantMatches = new LinkedHashMap<>();
        Map<String, String> superLikeMatches = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : likesByParticipant.entrySet()) {
            String label = entry.getKey();
            String superMenu = superLikesByParticipant.get(label);
            if (superMenu != null) {
                List<String> hits = findMatchedMenus(storeMenus, superMenu);
                if (!hits.isEmpty()) {
                    participantMatches.put(label, hits.get(0));
                    superLikeMatches.put(label, hits.get(0));
                    continue;
                }
            }
            if (entry.getValue() == null) continue;
            for (String likedMenu : entry.getValue()) {
                List<String> hits = findMatchedMenus(storeMenus, likedMenu);
                if (!hits.isEmpty()) {
                    participantMatches.put(label, hits.get(0));
                    break;
                }
            }
        }
        return new GroupMenuMatches(participantMatches, superLikeMatches);
    }

    /**
     * 전문점 vs 종합식당(보험) 판별:
     * - 카테고리에 '종합분식' 또는 '도시락' 포함 -> 종합식당
     * - 매칭된 대분류 >= 3 또는 (대분류 >= 2 && 대표개념 >= 7) -> 종합식당
     */
    public boolean isGeneralist(PlaceDetailCache detail, String categoryName) {
        String cat = safe(categoryName);
        if (cat.contains("종합분식") || cat.contains("도시락")) {
            return true;
        }
        if (detail == null || detail.getMenuList().isEmpty()) {
            return false;
        }

        List<Menu> catalog = getCatalogMenus();
        List<String> storeMenus = detail.getMenuList();
        int conceptCount = 0;
        Set<String> matchedCategories = new HashSet<>();

        for (Menu m : catalog) {
            if (!findMatchedMenus(storeMenus, m.getName()).isEmpty()) {
                conceptCount++;
                if (m.getCategory() != null && !m.getCategory().isBlank()) {
                    matchedCategories.add(m.getCategory().trim());
                }
            }
        }
        return matchedCategories.size() >= 3 || (matchedCategories.size() >= 2 && conceptCount >= 7);
    }

    private List<Menu> getCatalogMenus() {
        List<Menu> menus = this.cachedCatalogMenus;
        if (menus == null || menus.isEmpty()) {
            menus = menuRepository.findAll();
            if (!menus.isEmpty()) {
                this.cachedCatalogMenus = menus;
            }
        }
        return menus;
    }

    private ResolvedMenuTarget resolveMenuTarget(String requestedMenuName, ResultResponse result) {
        if (requestedMenuName != null && !requestedMenuName.isBlank()) {
            String menuName = requestedMenuName.trim();
            String searchQuery = SEARCH_QUERY_OVERRIDES.getOrDefault(normalizeText(menuName), menuName);
            return new ResolvedMenuTarget(menuName, searchQuery);
        }

        if (result == null || result.recommendedMenu() == null || result.recommendedMenu().name() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "추천된 최종 메뉴가 없습니다. menuName을 직접 지정해 주세요."
            );
        }

        String menuName = result.recommendedMenu().name().trim();
        String searchQuery = (result.searchKeyword() != null && !result.searchKeyword().isBlank())
                ? result.searchKeyword().trim()
                : SEARCH_QUERY_OVERRIDES.getOrDefault(normalizeText(menuName), menuName);
        return new ResolvedMenuTarget(menuName, searchQuery);
    }

    private record ResolvedMenuTarget(String menuName, String searchQuery) {
    }

    public ResolvedLocation resolveLocation(String locationQuery) {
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