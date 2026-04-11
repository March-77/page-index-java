# Hybrid Retrieval Handbook

This handbook explains how a retrieval platform can combine structural recall, lexical search, and dense semantic search without forcing every query through one retrieval strategy. The document is intentionally written in Markdown so that PageIndex can build a hierarchy directly from heading structure.

## Architecture Overview

The retrieval service is split into offline indexing, online recall, reranking, and answer assembly. Each subsystem exposes explicit boundaries so teams can replace one channel without rewriting the rest of the pipeline.

## Recall Channels

The recall layer fans out one incoming query to several channels and then merges the resulting candidates into a shared schema. Each channel is optimized for a different signal, which makes the final candidate pool more robust than any single retrieval strategy.

### PageIndex Channel

The PageIndex Channel reads the heading structure of a Markdown document, turns it into a table of contents, and recalls full sections instead of arbitrary fixed-size chunks. This makes it especially strong for handbooks, policy documents, specifications, and reports with meaningful section boundaries.

### BM25 Channel

The BM25 Channel is responsible for exact term matching, rare keyword hits, and short queries where lexical precision matters more than semantic paraphrase. It usually performs best when the query contains product names, error codes, legal clauses, or structured identifiers.

### Dense Vector Channel

The Dense Vector Channel covers semantic similarity and paraphrased intent. It helps when the user asks in natural language but the document uses different wording, abbreviations, or domain-specific synonyms.

## Ranking Pipeline

After recall, the system converts every candidate into the same feature schema. Rank, normalized score, source channel, and document metadata are then passed into a downstream reranker.

### Feature Fusion

Feature Fusion combines structural score, lexical score, dense similarity, freshness, and document authority into one ranking vector. The reranker learns when a title hit from PageIndex should beat a fuzzy semantic match from another channel.

### Failure Analysis

Failure Analysis focuses on missed sections, score inversions, and duplicated content across channels. Teams often inspect false negatives to decide whether they should improve headings, expand BM25 synonyms, or change reranker features.

## Operations

Operations covers ingestion, persistence, and troubleshooting. Good operational design matters because recall quality depends on stable indexes and predictable parsing of source files.

### Markdown Upload Workflow

The Markdown Upload Workflow starts when a user selects a `.md` file from the browser. The frontend reads the file, sends the raw Markdown text to the backend, and the backend builds a PageIndex from the parsed heading hierarchy so the document can be queried immediately.

### Offline Index Persistence

Offline Index Persistence serializes a built PageIndex to JSON. This allows a service to prebuild indexes during ingestion and load them quickly during online retrieval without reparsing the original Markdown file for every request.
