package com.madcamp.config;

import com.madcamp.entity.Menu;
import com.madcamp.repository.MenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class MenuDataInitializer implements ApplicationRunner {

    private final MenuRepository menuRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (menuRepository.count() > 0) {
            return;
        }

        List<Menu> menus = List.of(
                // 한식 (5)
                new Menu("비빔밥", "한식", "밥", "매운맛,감칠맛", "소고기,채소", "혼합", "달걀,대두", null),
                new Menu("김치찌개", "한식", "밥", "매운맛,짠맛,감칠맛", "돼지고기,채소", "국물", "대두", null),
                new Menu("불고기덮밥", "한식", "밥", "단맛,짠맛,감칠맛", "소고기,채소", "볶음", "대두,밀", null),
                new Menu("삼겹살구이", "한식", "기타", "짠맛,감칠맛", "돼지고기", "구이", "", null),
                new Menu("물냉면", "한식", "면", "신맛,단맛,짠맛", "소고기,채소", "국물", "달걀,밀", null),

                // 중식 (5)
                new Menu("짜장면", "중식", "면", "단맛,감칠맛", "돼지고기,채소", "볶음", "밀,대두", null),
                new Menu("짬뽕", "중식", "면", "매운맛,짠맛,감칠맛", "해산물,채소", "국물", "밀,갑각류", null),
                new Menu("중식 볶음밥", "중식", "밥", "짠맛,감칠맛", "돼지고기,채소", "볶음", "달걀,대두", null),
                new Menu("탕수육", "중식", "기타", "단맛,신맛", "돼지고기", "튀김", "밀,달걀", null),
                new Menu("마라탕", "중식", "면", "매운맛,짠맛,감칠맛", "소고기,채소", "국물", "대두,견과류", null),

                // 일식 (5)
                new Menu("돈까스", "일식", "기타", "짠맛,감칠맛", "돼지고기", "튀김", "밀,달걀", null),
                new Menu("가츠동", "일식", "밥", "단맛,짠맛,감칠맛", "돼지고기", "튀김", "밀,달걀,대두", null),
                new Menu("라멘", "일식", "면", "짠맛,감칠맛", "돼지고기,채소", "국물", "밀,달걀,대두", null),
                new Menu("초밥", "일식", "밥", "신맛,감칠맛", "해산물", "생식", "생선,대두", null),
                new Menu("우동", "일식", "면", "짠맛,감칠맛", "채소", "국물", "밀,대두,생선", null),

                // 양식 (5)
                new Menu("피자", "양식", "빵", "짠맛,감칠맛", "유제품,돼지고기", "구이", "밀,우유", null),
                new Menu("크림파스타", "양식", "면", "짠맛,감칠맛", "유제품,닭고기", "볶음", "밀,우유", null),
                new Menu("토마토파스타", "양식", "면", "신맛,감칠맛", "채소,소고기", "볶음", "밀", null),
                new Menu("수제버거", "양식", "빵", "짠맛,감칠맛", "소고기,채소,유제품", "구이", "밀,우유,달걀", null),
                new Menu("라자냐", "양식", "면", "짠맛,감칠맛", "소고기,유제품", "구이", "밀,우유", null),

                // 분식 (5)
                new Menu("떡볶이", "분식", "떡", "매운맛,단맛", "채소", "끓이기", "밀,대두,생선", null),
                new Menu("김밥", "분식", "밥", "짠맛,감칠맛", "채소,돼지고기", "혼합", "달걀,대두", null),
                new Menu("순대", "분식", "기타", "짠맛,감칠맛", "돼지고기", "찜", "", null),
                new Menu("라면", "분식", "면", "매운맛,짠맛,감칠맛", "채소", "국물", "밀,대두,달걀", null),
                new Menu("군만두", "분식", "기타", "짠맛,감칠맛", "돼지고기,채소", "튀김", "밀,대두", null)
        );

        menuRepository.saveAll(menus);
    }
}
