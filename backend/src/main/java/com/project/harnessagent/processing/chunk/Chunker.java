package com.project.harnessagent.processing.chunk;

import com.project.harnessagent.processing.config.WorkflowConfig.ChunkSpec;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 段落优先、按标点断句、可配置长度与重叠。相同输入与配置必须得到相同结果。
 */
@Component
public class Chunker {

    public List<String> chunk(String text, ChunkSpec spec) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        List<String> units = new ArrayList<>();
        for (String paragraph : normalized.split(java.util.regex.Pattern.quote(
                spec.paragraphSeparator()), -1)) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() <= spec.maxChars()) {
                units.add(trimmed);
            } else {
                units.addAll(splitLongParagraph(trimmed, spec));
            }
        }
        if (units.isEmpty()) {
            return List.of();
        }

        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder(units.get(0));
        for (int i = 1; i < units.size(); i++) {
            String unit = units.get(i);
            int separatorLength = 1;
            if (current.length() + separatorLength + unit.length() <= spec.maxChars()) {
                current.append('\n').append(unit);
                continue;
            }
            chunks.add(current.toString());
            String tail = overlapTail(current.toString(), spec);
            current = new StringBuilder();
            if (!tail.isEmpty() && tail.length() + separatorLength + unit.length()
                    <= spec.maxChars()) {
                current.append(tail).append('\n');
            }
            current.append(unit);
            if (current.length() > spec.maxChars()) {
                // 极端情况（单句过长）在 splitLongParagraph 已保证不超过上限，
                // 这里只兜底：超限时先产出，避免丢失内容。
                chunks.add(current.toString());
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private List<String> splitLongParagraph(String paragraph, ChunkSpec spec) {
        List<String> sentences = splitSentences(paragraph, spec.sentencePunctuation());
        List<String> units = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : sentences) {
            if (sentence.isEmpty()) {
                continue;
            }
            if (sentence.length() > spec.maxChars()) {
                if (!current.isEmpty()) {
                    units.add(current.toString());
                    current.setLength(0);
                }
                units.addAll(hardSplit(sentence, spec));
                continue;
            }
            if (current.length() + sentence.length() <= spec.maxChars()) {
                current.append(sentence);
            } else {
                units.add(current.toString());
                current = new StringBuilder(sentence);
            }
        }
        if (!current.isEmpty()) {
            units.add(current.toString());
        }
        return units;
    }

    private List<String> splitSentences(String text, String punctuation) {
        List<String> sentences = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            current.append(ch);
            if (punctuation.indexOf(ch) >= 0) {
                sentences.add(current.toString().trim());
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            sentences.add(current.toString().trim());
        }
        return sentences;
    }

    private List<String> hardSplit(String sentence, ChunkSpec spec) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < sentence.length()) {
            int end = Math.min(sentence.length(), start + spec.maxChars());
            parts.add(sentence.substring(start, end));
            start = end;
        }
        return parts;
    }

    /** 取上一片末尾的 overlapChars，尽量从标点后开始，避免把句子截断。 */
    private String overlapTail(String chunk, ChunkSpec spec) {
        int overlap = spec.overlapChars();
        if (overlap <= 0 || chunk.isEmpty()) {
            return "";
        }
        int start = Math.max(0, chunk.length() - overlap);
        String tail = chunk.substring(start);
        for (int i = 0; i < tail.length(); i++) {
            if (spec.sentencePunctuation().indexOf(tail.charAt(i)) >= 0) {
                String candidate = tail.substring(i + 1).trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return tail.trim();
    }
}
