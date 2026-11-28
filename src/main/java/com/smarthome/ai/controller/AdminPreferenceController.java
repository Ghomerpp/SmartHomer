package com.smarthome.ai.controller;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.CreateCandidateRequest;
import com.smarthome.ai.dto.req.ReviewCandidateRequest;
import com.smarthome.ai.dto.resp.PreferenceCandidateView;
import com.smarthome.ai.dto.resp.PreferenceView;
import com.smarthome.ai.service.PreferenceCandidateService;
import com.smarthome.ai.service.PreferenceExtractionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/preferences")
public class AdminPreferenceController {

    private final PreferenceCandidateService preferenceCandidateService;
    private final PreferenceExtractionService preferenceExtractionService;

    public AdminPreferenceController(PreferenceCandidateService preferenceCandidateService,
                                     PreferenceExtractionService preferenceExtractionService) {
        this.preferenceCandidateService = preferenceCandidateService;
        this.preferenceExtractionService = preferenceExtractionService;
    }

    @PostMapping("/candidates")
    public Result<PreferenceCandidateView> createCandidate(
            @Valid @RequestBody CreateCandidateRequest request) {
        return Result.success(preferenceCandidateService.createCandidate(request));
    }

    @GetMapping("/candidates")
    public Result<List<PreferenceCandidateView>> listCandidates(
            @RequestParam("stayId") Long stayId) {
        return Result.success(preferenceCandidateService.listByStay(stayId));
    }

    @PostMapping("/candidates/{id}/review")
    public Result<PreferenceCandidateView> review(
            @PathVariable("id") Long id,
            @Valid @RequestBody ReviewCandidateRequest request) {
        return Result.success(preferenceCandidateService.review(id, request));
    }

    @GetMapping("/by-guest/{guestId}")
    public Result<List<PreferenceView>> listPreferences(
            @PathVariable("guestId") Long guestId) {
        return Result.success(preferenceCandidateService.listPreferencesByGuest(guestId));
    }

    @PostMapping("/extract")
    public Result<List<PreferenceCandidateView>> extract(@RequestParam("stayId") Long stayId) {
        preferenceExtractionService.extractNow(stayId);
        return Result.success(preferenceCandidateService.listByStay(stayId));
    }

    @GetMapping("/candidates/pending")
    public Result<List<PreferenceCandidateView>> pending() {
        return Result.success(preferenceCandidateService.listPending());
    }

}
