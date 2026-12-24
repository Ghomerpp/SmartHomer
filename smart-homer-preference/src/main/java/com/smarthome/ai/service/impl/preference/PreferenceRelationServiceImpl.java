package com.smarthome.ai.service.impl.preference;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarthome.ai.entity.preference.PreferenceOntology;
import com.smarthome.ai.mapper.preference.PreferenceOntologyMapper;
import com.smarthome.ai.service.preference.PreferenceRelationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PreferenceRelationServiceImpl implements PreferenceRelationService {

    private static final Logger log = LoggerFactory.getLogger(PreferenceRelationServiceImpl.class);
    private static final int MAX_DEPTH = 10;

    private final PreferenceOntologyMapper ontologyMapper;
    private volatile Map<String, String> parents;

    public PreferenceRelationServiceImpl(PreferenceOntologyMapper ontologyMapper) {
        this.ontologyMapper = ontologyMapper;
    }

    @Override
    public String infer(String newCanonicalKey, String existingCanonicalKey) {
        if (!StringUtils.hasText(newCanonicalKey) || !StringUtils.hasText(existingCanonicalKey)) {
            return NONE;
        }
        String newCategory = categoryOf(newCanonicalKey);
        String oldCategory = categoryOf(existingCanonicalKey);
        if (StringUtils.hasText(newCategory) && StringUtils.hasText(oldCategory)
                && !newCategory.equals(oldCategory)) {
            return NONE;
        }

        String newTerm = extractTerm(newCanonicalKey);
        String oldTerm = extractTerm(existingCanonicalKey);
        if (!StringUtils.hasText(newTerm) || !StringUtils.hasText(oldTerm)) {
            return NONE;
        }
        if (newTerm.equals(oldTerm)) {
            return SAME;
        }

        Map<String, String> map = ontology();
        if (isDescendant(newTerm, oldTerm, map)) {
            return SPECIALIZATION;
        }
        if (isDescendant(oldTerm, newTerm, map)) {
            return GENERALIZATION;
        }
        return NONE;
    }

    @Override
    public String extractTerm(String canonicalKey) {
        if (!StringUtils.hasText(canonicalKey)) {
            return "";
        }
        String value = canonicalKey.trim();
        int colon = Math.max(value.lastIndexOf(':'), value.lastIndexOf('：'));
        String term = colon >= 0 ? value.substring(colon + 1) : value;
        return normalize(term);
    }

    private String categoryOf(String canonicalKey) {
        if (!StringUtils.hasText(canonicalKey)) {
            return "";
        }
        String value = canonicalKey.trim();
        int colon = Math.max(value.lastIndexOf(':'), value.lastIndexOf('：'));
        if (colon <= 0) {
            return "";
        }
        return normalize(value.substring(0, colon));
    }

    private boolean isDescendant(String child, String ancestor, Map<String, String> map) {
        String current = child;
        for (int i = 0; i < MAX_DEPTH; i++) {
            String parent = map.get(current);
            if (!StringUtils.hasText(parent)) {
                return false;
            }
            if (parent.equals(ancestor)) {
                return true;
            }
            current = parent;
        }
        return false;
    }

    private String normalize(String value) {
        return value == null ? "" : value
                .replaceAll("[\\s\\p{Punct}，。；：、！？（）【】《》“”‘’·]+", "")
                .toLowerCase(Locale.ROOT);
    }

    private Map<String, String> ontology() {
        Map<String, String> current = parents;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (parents != null) {
                return parents;
            }
            Map<String, String> loaded = new HashMap<>();
            try {
                List<PreferenceOntology> rows = ontologyMapper.selectList(
                        new LambdaQueryWrapper<PreferenceOntology>()
                                .eq(PreferenceOntology::getStatus, 1));
                if (rows != null) {
                    for (PreferenceOntology row : rows) {
                        String child = normalize(row.getChildTerm());
                        String parent = normalize(row.getParentTerm());
                        if (StringUtils.hasText(child) && StringUtils.hasText(parent)) {
                            loaded.put(child, parent);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("偏好上下位关系表读取失败，使用内置词典: {}", e.getMessage());
            }
            if (loaded.isEmpty()) {
                loaded.putAll(defaultOntology());
            }
            parents = Map.copyOf(loaded);
            return parents;
        }
    }

    private Map<String, String> defaultOntology() {
        Map<String, String> map = new HashMap<>();
        map.put("虾", "海鲜");
        map.put("蟹", "海鲜");
        map.put("贝类", "海鲜");
        map.put("鱼", "海鲜");
        map.put("海鲜", "海产品");
        map.put("花生", "坚果");
        map.put("坚果", "食物");
        return map;
    }
}
