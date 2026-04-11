package ai.vectify.pageindex;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PageIndexBuilder {

    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");
    private static final Pattern NUMBERED_HEADING = Pattern.compile("^(\\d+(?:\\.\\d+){0,5})(?:[.):])?\\s+(.+?)\\s*$");
    private static final Pattern KEYWORD_HEADING = Pattern.compile(
            "^(PART|CHAPTER|SECTION|SCENE|ACT|APPENDIX|BOOK|VOLUME)\\b.*$",
            Pattern.CASE_INSENSITIVE);

    public PageIndex build(String documentId, String documentText) {
        documentId = TextUtils.requireNonBlank(documentId, "documentId");
        Objects.requireNonNull(documentText, "documentText");
        if (documentText.isBlank()) {
            throw new IllegalArgumentException("documentText must not be blank");
        }

        List<LineInfo> lines = splitLines(documentText);
        List<HeadingCandidate> headings = detectHeadings(lines);
        List<SectionDraft> drafts = headings.isEmpty()
                ? buildFallbackSections(lines)
                : buildSectionsFromHeadings(documentText, headings);

        if (drafts.isEmpty()) {
            drafts = buildFallbackSections(lines);
        }

        Map<String, Integer> slugCounts = new HashMap<>();
        List<IndexedSection> sections = new ArrayList<>();
        for (SectionDraft draft : drafts) {
            String nodeId = nextNodeId(draft.title(), slugCounts);
            String summary = TextUtils.summarize(draft.text(), draft.title());
            sections.add(new IndexedSection(
                    documentId,
                    nodeId,
                    draft.title(),
                    summary,
                    draft.text(),
                    draft.startOffset(),
                    draft.endOffset(),
                    draft.level()));
        }

        return new PageIndex(documentId, buildToc(sections), sections);
    }

    private List<HeadingCandidate> detectHeadings(List<LineInfo> lines) {
        List<HeadingCandidate> headings = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            LineInfo line = lines.get(index);
            String trimmed = line.text().trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            boolean previousBlank = index == 0 || lines.get(index - 1).text().trim().isEmpty();
            boolean nextBlank = index == lines.size() - 1 || lines.get(index + 1).text().trim().isEmpty();
            HeadingCandidate heading = detectHeading(trimmed, line.startOffset(), line.endOffset(), previousBlank, nextBlank);
            if (heading != null) {
                headings.add(heading);
            }
        }
        return headings;
    }

    private HeadingCandidate detectHeading(
            String trimmedLine,
            int startOffset,
            int endOffset,
            boolean previousBlank,
            boolean nextBlank) {

        Matcher markdownMatcher = MARKDOWN_HEADING.matcher(trimmedLine);
        if (markdownMatcher.matches()) {
            int level = markdownMatcher.group(1).length();
            String title = markdownMatcher.group(2).replaceAll("\\s+#+$", "").trim();
            return new HeadingCandidate(title, level, startOffset, endOffset);
        }

        boolean standaloneHeading = previousBlank || nextBlank;
        if (!standaloneHeading) {
            return null;
        }

        Matcher numberedMatcher = NUMBERED_HEADING.matcher(trimmedLine);
        if (numberedMatcher.matches() && looksLikeNumberedHeading(numberedMatcher.group(2))) {
            int level = Math.max(1, numberedMatcher.group(1).split("\\.").length);
            return new HeadingCandidate(trimmedLine, level, startOffset, endOffset);
        }

        Matcher keywordMatcher = KEYWORD_HEADING.matcher(trimmedLine);
        if (keywordMatcher.matches() && looksLikeShortHeading(trimmedLine)) {
            int level = keywordLevel(keywordMatcher.group(1));
            return new HeadingCandidate(trimmedLine, level, startOffset, endOffset);
        }

        if (isUppercaseHeading(trimmedLine)) {
            return new HeadingCandidate(trimmedLine, 1, startOffset, endOffset);
        }

        return null;
    }

    private boolean looksLikeNumberedHeading(String remainder) {
        return startsWithUppercaseLetter(remainder)
                && looksLikeShortHeading(remainder)
                && !remainder.endsWith(".");
    }

    private boolean looksLikeShortHeading(String value) {
        return value.length() <= 120 && TextUtils.wordCount(value) <= 16;
    }

    private boolean startsWithUppercaseLetter(String value) {
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (Character.isLetter(current)) {
                return Character.isUpperCase(current);
            }
        }
        return false;
    }

    private boolean isUppercaseHeading(String value) {
        if (!looksLikeShortHeading(value) || endsWithSentencePunctuation(value)) {
            return false;
        }

        boolean hasUppercaseLetter = false;
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (Character.isLetter(current)) {
                if (Character.isLowerCase(current)) {
                    return false;
                }
                if (Character.isUpperCase(current)) {
                    hasUppercaseLetter = true;
                }
            }
        }
        return hasUppercaseLetter;
    }

    private boolean endsWithSentencePunctuation(String value) {
        return value.endsWith(".")
                || value.endsWith("!")
                || value.endsWith("?")
                || value.endsWith("。")
                || value.endsWith("！")
                || value.endsWith("？")
                || value.endsWith(";")
                || value.endsWith("；");
    }

    private int keywordLevel(String keyword) {
        String normalized = keyword.toUpperCase();
        return switch (normalized) {
            case "SECTION", "SCENE" -> 2;
            default -> 1;
        };
    }

    private List<SectionDraft> buildSectionsFromHeadings(String documentText, List<HeadingCandidate> headings) {
        List<SectionDraft> drafts = new ArrayList<>();
        for (int index = 0; index < headings.size(); index++) {
            HeadingCandidate current = headings.get(index);
            int nextStart = index + 1 < headings.size() ? headings.get(index + 1).startOffset() : documentText.length();
            int contentStart = Math.min(current.contentStartOffset(), documentText.length());
            String text = documentText.substring(contentStart, nextStart).trim();
            drafts.add(new SectionDraft(current.title(), current.level(), current.startOffset(), nextStart, text));
        }
        return drafts;
    }

    private List<SectionDraft> buildFallbackSections(List<LineInfo> lines) {
        List<SectionDraft> drafts = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        int startOffset = -1;
        int endOffset = -1;
        int sectionNumber = 1;

        for (LineInfo line : lines) {
            String trimmed = line.text().trim();
            if (trimmed.isEmpty()) {
                if (block.length() > 0) {
                    drafts.add(new SectionDraft(
                            "Section " + sectionNumber++,
                            1,
                            startOffset,
                            endOffset,
                            block.toString().trim()));
                    block.setLength(0);
                    startOffset = -1;
                    endOffset = -1;
                }
                continue;
            }

            if (startOffset < 0) {
                startOffset = line.startOffset();
            }
            if (block.length() > 0) {
                block.append('\n');
            }
            block.append(trimmed);
            endOffset = line.endOffset();
        }

        if (block.length() > 0) {
            drafts.add(new SectionDraft(
                    "Section " + sectionNumber,
                    1,
                    startOffset,
                    endOffset,
                    block.toString().trim()));
        }

        return drafts;
    }

    private String nextNodeId(String title, Map<String, Integer> slugCounts) {
        String baseSlug = TextUtils.slugify(title);
        int occurrence = slugCounts.getOrDefault(baseSlug, 0) + 1;
        slugCounts.put(baseSlug, occurrence);
        return occurrence == 1 ? baseSlug : baseSlug + "-" + occurrence;
    }

    private List<TOCNode> buildToc(List<IndexedSection> sections) {
        List<MutableNode> roots = new ArrayList<>();
        Deque<MutableNode> nodeStack = new ArrayDeque<>();
        Deque<Integer> levelStack = new ArrayDeque<>();

        for (IndexedSection section : sections) {
            MutableNode current = new MutableNode(section.title(), section.nodeId(), section.summary());

            while (!levelStack.isEmpty() && section.level() <= levelStack.peek()) {
                levelStack.pop();
                nodeStack.pop();
            }

            if (nodeStack.isEmpty()) {
                roots.add(current);
            } else {
                nodeStack.peek().children.add(current);
            }

            nodeStack.push(current);
            levelStack.push(section.level());
        }

        return roots.stream().map(MutableNode::toImmutable).toList();
    }

    private List<LineInfo> splitLines(String documentText) {
        List<LineInfo> lines = new ArrayList<>();
        int start = 0;
        for (int index = 0; index < documentText.length(); index++) {
            if (documentText.charAt(index) == '\n') {
                int contentEnd = index > start && documentText.charAt(index - 1) == '\r' ? index - 1 : index;
                lines.add(new LineInfo(documentText.substring(start, contentEnd), start, index + 1));
                start = index + 1;
            }
        }

        if (start < documentText.length()) {
            lines.add(new LineInfo(documentText.substring(start), start, documentText.length()));
        }

        return lines;
    }

    private record LineInfo(String text, int startOffset, int endOffset) {
    }

    private record HeadingCandidate(String title, int level, int startOffset, int contentStartOffset) {
    }

    private record SectionDraft(String title, int level, int startOffset, int endOffset, String text) {
    }

    private static final class MutableNode {
        private final String title;
        private final String nodeId;
        private final String summary;
        private final List<MutableNode> children = new ArrayList<>();

        private MutableNode(String title, String nodeId, String summary) {
            this.title = title;
            this.nodeId = nodeId;
            this.summary = summary;
        }

        private TOCNode toImmutable() {
            return new TOCNode(
                    title,
                    nodeId,
                    summary,
                    children.stream().map(MutableNode::toImmutable).toList());
        }
    }
}
