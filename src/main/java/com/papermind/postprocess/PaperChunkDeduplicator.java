package com.papermind.postprocess;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class PaperChunkDeduplicator {

    private static final int PREFIX_LENGTH = 120;

    public DeduplicationResult deduplicate(List<PaperChunk> chunks) {
        List<PaperChunk> kept = new ArrayList<>();
        int removed = 0;
        for (PaperChunk candidate : chunks) {
            int duplicateIndex = findDuplicate(kept, candidate);
            if (duplicateIndex < 0) {
                kept.add(candidate);
                continue;
            }
            PaperChunk existing = kept.get(duplicateIndex);
            if ("PAGE".equals(existing.sourceType()) && "SECTION".equals(candidate.sourceType())) {
                kept.set(duplicateIndex, candidate);
            }
            removed++;
        }
        return new DeduplicationResult(List.copyOf(kept), removed);
    }

    private int findDuplicate(List<PaperChunk> kept, PaperChunk candidate) {
        String candidateContent = candidate.contentClean();
        for (int index = 0; index < kept.size(); index++) {
            String existingContent = kept.get(index).contentClean();
            if (existingContent.equals(candidateContent)
                    || samePrefix(existingContent, candidateContent)
                    || containsShorter(existingContent, candidateContent)) {
                return index;
            }
        }
        return -1;
    }

    private boolean samePrefix(String left, String right) {
        if (left.length() < PREFIX_LENGTH || right.length() < PREFIX_LENGTH) {
            return false;
        }
        return left.regionMatches(0, right, 0, PREFIX_LENGTH);
    }

    private boolean containsShorter(String left, String right) {
        String shorter = left.length() <= right.length() ? left : right;
        String longer = left.length() > right.length() ? left : right;
        return shorter.length() >= PaperChunkBuilder.MIN_CHUNK_LENGTH
                && longer.contains(shorter);
    }

    public record DeduplicationResult(List<PaperChunk> chunks, int removedCount) {
    }
}
