package com.papermind.postprocess;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class PaperChunkBuilder {

    public static final int MIN_CHUNK_LENGTH = 120;
    public static final int MAX_CHUNK_LENGTH = 1800;

    private static final Pattern SENTENCE = Pattern.compile(
            ".+?(?:[.!?。！？](?=\\s|$)|\\n\\n|$)",
            Pattern.DOTALL
    );

    public List<PaperChunk> build(Long paperId, List<ProcessedSection> sections) {
        List<PaperChunk> chunks = new ArrayList<>();
        int order = 1;
        for (ProcessedSection section : sections) {
            for (String content : splitSection(section.contentClean())) {
                if (content.length() < MIN_CHUNK_LENGTH && !chunks.isEmpty()) {
                    PaperChunk previous = chunks.getLast();
                    if (previous.sectionId().equals(section.sourceId())
                            && previous.contentClean().length() + content.length() + 1
                            <= MAX_CHUNK_LENGTH) {
                        String merged = previous.contentClean() + "\n" + content;
                        chunks.set(chunks.size() - 1, new PaperChunk(
                                previous.paperId(), previous.sectionId(),
                                previous.sectionTitle(), previous.sectionType(),
                                previous.startPage(), previous.endPage(), merged, merged,
                                estimateTokenCount(merged), previous.orderIndex(),
                                previous.sourceType()
                        ));
                        continue;
                    }
                }
                chunks.add(new PaperChunk(
                        paperId,
                        section.sourceId(),
                        section.title(),
                        section.sectionType(),
                        section.startPage(),
                        section.endPage(),
                        content,
                        content,
                        estimateTokenCount(content),
                        order++,
                        "SECTION"
                ));
            }
        }
        return chunks;
    }

    private List<String> splitSection(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        List<String> units = new ArrayList<>();
        for (String paragraph : content.split("\\n\\s*\\n+")) {
            String normalized = paragraph.replaceAll("\\s*\\n\\s*", " ").trim();
            if (normalized.length() <= MAX_CHUNK_LENGTH) {
                units.add(normalized);
            } else {
                units.addAll(splitLongParagraph(normalized));
            }
        }

        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String unit : units) {
            if (current.isEmpty() || current.length() + unit.length() + 2 <= MAX_CHUNK_LENGTH) {
                if (!current.isEmpty()) {
                    current.append("\n\n");
                }
                current.append(unit);
            } else {
                chunks.add(current.toString());
                current.setLength(0);
                current.append(unit);
            }
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private List<String> splitLongParagraph(String paragraph) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        Matcher matcher = SENTENCE.matcher(paragraph);
        while (matcher.find()) {
            String sentence = matcher.group().trim();
            if (sentence.length() > MAX_CHUNK_LENGTH) {
                if (!current.isEmpty()) {
                    result.add(current.toString());
                    current.setLength(0);
                }
                splitHard(sentence, result);
            } else if (current.isEmpty()
                    || current.length() + sentence.length() + 1 <= MAX_CHUNK_LENGTH) {
                if (!current.isEmpty()) {
                    current.append(' ');
                }
                current.append(sentence);
            } else {
                result.add(current.toString());
                current.setLength(0);
                current.append(sentence);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private void splitHard(String content, List<String> result) {
        int start = 0;
        while (start < content.length()) {
            int end = Math.min(content.length(), start + MAX_CHUNK_LENGTH);
            result.add(content.substring(start, end).trim());
            start = end;
        }
    }

    private int estimateTokenCount(String content) {
        long cjk = content.codePoints()
                .filter(codePoint -> Character.UnicodeScript.of(codePoint)
                        == Character.UnicodeScript.HAN)
                .count();
        long nonCjkCharacters = Math.max(0, content.length() - cjk);
        return Math.max(1, (int) Math.ceil(cjk + nonCjkCharacters / 4.0));
    }
}
