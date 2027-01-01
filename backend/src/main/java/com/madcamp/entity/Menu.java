package com.madcamp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Menu {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false)
    private String category;    // 한식, 중식, 일식, 양식, 분식

    @Column(nullable = false)
    private String carbType;    // 밥, 면, 빵, 떡, 기타

    @Column(nullable = false)
    private String tastes;      // 예: "매운맛,감칠맛"

    @Column(nullable = false)
    private String ingredients; // 예: "돼지고기,채소"

    @Column(nullable = false)
    private String cooking;     // 예: "국물", "튀김", "볶음", "구이", "찜", "혼합", "생식"

    @Column(nullable = false)
    private String allergens;   // 예: "밀,달걀" (없으면 "")

    @Column(nullable = false)
    private String venueTypes;  // 예: "일식,경양식,종합분식"

    @Column(nullable = false)
    private String searchKeyword; // 카카오 로컬 검색용 키워드

    private String imageUrl;

    public Menu(String name, String category, String carbType, String tastes,
                String ingredients, String cooking, String allergens,
                String venueTypes, String searchKeyword, String imageUrl) {
        this.name = name;
        this.category = category;
        this.carbType = carbType;
        this.tastes = tastes;
        this.ingredients = ingredients;
        this.cooking = cooking;
        this.allergens = (allergens == null) ? "" : allergens;
        this.venueTypes = (venueTypes == null || venueTypes.isBlank()) ? category : venueTypes;
        this.searchKeyword = (searchKeyword == null || searchKeyword.isBlank()) ? name : searchKeyword;
        this.imageUrl = imageUrl;
    }
}
