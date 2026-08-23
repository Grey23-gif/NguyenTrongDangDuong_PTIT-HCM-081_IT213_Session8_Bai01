package com.rikkei.crm.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);
    private final VectorStore vectorStore;

    public DocumentIngestionService(VectorStore vectorStore) {
        this.vectorStore = vectorStore; 
    }

    @Transactional
    public void ingestDocument(Resource resource, String category) {
        log.info("Bắt đầu quá trình nạp tài liệu từ resource: {}, Category: {}", resource.getFilename(), category);
        try {
            if (!resource.exists()) {
                throw new IllegalArgumentException("Tài liệu không tồn tại tại đường dẫn chỉ định: " + resource.getFilename());
            }

            // 1. Đọc tài liệu Markdown sử dụng Spring AI Markdown Reader
            MarkdownDocumentReaderConfig config = MarkdownDocumentReaderConfig.builder()
                    .withHorizontalRuleConstrain(true)
                    .build();
            MarkdownDocumentReader reader = new MarkdownDocumentReader(resource, config);
            List<Document> documents = reader.get();
            log.info("Đã đọc thành công {} documents gốc từ file", documents.size());

            // 2. Tách nhỏ tài liệu sử dụng TokenTextSplitter
            // TokenTextSplitter(chunkSize, minChunkSizeChars, minChunkSizeTokens, maxNumChunks, keepSeparator)
            TokenTextSplitter splitter = new TokenTextSplitter(600, 120, 10, 10000, true);
            List<Document> splitDocuments = splitter.apply(documents);
            log.info("Đã chia nhỏ tài liệu thành {} chunks", splitDocuments.size());

            // 3. Bổ sung dynamic metadata: category và source_file
            List<Document> processedDocuments = splitDocuments.stream()
                    .map(doc -> {
                        Map<String, Object> metadata = doc.getMetadata();
                        metadata.put("category", category);
                        metadata.put("source_file", resource.getFilename());
                        return new Document(doc.getId(), doc.getContent(), metadata);
                    })
                    .collect(Collectors.toList());

            // 4. Lưu vào Vector Store (Supabase pgvector)
            log.info("Đang nạp vector embeddings vào database vector_store thông qua Ollama...");
            vectorStore.add(processedDocuments);
            log.info("Đã nạp thành công {} chunks vào Supabase pgvector!", processedDocuments.size());

        } catch (Exception e) {
            log.error("Lỗi xảy ra trong quá trình nạp tài liệu ETL: {}", e.getMessage(), e);
            throw new RuntimeException("Thất bại khi thực hiện ETL pipeline", e);
        }
    }
}