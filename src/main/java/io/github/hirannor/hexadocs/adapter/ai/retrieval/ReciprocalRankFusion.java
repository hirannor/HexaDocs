package io.github.hirannor.hexadocs.adapter.ai.retrieval;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
class ReciprocalRankFusion {

    List<FusedSearchResult> fuse(final List<RankedCandidate> vectorCandidates, final List<RankedCandidate> bm25Candidates, final int topK, final int rankConstant) {
        if (topK <= 0 || rankConstant <= 0) {
            throw new IllegalArgumentException("Ranking parameters must be positive");
        }

        final Map<String, CandidateAccumulator> candidates = new HashMap<>();

        accumulate(vectorCandidates, candidates, rankConstant, true);
        accumulate(bm25Candidates, candidates, rankConstant, false);

        return candidates.values().stream()
                .map(CandidateAccumulator::toResult)
                .sorted(Comparator.comparingDouble(FusedSearchResult::fusionScore).reversed().thenComparing(FusedSearchResult::id))
                .limit(topK)
                .toList();
    }

    private void accumulate(final List<RankedCandidate> ranking, final Map<String, CandidateAccumulator> candidates, final int rankConstant, final boolean vectorSearch) {
        final Set<String> seen = new HashSet<>();
        int rank = 0;

        for (final RankedCandidate candidate : ranking) {
            if (!seen.add(candidate.id())) {
                continue;
            }

            rank++;

            final CandidateAccumulator accumulator = candidates.computeIfAbsent(candidate.id(), ignored -> new CandidateAccumulator(candidate));

            accumulator.fusionScore += 1.0 / (rankConstant + (double) rank);

            if (vectorSearch) {
                accumulator.vectorScore = candidate.score();
            } else {
                accumulator.bm25Score = candidate.score();
            }
        }
    }

    private static final class CandidateAccumulator {

        private final RankedCandidate candidate;

        private Double vectorScore;
        private Double bm25Score;
        private double fusionScore;

        private CandidateAccumulator(final RankedCandidate candidate) {
            this.candidate = candidate;
        }

        private FusedSearchResult toResult() {
            return new FusedSearchResult(candidate.id(), candidate.content(), candidate.metadata(), vectorScore, bm25Score, fusionScore);
        }
    }
}