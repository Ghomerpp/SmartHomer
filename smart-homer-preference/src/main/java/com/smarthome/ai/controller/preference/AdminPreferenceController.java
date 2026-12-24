package com.smarthome.ai.controller.preference;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.preference.CreateCandidateRequest;
import com.smarthome.ai.dto.req.preference.CreatePreferenceExtractionJobRequest;
import com.smarthome.ai.dto.req.preference.ReviewCandidateRequest;
import com.smarthome.ai.dto.resp.preference.PreferenceCandidateView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;
import com.smarthome.ai.service.preference.PreferenceCandidateService;
import com.smarthome.ai.service.preference.PreferenceExtractionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminPreferenceController {

    private final PreferenceCandidateService preferenceCandidateService;
    private final PreferenceExtractionService preferenceExtractionService;

    public AdminPreferenceController(PreferenceCandidateService preferenceCandidateService,
                                     PreferenceExtractionService preferenceExtractionService) {
        this.preferenceCandidateService = preferenceCandidateService;
        this.preferenceExtractionService = preferenceExtractionService;
    }

    @PostMapping("/preference-candidates")
    public Result<PreferenceCandidateView> createCandidate(
            @Valid @RequestBody CreateCandidateRequest request) {
        return Result.success(preferenceCandidateService.createCandidate(request));
    }

    @GetMapping("/preference-candidates")
    public Result<List<PreferenceCandidateView>> listCandidates(
            @RequestParam(value = "stayId", required = false) Long stayId,
            @RequestParam(value = "status", required = false) String status) {
        if (stayId != null) {
            return Result.success(preferenceCandidateService.listByStay(stayId));
        }
        return Result.success(preferenceCandidateService.listPending());
    }

    @PatchMapping("/preference-candidates/{id}")
    public Result<PreferenceCandidateView> review(
            @PathVariable("id") Long id,
            @Valid @RequestBody ReviewCandidateRequest request) {
        return Result.success(preferenceCandidateService.review(id, request));
    }

    @GetMapping("/guests/{guestId}/preferences")
    public Result<List<PreferenceView>> listPreferences(
            @PathVariable("guestId") Long guestId) {
        return Result.success(preferenceCandidateService.listPreferencesByGuest(guestId));
    }

    @PostMapping("/preference-extraction-jobs")
    public Result<List<PreferenceCandidateView>> extract(
            @Valid @RequestBody CreatePreferenceExtractionJobRequest request) {
        preferenceExtractionService.extractNow(request.stayId());
        return Result.success(preferenceCandidateService.listByStay(request.stayId()));
    }

}
