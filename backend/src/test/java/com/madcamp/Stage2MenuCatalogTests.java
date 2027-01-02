package com.madcamp;

import com.madcamp.config.MenuDataInitializer;
import com.madcamp.entity.Menu;
import com.madcamp.repository.MenuRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:picknic-stage2;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "kakao.rest-api-key="
})
class Stage2MenuCatalogTests {
    @Autowired MenuRepository menus;
    @Autowired MenuDataInitializer initializer;

    @Test
    void newMenusAreInsertedWithoutReplacingExistingIds() {
        List<Menu> initial = menus.findAll();
        Set<String> names = initial.stream().map(Menu::getName).collect(Collectors.toSet());
        assertTrue(names.containsAll(List.of("후라이드치킨", "양념치킨", "간장치킨", "닭강정",
                "감자탕", "돼지갈비", "갈비찜", "닭발", "모둠회", "훠궈", "가라아게", "장어덮밥")));
        assertTrue(initial.size() >= 112);
        var ids = initial.stream().collect(Collectors.toMap(Menu::getName, Menu::getId));
        initializer.run(new DefaultApplicationArguments(new String[0]));
        assertEquals(ids, menus.findAll().stream().collect(Collectors.toMap(Menu::getName, Menu::getId)));

        Menu fried = initial.stream().filter(m -> m.getName().equals("후라이드치킨")).findFirst().orElseThrow();
        assertEquals("치킨", fried.getSearchKeyword());
        assertEquals("치킨전문점", fried.getVenueTypes());
        assertEquals("튀김", fried.getCooking());
        assertTrue(fried.getAllergens().contains("밀"));
    }
}
