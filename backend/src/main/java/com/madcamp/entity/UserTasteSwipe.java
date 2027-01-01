package com.madcamp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "user_taste_swipe", indexes = {
        @Index(name = "idx_user_taste_user_key", columnList = "user_key")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserTasteSwipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_key", nullable = false, length = 100)
    private String userKey;

    @Column(name = "menu_id", nullable = false)
    private Long menuId;

    @Column(nullable = false)
    private boolean liked;

    @Column(nullable = false, length = 20)
    private String source; // TASTE_TEST | SESSION

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public UserTasteSwipe(String userKey, Long menuId, boolean liked, String source) {
        this.userKey = userKey;
        this.menuId = menuId;
        this.liked = liked;
        this.source = source;
        this.createdAt = LocalDateTime.now();
    }
}
