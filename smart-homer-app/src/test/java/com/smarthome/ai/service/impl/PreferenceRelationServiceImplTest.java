package com.smarthome.ai.service.impl;

import com.smarthome.ai.mapper.preference.PreferenceOntologyMapper;
import com.smarthome.ai.service.preference.PreferenceRelationService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.smarthome.ai.service.impl.preference.PreferenceRelationServiceImpl;

class PreferenceRelationServiceImplTest {

    private PreferenceRelationServiceImpl service() {
        PreferenceOntologyMapper mapper = mock(PreferenceOntologyMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        return new PreferenceRelationServiceImpl(mapper);
    }

    @Test
    void shrimpIsSpecializationOfSeafood() {
        assertEquals(PreferenceRelationService.SPECIALIZATION,
                service().infer("过敏:虾", "过敏:海鲜"));
    }

    @Test
    void seafoodIsGeneralizationOfShrimp() {
        assertEquals(PreferenceRelationService.GENERALIZATION,
                service().infer("过敏:海鲜", "过敏:虾"));
    }

    @Test
    void seafoodIsSpecializationOfSeaProduct() {
        assertEquals(PreferenceRelationService.SPECIALIZATION,
                service().infer("过敏:海鲜", "过敏:海产品"));
    }

    @Test
    void differentCategoriesAreNotRelated() {
        assertEquals(PreferenceRelationService.NONE,
                service().infer("饮食:虾", "过敏:海鲜"));
    }

    @Test
    void sameTermIsSame() {
        assertEquals(PreferenceRelationService.SAME,
                service().infer("过敏:海鲜", "过敏:海鲜"));
    }
}
