package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.config.KnowledgeProperties;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 按标题/段落/句子边界切分文本，并自动为每个切块继承最近的标题上下文
 * （文档标题 / 星期主题 / 餐段 / 分类），无需人工给每个 chunk 补标题。
 */
@Service
public class KnowledgeChunker {

    private static final Pattern DAY_PATTERN = Pattern.compile("周[一二三四五六日天]");
    private static final Pattern BOLD_CATEGORY = Pattern.compile("^\\*\\*([^*]{1,20})\\*\\*$");

    private final KnowledgeProperties properties;

    public KnowledgeChunker(KnowledgeProperties properties) {
        this.properties = properties;
    }

    public List<String> split(String text) {
        return chunk(text).stream().map(ChunkDraft::content).toList();
    }

    public List<ChunkDraft> chunk(String text) {
        if (text == null) {
            return List.of();
        }
        String normalized = text.replace("﻿", "")
                .replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) {
            return List.of();
        }

        int maxChars = Math.max(100, properties.getChunkMaxChars());
        int overlap = Math.max(0, Math.min(properties.getChunkOverlapChars(), maxChars / 2));

        List<ChunkDraft> chunks = new ArrayList<>();
        for (Block block : parseBlocks(normalized)) {
            splitBlock(block, maxChars, overlap, chunks);
        }
        return chunks;
    }

    private List<Block> parseBlocks(String text) {
        List<Block> blocks = new ArrayList<>();
        String[] headings = new String[7];
        String day = "";
        String meal = "";
        String category = "";
        StringBuilder current = new StringBuilder();

        String[] lines = text.split("\n", -1);
        for (String line : lines) {
            String trimmed = line.trim();
            int level = headingLevel(trimmed);
            if (level > 0) {
                flushBlock(current, headings, day, meal, category, blocks);
                String headingText = trimHeading(trimmed);
                headings[level] = headingText;
                for (int i = level + 1; i < headings.length; i++) {
                    headings[i] = null;
                }
                if (level <= 2) {
                    meal = "";
                    category = "";
                    String foundDay = findDay(headingText);
                    day = foundDay == null ? "" : foundDay;
                } else if (level == 3) {
                    category = "";
                    String foundMeal = findMeal(headingText);
                    if (foundMeal != null) {
                        meal = foundMeal;
                    }
                }
                continue;
            }

            Matcher bold = BOLD_CATEGORY.matcher(trimmed);
            if (bold.matches() && !trimmed.contains("：") && !trimmed.contains(":")) {
                flushBlock(current, headings, day, meal, category, blocks);
                category = bold.group(1).trim();
                current.append(line).append('\n');
                continue;
            }

            current.append(line).append('\n');
        }
        flushBlock(current, headings, day, meal, category, blocks);
        if (blocks.isEmpty() && StringUtils.hasText(text)) {
            blocks.add(new Block(text, "", "", "", ""));
        }
        return blocks;
    }

    private void flushBlock(StringBuilder current, String[] headings, String day,
                            String meal, String category, List<Block> blocks) {
        String content = current.toString().trim();
        current.setLength(0);
        if (!StringUtils.hasText(content)) {
            return;
        }
        List<String> parts = new ArrayList<>();
        for (int i = 1; i < headings.length; i++) {
            if (StringUtils.hasText(headings[i])) {
                parts.add(headings[i].trim());
            }
        }
        if (StringUtils.hasText(category)) {
            parts.add(category.trim());
        }
        String sectionPath = String.join(" / ", parts);
        blocks.add(new Block(content, sectionPath, day, meal, category));
    }

    private void splitBlock(Block block, int maxChars, int overlap, List<ChunkDraft> chunks) {
        String content = block.content();
        int start = 0;
        while (start < content.length()) {
            int end = Math.min(start + maxChars, content.length());
            if (end < content.length()) {
                int boundary = findBoundary(content, start, end, maxChars / 2);
                if (boundary > start) {
                    end = boundary;
                }
            }
            String chunk = content.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(new ChunkDraft(chunk, block.sectionPath(), block.dayOfWeek(),
                        block.meal(), block.category()));
            }
            if (end >= content.length()) {
                break;
            }
            start = Math.max(end - overlap, start + 1);
        }
    }

    private int headingLevel(String line) {
        if (!line.startsWith("#")) {
            return 0;
        }
        int level = 0;
        while (level < line.length() && line.charAt(level) == '#') {
            level++;
        }
        if (level > 6) {
            return 0;
        }
        if (level == line.length() || line.charAt(level) != ' ') {
            return 0;
        }
        return level;
    }

    private String trimHeading(String line) {
        int level = 0;
        while (level < line.length() && line.charAt(level) == '#') {
            level++;
        }
        return line.substring(level).trim();
    }

    private String findDay(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        Matcher matcher = DAY_PATTERN.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    private String findMeal(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        for (String meal : List.of("早餐", "午餐", "晚餐", "下午茶", "夜宵")) {
            if (text.contains(meal)) {
                return meal;
            }
        }
        return null;
    }

    private int findBoundary(String text, int start, int end, int minChunkChars) {
        int lowerBound = start + minChunkChars;
        for (int i = end; i > lowerBound; i--) {
            if (i >= 2 && text.charAt(i - 1) == '\n' && text.charAt(i - 2) == '\n') {
                return i;
            }
        }
        for (int i = end; i > lowerBound; i--) {
            char c = text.charAt(i - 1);
            if (c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?') {
                return i;
            }
        }
        for (int i = end; i > lowerBound; i--) {
            if (Character.isWhitespace(text.charAt(i - 1))) {
                return i;
            }
        }
        return end;
    }

    private record Block(String content, String sectionPath, String dayOfWeek,
                         String meal, String category) {
    }

    public record ChunkDraft(String content, String sectionPath, String dayOfWeek,
                             String meal, String category) {
    }
}
