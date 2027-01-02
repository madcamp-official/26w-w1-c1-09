package com.madcamp.controller;

import com.madcamp.dto.RestaurantDtos.RestaurantSearchRequest;
import com.madcamp.dto.RestaurantDtos.RestaurantSearchResponse;
import com.madcamp.dto.SessionDtos.ResultResponse;
import com.madcamp.service.KakaoMapService;
import com.madcamp.service.SessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class RestaurantController {

    private final KakaoMapService kakaoMapService;
    private final SessionService sessionService;

    @PostMapping("/{sessionId}/restaurants")
    public RestaurantSearchResponse searchRestaurants(
            @PathVariable String sessionId,
            @RequestBody RestaurantSearchRequest request
    ) {
        if (request != null && (request.menuName() == null || request.menuName().isBlank())) {
            return sessionService.searchRestaurantsForSession(sessionId, request);
        }
        return kakaoMapService.searchRestaurants(sessionId, request, null);
    }
}
