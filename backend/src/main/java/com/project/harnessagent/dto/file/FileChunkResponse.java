package com.project.harnessagent.dto.file;

public record FileChunkResponse(
        String id,
        int index,
        int tokens,
        String text,
        boolean vectorized) {
}
