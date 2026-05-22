package com.example.pdfcmyk.controller;

import com.example.pdfcmyk.config.PdfProcessingConfig;
import com.example.pdfcmyk.dto.PdfBoxes;
import com.example.pdfcmyk.service.CmykValueReplacementService;
import com.example.pdfcmyk.service.IccProfileManager;
import com.example.pdfcmyk.service.ItextColorReplacementService;
import com.example.pdfcmyk.service.OverprintService;
import com.example.pdfcmyk.service.PdfBoxService;
import com.example.pdfcmyk.service.SmoothGradientBackgroundService;
import com.example.pdfcmyk.service.SpotColorConversionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/pdf/cpm")
public class CpmExportController {

    private static final Logger log = LoggerFactory.getLogger(CpmExportController.class);

    private final ItextColorReplacementService colorReplacementService;
    private final IccProfileManager iccProfileManager;
    private final PdfBoxService pdfBoxService;
    private final SmoothGradientBackgroundService smoothGradientBackgroundService;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService cleanupScheduler = Executors.newSingleThreadScheduledExecutor();

    public CpmExportController(
            ItextColorReplacementService colorReplacementService,
            IccProfileManager iccProfileManager,
            PdfBoxService pdfBoxService,
            SmoothGradientBackgroundService smoothGradientBackgroundService,
            ObjectMapper objectMapper
    ) {
        this.colorReplacementService = colorReplacementService;
        this.iccProfileManager = iccProfileManager;
        this.pdfBoxService = pdfBoxService;
        this.smoothGradientBackgroundService = smoothGradientBackgroundService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/multi-color-enhanced-conversion")
    public ResponseEntity<?> multiColorEnhancedConversion(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "cmykReplacementMappings", required = false) String cmykReplacementMappingsJson,
            @RequestParam(value = "spotColorMappings", required = false) String spotColorMappingsJson,
            @RequestParam(value = "overprintMappings", required = false) String overprintMappingsJson,
            @RequestParam(value = "enableSpotColor", defaultValue = "false") boolean enableSpotColor,
            @RequestParam(value = "enableOverprint", defaultValue = "false") boolean enableOverprint,
            @RequestParam(value = "colorConversion", defaultValue = "cmyk") String colorConversion,
            @RequestParam(value = "outputIccProfile", defaultValue = "default") String outputIccProfile,
            @RequestParam(value = "imageDownsampling", defaultValue = "none") String imageDownsampling,
            @RequestParam(value = "customIccFileId", required = false) String customIccFileId,
            @RequestParam(value = "pdfBoxes", required = false) String pdfBoxesJson
    ) {
        return processSingle(
                file,
                null,
                cmykReplacementMappingsJson,
                spotColorMappingsJson,
                overprintMappingsJson,
                enableSpotColor,
                enableOverprint,
                colorConversion,
                outputIccProfile,
                imageDownsampling,
                customIccFileId,
                pdfBoxesJson,
                "multi_color_enhanced_conversion"
        );
    }

