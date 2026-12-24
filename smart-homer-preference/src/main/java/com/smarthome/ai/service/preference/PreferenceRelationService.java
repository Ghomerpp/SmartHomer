package com.smarthome.ai.service.preference;

/**
 * 偏好词上下位关系判断：虾 ⊂ 海鲜 ⊂ 海产品。
 */
public interface PreferenceRelationService {

    String NONE = "NONE";
    String SAME = "SAME";
    String SPECIALIZATION = "SPECIALIZATION";
    String GENERALIZATION = "GENERALIZATION";

    /**
     * 判断新标准键相对已有标准键的关系。
     * GENERALIZATION 表示新偏好更宽泛，SPECIALIZATION 表示更具体。
     */
    String infer(String newCanonicalKey, String existingCanonicalKey);

    String extractTerm(String canonicalKey);
}
