package com.example.pdfcmyk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties
public class DocumentColorApiApplication {

    private static final Logger log = LoggerFactory.getLogger(DocumentColorApiApplication.class);

    public static void main(String[] args) {
        try {
            log.info("Starting Document Color API...");
            SpringApplication.run(DocumentColorApiApplication.class, args);
            log.info("Document Color API started.");
            log.info("Health endpoint: http://localhost:8080/api/pdf/health");
        } catch (Exception e) {
            log.error("Application startup failed", e);
            System.exit(1);
        }
    }
}
