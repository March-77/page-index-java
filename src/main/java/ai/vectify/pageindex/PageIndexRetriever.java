package ai.vectify.pageindex;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;

public class PageIndexRetriever {

    public List<RetrievalCandidate> retrieve(String query, PageIndex index, int topK) {
        String normalizedQuery = TextUtils.normalizeForSearch(TextUtils.requireNonBlank(query, "query"));
        if (normalizedQuery.isBlank()) {
            throw new IllegalArgumentException("query must contain searchable terms");
        }
        Objects.requireNonNull(index, "index");
        if (topK < 1) {
            throw new IllegalArgumentException("topK must be >= 1");
        }

        List<String> queryTokens = new ArrayList<>(new LinkedHashSet<>(TextUtils.tokenize(normalizedQuery)));
        List<ScoredSection> scoredSections = new ArrayList<>();

        for (IndexedSection section : index.sections()) {
            ScoredSection scoredSection = scoreSection(queryTokens, normalizedQuery, section);
            if (scoredSection.score() > 0.0d) {
                scoredSections.add(scoredSection);
            }
        }

        scoredSections.sort((left, right) -> {
            int scoreComparison = Double.compare(right.score(), left.score());
            if (scoreComparison != 0) {
                return scoreComparison;
            }

            int matchedComparison = Integer.compare(right.matchedTerms(), left.matchedTerms());
            if (matchedComparison != 0) {
                return matchedComparison;
            }

            int levelComparison = Integer.compare(right.section().level(), left.section().level());
            if (levelComparison != 0) {
                return levelComparison;
            }

            int lengthComparison = Integer.compare(left.section().text().length(), right.section().text().length());
            if (lengthComparison != 0) {
                return lengthComparison;
            }

            return Integer.compare(left.section().startOffset(), right.section().startOffset());
        });

        int limit = Math.min(topK, scoredSections.size());
        List<RetrievalCandidate> candidates = new ArrayList<>(limit);
        for (int indexPosition = 0; indexPosition < limit; indexPosition++) {
            ScoredSection scored = scoredSections.get(indexPosition);
            IndexedSection section = scored.section();
            candidates.add(new RetrievalCandidate(
                    indexPosition + 1,
                    scored.score(),
                    section.documentId(),
                    section.nodeId(),
                    section.title(),
                    section.summary(),
                    section.text()));
        }

        return candidates;
    }

    private ScoredSection scoreSection(List<String> queryTokens, String queryPhrase, IndexedSection section) {
        String normalizedTitle = TextUtils.normalizeForSearch(section.title());
        String normalizedSummary = TextUtils.normalizeForSearch(section.summary());
        String normalizedText = TextUtils.normalizeForSearch(section.text());

        MatchStats titleStats = matchStats(queryTokens, tokenFrequency(normalizedTitle));
        MatchStats summaryStats = matchStats(queryTokens, tokenFrequency(normalizedSummary));
        MatchStats bodyStats = matchStats(queryTokens, tokenFrequency(normalizedText));
        int titleRun = longestContiguousQueryRun(normalizedTitle, queryTokens);
        int summaryRun = longestContiguousQueryRun(normalizedSummary, queryTokens);
        int bodyRun = longestContiguousQueryRun(normalizedText, queryTokens);

        Set<String> matchedAnywhere = new HashSet<>();
        matchedAnywhere.addAll(titleStats.matchedTokens());
        matchedAnywhere.addAll(summaryStats.matchedTokens());
        matchedAnywhere.addAll(bodyStats.matchedTokens());

        if (matchedAnywhere.isEmpty()) {
            return new ScoredSection(section, 0.0d, 0);
        }

        int totalQueryTerms = queryTokens.size();
        double score = 0.0d;
        score += titleStats.coverage(totalQueryTerms) * 8.0d;
        score += titleStats.frequencyScore(totalQueryTerms) * 1.5d;
        score += summaryStats.coverage(totalQueryTerms) * 5.0d;
        score += summaryStats.frequencyScore(totalQueryTerms) * 1.0d;
        score += bodyStats.coverage(totalQueryTerms) * 2.5d;
        score += bodyStats.frequencyScore(totalQueryTerms) * 0.5d;
        score += (double) matchedAnywhere.size() / totalQueryTerms * 2.0d;

        if (matchedAnywhere.size() == totalQueryTerms) {
            score += 4.0d;
        }

        if (containsPhrase(normalizedTitle, queryPhrase)) {
            score += 6.0d;
        }
        if (containsPhrase(normalizedSummary, queryPhrase)) {
            score += 3.0d;
        }
        if (containsPhrase(normalizedText, queryPhrase)) {
            score += 1.5d;
        }
        if (containsTokensInOrder(normalizedText, queryTokens)) {
            score += 3.0d;
        }
        if (titleRun >= 2) {
            score += titleRun * 2.5d;
        }
        if (summaryRun >= 2) {
            score += summaryRun * 1.5d;
        }
        if (bodyRun >= 3) {
            score += bodyRun * 0.75d;
        }

        score += Math.min(section.level(), 4) * 0.2d;
        score += shorterSectionBoost(section.text());

        return new ScoredSection(section, score, matchedAnywhere.size());
    }

