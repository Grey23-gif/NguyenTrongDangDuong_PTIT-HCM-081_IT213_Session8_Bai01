package com.rikkei.crm.runner;

import com.rikkei.crm.service.DocumentIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
public class IngestionRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(IngestionRunner.class);
    private final DocumentIngestionService ingestionService;

    @Value("classpath:documents/crm-guide.md")
    private Resource crmGuideResource;

    public IngestionRunner(DocumentIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(String... args) throws Exception {
        log.info("Chạy runner nạp dữ liệu mẫu vào Vector Database...");
        try {
            ingestionService.ingestDocument(crmGuideResource, "CRM_GUIDE");
            log.info("Nạp dữ liệu mẫu hoàn tất!");
        } catch (Exception e) {
            log.error("Không thể tự động nạp dữ liệu: {}", e.getMessage());
        }
    }
}