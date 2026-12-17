package io.github.hirannor.hexadocs.adapter.ai.retrieval;

import java.util.Map;

record FusedSearchResult(
        String id,
        String content,
        Map<String, Object> metadata,
        Double vectorScore,
        Double bm25Score,
        double fusionScore
) {}