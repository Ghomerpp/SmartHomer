package com.smarthome.ai.service.preference;

import com.smarthome.ai.dto.req.preference.CreateCandidateRequest;
import com.smarthome.ai.dto.req.preference.ReviewCandidateRequest;
import com.smarthome.ai.dto.resp.preference.PreferenceCandidateView;
import com.smarthome.ai.dto.resp.preference.PreferenceView;

import java.util.List;

public interface PreferenceCandidateService {

    PreferenceCandidateView createCandidate(CreateCandidateRequest request);

    List<PreferenceCandidateView> listByStay(Long stayId);

    PreferenceCandidateView review(Long candidateId, ReviewCandidateRequest request);

    List<PreferenceView> listPreferencesByGuest(Long guestId);

    List<PreferenceCandidateView> listPending();
}
