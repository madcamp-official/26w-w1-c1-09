package com.madcamp.repository;

import com.madcamp.entity.UserTasteSwipe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface UserTasteSwipeRepository extends JpaRepository<UserTasteSwipe, Long> {
    List<UserTasteSwipe> findByUserKeyOrderByCreatedAtDesc(String userKey);
    List<UserTasteSwipe> findByUserKeyInOrderByCreatedAtDesc(Collection<String> userKeys);
    long countByUserKey(String userKey);

    @Query("SELECT s.menuId, s.liked, COUNT(s) FROM UserTasteSwipe s GROUP BY s.menuId, s.liked")
    List<Object[]> countGlobalFeedbackByMenu();
}
