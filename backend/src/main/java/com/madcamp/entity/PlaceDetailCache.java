package com.madcamp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlaceDetailCache {

    @Id
    private String placeId;

    @Column(columnDefinition = "TEXT")
    private String menuNames; // 줄바꿈(\n) 구분

    @Column(nullable = false)
    private int menuCount;

    private Double rating;
    private Integer reviewCount;

    @Column(nullable = false)
    private LocalDateTime fetchedAt;

    public PlaceDetailCache(String placeId, List<String> menus, Double rating, Integer reviewCount) {
        this.placeId = placeId;
        this.menuNames = (menus == null || menus.isEmpty()) ? "" : String.join("\n", menus);
        this.menuCount = (menus == null) ? 0 : menus.size();
        this.rating = rating;
        this.reviewCount = reviewCount;
        this.fetchedAt = LocalDateTime.now();
    }

    public List<String> getMenuList() {
        if (menuNames == null || menuNames.isBlank()) {
            return List.of();
        }
        return Arrays.stream(menuNames.split("\n"))
                .filter(s -> !s.isBlank())
                .toList();
    }

    public boolean isExpired(long ttlDays) {
        return fetchedAt.plusDays(ttlDays).isBefore(LocalDateTime.now());
    }
}