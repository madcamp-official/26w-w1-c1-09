package com.madcamp.controller;

import com.madcamp.dto.SessionDtos.CardsResponse;
import com.madcamp.dto.SessionDtos.SettingsRequest;
import com.madcamp.dto.SessionDtos.KickRequest;
import com.madcamp.dto.SessionDtos.ProposalRequest;
import com.madcamp.dto.SessionDtos.HostActionRequest;
import com.madcamp.dto.SessionDtos.DecisionRequest;
import com.madcamp.dto.SessionDtos.JoinRequest;
import com.madcamp.dto.SessionDtos.JoinResponse;
import com.madcamp.dto.SessionDtos.ResultResponse;
import com.madcamp.dto.SessionDtos.SessionCreateResponse;
import com.madcamp.dto.SessionDtos.SessionStatusResponse;
import com.madcamp.dto.SessionDtos.SwipeBatchRequest;
import com.madcamp.dto.SessionDtos.SwipeBatchResponse;
import com.madcamp.service.SessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;

    @PostMapping
    public SessionCreateResponse createSession() {
        return sessionService.createSession();
    }

    @GetMapping("/{sessionId}")
    public SessionStatusResponse getSessionStatus(@PathVariable String sessionId) {
        return sessionService.getSessionStatus(sessionId);
    }

    @PostMapping("/{sessionId}/join")
    public JoinResponse joinSession(@PathVariable String sessionId, @RequestBody JoinRequest request) {
        return sessionService.joinSession(sessionId, request);
    }

    @PostMapping("/{sessionId}/start")
    public SessionStatusResponse startSession(
            @PathVariable String sessionId,
            @RequestBody(required = false) HostActionRequest request
    ) {
        return sessionService.startSession(sessionId, request);
    }

    @PostMapping("/{sessionId}/next")
    public SessionStatusResponse forceNextRound(
            @PathVariable String sessionId,
            @RequestBody(required = false) HostActionRequest request
    ) {
        return sessionService.forceNextRound(sessionId, request);
    }

    @PostMapping("/{sessionId}/settings")
    public SessionStatusResponse settings(@PathVariable String sessionId, @RequestBody SettingsRequest request) {
        return sessionService.settings(sessionId, request);
    }

    @PostMapping("/{sessionId}/kick")
    public SessionStatusResponse kick(@PathVariable String sessionId, @RequestBody KickRequest request) {
        return sessionService.kick(sessionId, request);
    }

    @PostMapping("/{sessionId}/finish")
    public SessionStatusResponse finish(@PathVariable String sessionId, @RequestBody HostActionRequest request) {
        return sessionService.finish(sessionId, request);
    }

    @PostMapping("/{sessionId}/decision")
    public SessionStatusResponse decideRound(
            @PathVariable String sessionId,
            @RequestBody DecisionRequest request
    ) {
        return sessionService.decideRound(sessionId, request);
    }

    @PostMapping("/{sessionId}/approve")
    public SessionStatusResponse approve(@PathVariable String sessionId, @RequestBody HostActionRequest request) {
        return sessionService.approve(sessionId, request);
    }

    @PostMapping("/{sessionId}/agree")
    public SessionStatusResponse agreement(@PathVariable String sessionId, @RequestBody ProposalRequest request) {
        return sessionService.agreement(sessionId, request);
    }

    @PostMapping("/{sessionId}/other-proposal")
    public SessionStatusResponse otherProposal(@PathVariable String sessionId, @RequestBody ProposalRequest request) {
        return sessionService.otherProposal(sessionId, request);
    }

    @PostMapping("/{sessionId}/retry")
    public SessionStatusResponse retry(@PathVariable String sessionId, @RequestBody HostActionRequest request) {
        return sessionService.retry(sessionId, request);
    }

    @GetMapping("/{sessionId}/cards")
    public CardsResponse getCards(
            @PathVariable String sessionId,
            @RequestParam(required = false) Integer round
    ) {
        return sessionService.getCards(sessionId, round);
    }

    @PostMapping("/{sessionId}/swipes")
    public SwipeBatchResponse submitSwipes(
            @PathVariable String sessionId,
            @RequestBody SwipeBatchRequest request
    ) {
        return sessionService.submitSwipes(sessionId, request);
    }

    @GetMapping("/{sessionId}/result")
    public ResultResponse getResult(@PathVariable String sessionId) {
        return sessionService.getResult(sessionId);
    }
    @GetMapping("/code/{inviteCode}")
    public SessionStatusResponse getSessionByInviteCode(@PathVariable String inviteCode) {
        return sessionService.getSessionByInviteCode(inviteCode);
    }
    
}
