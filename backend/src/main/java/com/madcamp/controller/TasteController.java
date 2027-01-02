package com.madcamp.controller;

import com.madcamp.dto.TasteDtos.TasteCardsResponse;
import com.madcamp.dto.TasteDtos.TasteProfileResponse;
import com.madcamp.dto.TasteDtos.TasteSubmitRequest;
import com.madcamp.dto.TasteDtos.TasteStartResponse;
import com.madcamp.service.TasteService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/taste")
@RequiredArgsConstructor
public class TasteController {

    private final TasteService tasteService;

    @GetMapping("/start")
    public TasteStartResponse start(@RequestParam String userKey) {
        return tasteService.getTasteStart(userKey);
    }

    @GetMapping("/cards")
    public TasteCardsResponse getCards(@RequestParam(required = false) String userKey) {
        return tasteService.getTasteTestCards(userKey);
    }

    @PostMapping("/submit")
    public TasteProfileResponse submit(@RequestBody TasteSubmitRequest request) {
        return tasteService.submitTasteTest(request);
    }

    @GetMapping("/profile")
    public TasteProfileResponse getProfile(@RequestParam String userKey) {
        return tasteService.getProfile(userKey);
    }
}
