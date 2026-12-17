package io.github.hirannor.hexadocs.adapter.ai.retrieval;

import java.util.Map;

record RankedCandidate(
        String id,
        String content,
        Map<String, Object> metadata,
        double score
) {}