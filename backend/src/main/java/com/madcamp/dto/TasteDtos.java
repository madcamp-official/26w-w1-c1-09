package com.madcamp.dto;

import com.madcamp.dto.SessionDtos.MenuCardDto;
import com.madcamp.dto.SessionDtos.SwipeItem;

import java.util.List;

public final class TasteDtos {

    private TasteDtos() {
    }

    public record TasteCardsResponse(
            int count,
            List<MenuCardDto> cards
    ) {
    }

    public record TasteStartResponse(
            TasteProfileResponse profile,
            TasteCardsResponse cards
    ) {
    }

    public record TasteSubmitRequest(
            String userKey,
            List<SwipeItem> responses
    ) {
    }

    public record TasteProfileResponse(
            String userKey,
            int totalSwipes,
            boolean personalized,
            String tasteType,
            String summary,
            List<String> topTags,
            List<String> dislikedTags,
            String badgeText
    ) {
    }
}
