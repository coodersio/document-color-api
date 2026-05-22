package com.example.pdfcmyk.service;

import com.example.pdfcmyk.config.PdfProcessingConfig;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfOutputIntent;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 为最终 PDF 输出嵌入 OutputIntent / DestOutputProfile。
 */
@Service
public class PdfOutputIntentService {

    private static final Logger log = LoggerFactory.getLogger(PdfOutputIntentService.class);

    private static final String ICC_REGISTRY_NAME = "http://www.color.org";

    @Autowired
    private IccProfileManager iccProfileManager;

    public OutputIntentResult attachOutputIntent(String pdfPath, PdfProcessingConfig config) {
        if (config == null) {
            return OutputIntentResult.failure("Missing PDF processing config", null, null);
        }
        if (config.getColorConversion() != PdfProcessingConfig.ColorConversion.CMYK) {
            return OutputIntentResult.skipped("Non-CMYK output, skipped OutputIntent", null, null);
        }
        if (config.isUsingDefaultIccProfile()) {
            return OutputIntentResult.skipped("Default ICC mode, skipped OutputIntent to preserve legacy behavior", null, null);
        }
        if (pdfPath == null || pdfPath.isBlank()) {
            return OutputIntentResult.failure("Missing output PDF path", null, null);
        }

        ResolvedOutputIntentProfile resolvedProfile = resolveProfile(config);
        if (resolvedProfile == null) {
            return OutputIntentResult.failure("Failed to resolve ICC profile for OutputIntent", null, null);
        }

        Path inputPath = Paths.get(pdfPath);
        if (!Files.exists(inputPath)) {
            return OutputIntentResult.failure("Output PDF not found: " + pdfPath, resolvedProfile.profilePath, resolvedProfile.displayName);
        }

        Path tempPath = Paths.get(pdfPath + ".output-intent.tmp.pdf");
        try (PdfReader reader = new PdfReader(pdfPath);
             PdfWriter writer = new PdfWriter(tempPath.toString());
             PdfDocument pdfDocument = new PdfDocument(reader, writer);
             InputStream iccStream = new FileInputStream(resolvedProfile.profilePath)) {

            // 只保留一个最终 OutputIntent，避免重复声明。
            pdfDocument.getCatalog().getPdfObject().remove(PdfName.OutputIntents);

            PdfOutputIntent outputIntent = new PdfOutputIntent(
                resolvedProfile.displayName,
                resolvedProfile.displayName,
                ICC_REGISTRY_NAME,
                "Embedded by PDF CMYK Converter",
                iccStream
            );
            outputIntent.setOutputIntentSubtype(new PdfName("GTS_PDFX"));
            pdfDocument.addOutputIntent(outputIntent);

        } catch (Exception e) {
            cleanupTempPath(tempPath);
            String message = "Failed to write OutputIntent: " + e.getMessage();
            log.error("❌ {}", message, e);
            return OutputIntentResult.failure(message, resolvedProfile.profilePath, resolvedProfile.displayName);
        }

        try {
            Files.move(tempPath, inputPath, StandardCopyOption.REPLACE_EXISTING);
            String message = "OutputIntent attached: " + resolvedProfile.displayName;
            log.info("✅ {}", message);
            return OutputIntentResult.applied(message, resolvedProfile.profilePath, resolvedProfile.displayName);
        } catch (IOException e) {
            cleanupTempPath(tempPath);
            String message = "Failed to replace PDF after OutputIntent attach: " + e.getMessage();
            log.error("❌ {}", message, e);
            return OutputIntentResult.failure(message, resolvedProfile.profilePath, resolvedProfile.displayName);
        }
    }

    private ResolvedOutputIntentProfile resolveProfile(PdfProcessingConfig config) {
        if (config.isUsingCustomIccProfile()) {
            String customPath = iccProfileManager.resolveIccProfilePath(
                config.getCustomIccProfile(),
                config.getCustomIccFileId()
            );
            if (customPath == null) {
                log.warn("⚠️ 自定义ICC无法解析，无法写入OutputIntent: {}", config.getCustomIccFileId());
                return null;
            }
            return new ResolvedOutputIntentProfile(
                new File(customPath).getAbsolutePath(),
                "Custom ICC (" + new File(customPath).getName() + ")"
            );
        }

        if (config.getIccProfile() != null && config.getIccProfile().getFilePath() != null) {
            File profileFile = new File(config.getIccProfile().getFilePath());
            if (!profileFile.exists() || !profileFile.isFile()) {
                log.warn("⚠️ 预定义ICC不存在，无法写入OutputIntent: {}", profileFile.getAbsolutePath());
                return null;
            }
            return new ResolvedOutputIntentProfile(profileFile.getAbsolutePath(), config.getIccProfile().getFullName());
        }

        return null;
    }

    private void cleanupTempPath(Path tempPath) {
        if (tempPath == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempPath);
        } catch (IOException cleanupException) {
            log.warn("清理OutputIntent临时文件失败: {}", cleanupException.getMessage());
        }
    }

    private static class ResolvedOutputIntentProfile {
        private final String profilePath;
        private final String displayName;

        private ResolvedOutputIntentProfile(String profilePath, String displayName) {
            this.profilePath = profilePath;
            this.displayName = displayName;
        }
    }

    public static class OutputIntentResult {
        private final boolean success;
        private final boolean applied;
        private final String message;
        private final String profilePath;
        private final String profileName;

        private OutputIntentResult(boolean success, boolean applied, String message, String profilePath, String profileName) {
            this.success = success;
            this.applied = applied;
            this.message = message;
            this.profilePath = profilePath;
            this.profileName = profileName;
        }

        public static OutputIntentResult applied(String message, String profilePath, String profileName) {
            return new OutputIntentResult(true, true, message, profilePath, profileName);
        }

        public static OutputIntentResult skipped(String message, String profilePath, String profileName) {
            return new OutputIntentResult(true, false, message, profilePath, profileName);
        }

        public static OutputIntentResult failure(String message, String profilePath, String profileName) {
            return new OutputIntentResult(false, false, message, profilePath, profileName);
        }

        public boolean isSuccess() {
            return success;
        }

        public boolean isApplied() {
            return applied;
        }

        public String getMessage() {
            return message;
        }

        public String getProfilePath() {
            return profilePath;
        }

        public String getProfileName() {
            return profileName;
        }
    }
}
