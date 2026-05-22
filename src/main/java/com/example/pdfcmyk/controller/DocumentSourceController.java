package com.example.pdfcmyk.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/pdf")
public class DocumentSourceController {

    @Value("${document.source:https://github.com/coodersio/document-color-api}")
    private String source;

    @Value("${document.version:0.1.0}")
    private String version;

    @Value("${document.commit:unknown}")
    private String commit;

    @Value("${document.tag:dev}")
    private String tag;

    @Value("${document.image-digest:unknown}")
    private String imageDigest;

    @Value("${document.license:AGPL-3.0}")
    private String license;

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("service", "document-color-api");
        response.put("status", "ok");
        response.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        return ResponseEntity.ok(response);
    }

    @GetMapping("/source")
    public ResponseEntity<Map<String, Object>> source() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("source", source);
        response.put("license", license);
        response.put("commit", commit);
        response.put("tag", tag);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/version")
    public ResponseEntity<Map<String, Object>> version() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("service", "document-color-api");
        response.put("version", version);
        response.put("commit", commit);
        response.put("tag", tag);
        response.put("source", source);
        response.put("license", license);
        response.put("imageDigest", imageDigest);
        return ResponseEntity.ok(response);
    }
}