    @PostMapping({"/multi-color-enhanced-conversion-smooth-bg", "/multi-color-enhanced-conversion-smooth"})
    public ResponseEntity<?> multiColorEnhancedConversionSmoothBg(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "smoothGradientBackground", required = false) String smoothGradientBackgroundJson,
            @RequestParam(value = "cmykReplacementMappings", required = false) String cmykReplacementMappingsJson,
            @RequestParam(value = "spotColorMappings", required = false) String spotColorMappingsJson,
            @RequestParam(value = "overprintMappings", required = false) String overprintMappingsJson,
            @RequestParam(value = "enableSpotColor", defaultValue = "false") boolean enableSpotColor,
            @RequestParam(value = "enableOverprint", defaultValue = "false") boolean enableOverprint,
            @RequestParam(value = "colorConversion", defaultValue = "cmyk") String colorConversion,
            @RequestParam(value = "outputIccProfile", defaultValue = "default") String outputIccProfile,
            @RequestParam(value = "imageDownsampling", defaultValue = "none") String imageDownsampling,
            @RequestParam(value = "customIccFileId", required = false) String customIccFileId,
            @RequestParam(value = "pdfBoxes", required = false) String pdfBoxesJson
    ) {
        if (smoothGradientBackgroundJson == null || smoothGradientBackgroundJson.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "smoothGradientBackground is required"));
        }
        return processSingle(
                file,
                smoothGradientBackgroundJson,
                cmykReplacementMappingsJson,
                spotColorMappingsJson,
                overprintMappingsJson,
                enableSpotColor,
                enableOverprint,
                colorConversion,
                outputIccProfile,
                imageDownsampling,
                customIccFileId,
                pdfBoxesJson,
                "smooth_bg_multi_color_enhanced_conversion"
        );
    }

    private ResponseEntity<?> processSingle(
            MultipartFile file,
            String smoothGradientBackgroundJson,
            String cmykReplacementMappingsJson,
            String spotColorMappingsJson,
            String overprintMappingsJson,
            boolean enableSpotColor,
            boolean enableOverprint,
            String colorConversion,
            String outputIccProfile,
            String imageDownsampling,
            String customIccFileId,
            String pdfBoxesJson,
            String outputPrefix
    ) {
        long startedNanos = System.nanoTime();
        Path workspace = null;
        try {
            validatePdf(file);
            validateIcc(outputIccProfile, customIccFileId);

            PdfProcessingConfig config = new PdfProcessingConfig(colorConversion, imageDownsampling, outputIccProfile, customIccFileId);
            List<CmykValueReplacementService.CmykMapping> cmykMappings =
                    hasMappings(cmykReplacementMappingsJson) ? parseCmykReplacementMappings(cmykReplacementMappingsJson) : List.of();
            List<SpotColorConversionService.SpotColorMapping> spotMappings =
                    enableSpotColor ? parseSpotColorMappings(spotColorMappingsJson) : List.of();
            List<OverprintService.OverprintMapping> overprintMappings =
                    enableOverprint ? parseOverprintMappings(overprintMappingsJson) : List.of();

            workspace = Files.createTempDirectory("document-color-api-");
            String filename = outputPrefix + "_" + UUID.randomUUID().toString().replace("-", "") + ".pdf";
            Path outputPath = workspace.resolve(filename);

            byte[] inputBytes = file.getBytes();
            if (pdfBoxesJson != null && !pdfBoxesJson.isBlank()) {
                try {
                    PdfBoxes boxes = objectMapper.readValue(pdfBoxesJson, PdfBoxes.class);
                    inputBytes = pdfBoxService.setPdfBoxes(inputBytes, boxes);
                } catch (Exception e) {
                    log.warn("PDF Boxes failed, continuing without boxes: {}", e.getMessage());
                }
            }

            SmoothGradientBackgroundService.MergeResult smoothResult = null;
            byte[] conversionInput = inputBytes;
            if (smoothGradientBackgroundJson != null && !smoothGradientBackgroundJson.isBlank()) {
                smoothResult = smoothGradientBackgroundService.generateAndMerge(inputBytes, smoothGradientBackgroundJson);
                conversionInput = smoothResult.getMergedPdfBytes();
            }

            ItextColorReplacementService.EnhancedUltimateConversionResult result =
                    colorReplacementService.multiColorEnhancedUltimateConversionWithConfig(
                            conversionInput,
                            outputPath.toString(),
                            cmykMappings,
                            spotMappings,
                            overprintMappings,
                            config
                    );

            if (!result.isSuccess()) {
                cleanupWorkspace(workspace);
                HttpHeaders errorHeaders = new HttpHeaders();
                addSmoothGradientHeaders(errorHeaders, smoothResult);
                addStage0Headers(errorHeaders, result);
                addOutputIntentHeaders(errorHeaders, result);
                addTimingHeader(errorHeaders, startedNanos);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .headers(errorHeaders)
                        .body(Map.of("error", result.getMessage()));
            }

            if (!Files.isRegularFile(outputPath)) {
                cleanupWorkspace(workspace);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "PDF conversion failed, output file was not generated"));
            }

            Resource resource = new FileSystemResource(outputPath);
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            headers.add("X-PDF-Info", smoothResult == null
                    ? "Multi-Color Enhanced Conversion"
                    : "Smooth Background Multi-Color Enhanced Conversion");
            headers.add("X-Color-Conversion", colorConversion);
            headers.add("X-Output-ICC-Profile", config.isUsingCustomIccProfile() ? config.getCustomIccProfile() : outputIccProfile);
            headers.add("X-ICC-Profile-Type", config.isUsingCustomIccProfile() ? "custom" : "predefined");
            headers.add("X-Image-Downsampling", imageDownsampling);
            headers.add("X-CMYK-Mappings", String.valueOf(cmykMappings.size()));
            headers.add("X-Spot-Mappings", String.valueOf(spotMappings.size()));
            headers.add("X-Overprint-Mappings", String.valueOf(overprintMappings.size()));
            addSmoothGradientHeaders(headers, smoothResult);
            addStage0Headers(headers, result);
            addOutputIntentHeaders(headers, result);
            addTimingHeader(headers, startedNanos);

            scheduleWorkspaceCleanup(workspace, 10, TimeUnit.MINUTES);
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(resource);
        } catch (IllegalArgumentException e) {
            cleanupWorkspace(workspace);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            cleanupWorkspace(workspace);
            log.error("Document conversion failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Document conversion failed: " + e.getMessage()));
        }
    }

    private void validatePdf(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please upload a PDF file");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".pdf")) {
            throw new IllegalArgumentException("Only PDF files are supported");
        }
        byte[] header;
        try (var inputStream = file.getInputStream()) {
            header = inputStream.readNBytes(4);
        }
        if (header.length < 4 || header[0] != 0x25 || header[1] != 0x50 || header[2] != 0x44 || header[3] != 0x46) {
            throw new IllegalArgumentException("Uploaded file is not a valid PDF");
        }
    }

    private void validateIcc(String outputIccProfile, String customIccFileId) {
        String profile = blankToNull(outputIccProfile);
        String customId = blankToNull(customIccFileId);
        if (customId != null || (profile != null && profile.startsWith("custom:"))) {
            String path = iccProfileManager.resolveIccProfilePath(profile, customId);
            if (path == null) {
                throw new IllegalArgumentException("Custom ICC profile not found");
            }
        }
    }

    private boolean hasMappings(String json) {
        return json != null && !json.isBlank() && !"[]".equals(json.trim());
    }

    private List<CmykValueReplacementService.CmykMapping> parseCmykReplacementMappings(String json) throws IOException {
        List<CmykValueReplacementService.CmykMapping> mappings = new ArrayList<>();
        for (JsonNode node : arrayOrSingleton(json)) {
            mappings.add(new CmykValueReplacementService.CmykMapping(
                    parseCmykArray(node.get("sourceCmyk"), "sourceCmyk"),
                    parseCmykArray(node.get("targetCmyk"), "targetCmyk"),
                    text(node, "description", "CMYK replacement"),
                    number(node, "tolerance", 0.01f, 0f, 1f)
            ));
        }
        return mappings;
    }

    private List<SpotColorConversionService.SpotColorMapping> parseSpotColorMappings(String json) throws IOException {
        if (!hasMappings(json)) {
            return List.of();
        }
        List<SpotColorConversionService.SpotColorMapping> mappings = new ArrayList<>();
        for (JsonNode node : arrayOrSingleton(json)) {
            mappings.add(new SpotColorConversionService.SpotColorMapping(
                    parseCmykArray(node.get("sourceCmyk"), "sourceCmyk"),
                    text(node, "spotColorName", "PANTONE 485 C"),
                    parseCmykArray(node.get("spotColorCmyk"), "spotColorCmyk"),
                    number(node, "density", 1f, 0f, 1f),
                    number(node, "tolerance", 0.01f, 0f, 1f),
                    text(node, "description", "Spot color conversion")
            ));
        }
        return mappings;
    }

    private List<OverprintService.OverprintMapping> parseOverprintMappings(String json) throws IOException {
        if (!hasMappings(json)) {
            return List.of();
        }
        List<OverprintService.OverprintMapping> mappings = new ArrayList<>();
        for (JsonNode node : arrayOrSingleton(json)) {
            mappings.add(new OverprintService.OverprintMapping(
                    parseCmykArray(node.get("targetCmyk"), "targetCmyk"),
                    booleanValue(node, "overprintFill", true),
                    booleanValue(node, "overprintStroke", true),
                    number(node, "tolerance", 0.01f, 0f, 1f),
                    text(node, "description", "Overprint")
            ));
        }
        return mappings;
    }

    private List<JsonNode> arrayOrSingleton(String json) throws IOException {
        JsonNode root = objectMapper.readTree(json);
        if (root == null || root.isNull()) {
            return List.of();
        }
        if (root.isArray()) {
            List<JsonNode> nodes = new ArrayList<>();
            root.forEach(nodes::add);
            return nodes;
        }
        return List.of(root);
    }

    private float[] parseCmykArray(JsonNode node, String field) {
        if (node == null || !node.isArray() || node.size() != 4) {
            throw new IllegalArgumentException(field + " must be an array of four CMYK numbers");
        }
        float[] result = new float[4];
        for (int i = 0; i < 4; i++) {
            JsonNode value = node.get(i);
            if (!value.isNumber()) {
                throw new IllegalArgumentException(field + " must contain only numbers");
            }
            result[i] = (float) value.asDouble();
            if (result[i] < 0f || result[i] > 1f) {
                throw new IllegalArgumentException(field + " values must be between 0 and 1");
            }
        }
        return result;
    }

    private float number(JsonNode node, String field, float defaultValue, float min, float max) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return defaultValue;
        }
        if (!value.isNumber()) {
            throw new IllegalArgumentException(field + " must be numeric");
        }
        float parsed = (float) value.asDouble();
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
        return parsed;
    }

    private String text(JsonNode node, String field, String defaultValue) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? defaultValue : value.asText(defaultValue);
    }

    private boolean booleanValue(JsonNode node, String field, boolean defaultValue) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? defaultValue : value.asBoolean(defaultValue);
    }

    private void addStage0Headers(HttpHeaders headers, ItextColorReplacementService.EnhancedUltimateConversionResult result) {
        if (result == null) {
            return;
        }

        ItextColorReplacementService.ShadingInputScanResult inputScan = result.getStage0InputScan();
        if (inputScan != null) {
            headers.add("X-Stage0-Input-Total-Shadings", String.valueOf(inputScan.totalShadings));
            headers.add("X-Stage0-Input-FunctionType4", String.valueOf(inputScan.functionType4));
        }

        com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats stats = result.getStage0Stats();
        if (stats != null) {
            headers.add("X-Stage0-Converted-Shadings", String.valueOf(stats.convertedShadings));
            headers.add("X-Stage0-Unsupported-Shadings", String.valueOf(stats.unsupportedShadings));
            headers.add("X-Stage0-Error-Shadings", String.valueOf(stats.errorShadings));
            headers.add("X-Stage0-Type4-Converted", String.valueOf(stats.functionType4Converted));
        }

        headers.add("X-Stage0-Fail-Closed", String.valueOf(result.isStage0FailClosedTriggered()));
    }

    private void addOutputIntentHeaders(HttpHeaders headers, ItextColorReplacementService.EnhancedUltimateConversionResult result) {
        if (result == null || result.getOutputIntentResult() == null) {
            return;
        }
        com.example.pdfcmyk.service.PdfOutputIntentService.OutputIntentResult outputIntentResult = result.getOutputIntentResult();
        headers.add("X-Embedded-Output-Intent", outputIntentResult.isApplied() ? "attached" : "skipped");
        headers.add("X-Embedded-Output-Intent-Success", String.valueOf(outputIntentResult.isSuccess()));
        if (outputIntentResult.getProfileName() != null) {
            headers.add("X-Embedded-Output-Intent-Profile", sanitizeHeader(outputIntentResult.getProfileName()));
        }
    }

    private void addSmoothGradientHeaders(HttpHeaders headers, SmoothGradientBackgroundService.MergeResult result) {
        if (result == null) {
            return;
        }
        headers.add("X-Smooth-Gradient-Background", "enabled");
        headers.add("X-Smooth-Gradient-DPI", String.valueOf(result.getDpi()));
        headers.add("X-Smooth-Gradient-Noise", String.format("%.4f", result.getNoiseAmount()));
        headers.add("X-Smooth-Gradient-Type", sanitizeHeader(result.getType()));
        headers.add("X-Smooth-Gradient-Stops", String.valueOf(result.getStopCount()));
        headers.add("X-Smooth-Gradient-Pixels", result.getPixelWidth() + "x" + result.getPixelHeight());
        headers.add("X-Smooth-Gradient-Merge-Time-Ms", String.valueOf(result.getProcessingTimeMs()));
        headers.add("X-Smooth-Gradient-Merge-Mode", sanitizeHeader(result.getMergeMode()));
        headers.add("X-Smooth-Gradient-Merge-Target", sanitizeHeader(result.getMergeTarget()));
    }

    private void addTimingHeader(HttpHeaders headers, long startedNanos) {
        headers.add("X-PDF-Total-Ms", String.valueOf(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)));
    }

    private String sanitizeHeader(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value
                .replaceAll("[\\r\\n]+", " ")
                .replaceAll("[^\\x20-\\x7E]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return sanitized.length() > 180 ? sanitized.substring(0, 180) : sanitized;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private void scheduleWorkspaceCleanup(Path workspace, long delay, TimeUnit unit) {
        cleanupScheduler.schedule(() -> cleanupWorkspace(workspace), delay, unit);
    }

    private void cleanupWorkspace(Path workspace) {
        if (workspace == null) {
            return;
        }
        try {
            if (!Files.exists(workspace)) {
                return;
            }
            try (var stream = Files.walk(workspace)) {
                stream.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        log.warn("Unable to delete temporary path {}: {}", path, e.getMessage());
                    }
                });
            }
        } catch (IOException e) {
            log.warn("Unable to clean temporary workspace {}: {}", workspace, e.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        cleanupScheduler.shutdownNow();
    }
}
