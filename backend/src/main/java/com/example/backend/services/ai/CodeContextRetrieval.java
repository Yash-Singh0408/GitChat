package com.example.backend.services.ai;

import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.filter.Filter;

@Service
@RequiredArgsConstructor
public class CodeContextRetrieval {
    private static final String NO_MATCHES = "(no matching code chunks found)";
    private final VectorStore vectorStore;
    private final CitationMapper citationMapper;

    public RetrievedContext retrieve(UUID repositoryId, String question) {
        var filter = new FilterExpressionBuilder()
                .eq(RagSettings.METADATA_REPO_ID, repositoryId.toString())
                .build();

        return retrieve(question, filter, false);
    }

    public RetrievedContext retrieveAtCommit(UUID repositoryId, String commitSha, String question) {
        var filters = new FilterExpressionBuilder();
        var filter = filters.and(
                filters.eq(RagSettings.METADATA_REPO_ID, repositoryId.toString()),
                filters.eq(RagSettings.METADATA_COMMIT_SHA, commitSha)).build();
        return retrieve(question, filter, true);
    }

    private RetrievedContext retrieve(String question, Filter.Expression filter, boolean labelFiles) {
        var search = SearchRequest.builder()
                .query(question)
                .topK(RagSettings.TOP_K_CHUNKS)
                .filterExpression(filter)
                .build();

        var documents = vectorStore.similaritySearch(search);

        var citations = documents.stream()
                .map(citationMapper::fromDocument)
                .distinct()
                .toList();

        var contextText = documents.stream()
                .map(labelFiles ? this::withFileLabel : Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        if (contextText.isBlank()) {
            contextText = NO_MATCHES;
        }
        return new RetrievedContext(citations, contextText);
    }

    private String withFileLabel(Document document) {
        return "File: " + document.getMetadata().get("filePath") + "\n" + document.getText();
    }
}
