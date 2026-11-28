package com.smarthome.ai.service;

import com.smarthome.ai.dto.req.CreateCandidateRequest;
import com.smarthome.ai.dto.req.ReviewCandidateRequest;
import com.smarthome.ai.dto.resp.PreferenceCandidateView;
import com.smarthome.ai.dto.resp.PreferenceView;

import java.util.List;

public interface PreferenceCandidateService {

    PreferenceCandidateView createCandidate(CreateCandidateRequest request);

    List<PreferenceCandidateView> listByStay(Long stayId);

    PreferenceCandidateView review(Long candidateId, ReviewCandidateRequest request);

    List<PreferenceView> listPreferencesByGuest(Long guestId);

    List<PreferenceCandidateView> listPending();
}