    private MatchStats matchStats(List<String> queryTokens, Map<String, Integer> frequencies) {
        Set<String> matchedTokens = new HashSet<>();
        int totalOccurrences = 0;
        for (String queryToken : queryTokens) {
            Integer count = frequencies.get(queryToken);
            if (count != null) {
                matchedTokens.add(queryToken);
                totalOccurrences += count;
            }
        }
        return new MatchStats(matchedTokens, totalOccurrences);
    }

    private Map<String, Integer> tokenFrequency(String normalizedText) {
        Map<String, Integer> frequencies = new HashMap<>();
        for (String token : TextUtils.tokenize(normalizedText)) {
            frequencies.merge(token, 1, Integer::sum);
        }
        return frequencies;
    }

    private boolean containsPhrase(String normalizedField, String normalizedQueryPhrase) {
        return !normalizedQueryPhrase.isBlank() && normalizedField.contains(normalizedQueryPhrase);
    }

    private boolean containsTokensInOrder(String normalizedField, List<String> queryTokens) {
        if (normalizedField.isBlank() || queryTokens.isEmpty()) {
            return false;
        }

        List<String> fieldTokens = TextUtils.tokenize(normalizedField);
        int queryIndex = 0;
        for (String fieldToken : fieldTokens) {
            if (fieldToken.equals(queryTokens.get(queryIndex))) {
                queryIndex++;
                if (queryIndex == queryTokens.size()) {
                    return true;
                }
            }
        }
        return false;
    }

    private int longestContiguousQueryRun(String normalizedField, List<String> queryTokens) {
        if (normalizedField.isBlank() || queryTokens.isEmpty()) {
            return 0;
        }

        List<String> fieldTokens = TextUtils.tokenize(normalizedField);
        int bestRun = 0;

        for (int queryStart = 0; queryStart < queryTokens.size(); queryStart++) {
            for (int fieldStart = 0; fieldStart < fieldTokens.size(); fieldStart++) {
                int runLength = 0;
                while (queryStart + runLength < queryTokens.size()
                        && fieldStart + runLength < fieldTokens.size()
                        && queryTokens.get(queryStart + runLength).equals(fieldTokens.get(fieldStart + runLength))) {
                    runLength++;
                }
                bestRun = Math.max(bestRun, runLength);
            }
        }

        return bestRun;
    }

    private double shorterSectionBoost(String text) {
        int length = text == null ? 0 : text.length();
        return Math.max(0.0d, 1.0d - Math.min(length, 2400) / 2400.0d) * 0.5d;
    }

    private record MatchStats(Set<String> matchedTokens, int totalOccurrences) {
        private double coverage(int totalQueryTerms) {
            return totalQueryTerms == 0 ? 0.0d : (double) matchedTokens.size() / totalQueryTerms;
        }

        private double frequencyScore(int totalQueryTerms) {
            if (totalQueryTerms == 0) {
                return 0.0d;
            }
            int cappedOccurrences = Math.min(totalOccurrences, totalQueryTerms * 2);
            return (double) cappedOccurrences / totalQueryTerms;
        }
    }

    private record ScoredSection(IndexedSection section, double score, int matchedTerms) {
    }
}
