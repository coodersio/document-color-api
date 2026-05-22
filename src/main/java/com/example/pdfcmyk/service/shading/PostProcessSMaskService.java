package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;























@Service
public class PostProcessSMaskService {

    private static final Logger log = LoggerFactory.getLogger(PostProcessSMaskService.class);

    
    private static final Pattern CMYK_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(k|K)"
    );

    







    public ConversionStats postProcessSMasks(String inputPdfPath, String outputPdfPath) throws IOException {
        log.info("🔧 通道2: 后处理 SMask，将 CMYK 转换为灰度");
        log.debug("Post-processing SMasks (CMYK→Gray): {} → {}", inputPdfPath, outputPdfPath);

        File inputFile = new File(inputPdfPath);
        if (!inputFile.exists()) {
            throw new IOException("Input PDF not found: " + inputPdfPath);
        }

        ConversionStats stats = new ConversionStats();

        try (PdfReader reader = new PdfReader(inputPdfPath);
             PdfWriter writer = new PdfWriter(outputPdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader, writer)) {

            int totalPages = pdfDoc.getNumberOfPages();
            log.debug("Total pages: {}", totalPages);

            
            Set<PdfIndirectReference> processedXObjects = new HashSet<>();

            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);

                log.debug("Processing Page {}/{}", pageNum, totalPages);

                PageConversionResult pageResult = convertPageSMasks(page, pageNum, processedXObjects);

                
                stats.totalPages++;
                stats.totalSMasks += pageResult.totalSMasks;
                stats.convertedSMasks += pageResult.convertedSMasks;
                stats.skippedSMasks += pageResult.skippedSMasks;
                stats.errorSMasks += pageResult.errorSMasks;
            }

            if (stats.totalSMasks > 0) {
                log.info("✅ 通道2完成: 发现 {} 个 SMask，转换 {} 个，跳过 {} 个，错误 {} 个",
                    stats.totalSMasks, stats.convertedSMasks, stats.skippedSMasks, stats.errorSMasks);
            } else {
                log.info("ℹ️ 通道2完成: PDF 中没有 SMask，无需后处理");
            }
        }

        return stats;
    }

    


    private PageConversionResult convertPageSMasks(PdfPage page, int pageNum, Set<PdfIndirectReference> processedXObjects) {
        PageConversionResult result = new PageConversionResult();

        try {
            PdfResources resources = page.getResources();
            if (resources == null) {
                log.debug("  Page {} has no resources", pageNum);
                return result;
            }

            PdfDictionary extGStates = resources.getPdfObject().getAsDictionary(PdfName.ExtGState);
            if (extGStates == null) {
                log.debug("  Page {} has no ExtGState", pageNum);
                return result;
            }

            
            for (PdfName name : extGStates.keySet()) {
                PdfDictionary extGState = extGStates.getAsDictionary(name);
                if (extGState == null) continue;

                
                PdfObject smaskObj = extGState.get(PdfName.SMask);
                if (smaskObj == null || smaskObj.isName() && smaskObj.equals(PdfName.None)) {
                    continue;
                }

                result.totalSMasks++;

                PdfDictionary smask = resolveDict(smaskObj);
                if (smask == null) {
                    log.warn("  Cannot resolve SMask dictionary for '{}'", name);
                    result.errorSMasks++;
                    continue;
                }

                
                PdfObject gObj = smask.get(PdfName.G);
                if (gObj == null) {
                    log.debug("  SMask '{}' has no G (mask shape)", name);
                    result.skippedSMasks++;
                    continue;
                }

                PdfStream maskXObject = resolveStream(gObj);
                if (maskXObject == null) {
                    log.warn("  Cannot resolve SMask G XObject for '{}'", name);
                    result.errorSMasks++;
                    continue;
                }

                
                if (maskXObject.getIndirectReference() != null) {
                    if (processedXObjects.contains(maskXObject.getIndirectReference())) {
                        log.debug("  SMask '{}' already processed (shared XObject)", name);
                        result.skippedSMasks++;
                        continue;
                    }
                    processedXObjects.add(maskXObject.getIndirectReference());
                }

                
                boolean converted = convertSMaskContent(maskXObject, name.getValue());

                if (converted) {
                    result.convertedSMasks++;
                } else {
                    result.skippedSMasks++;
                }
            }

        } catch (Exception e) {
            log.warn("  Error processing page {}: {}", pageNum, e.getMessage());
            result.errorSMasks++;
        }

        return result;
    }

    







    private boolean convertSMaskContent(PdfStream maskXObject, String name) {
        try {
            byte[] contentBytes = maskXObject.getBytes();
            String content = new String(contentBytes, StandardCharsets.ISO_8859_1);
            String originalContent = content;

            log.debug("  Converting SMask '{}' content stream (CMYK→Gray)", name);

            
            Matcher cmykMatcher = CMYK_COLOR_PATTERN.matcher(content);
            StringBuffer sb = new StringBuffer();
            int cmykCount = 0;

            while (cmykMatcher.find()) {
                float c = Float.parseFloat(cmykMatcher.group(1));
                float m = Float.parseFloat(cmykMatcher.group(2));
                float y = Float.parseFloat(cmykMatcher.group(3));
                float k = Float.parseFloat(cmykMatcher.group(4));
                String operator = cmykMatcher.group(5);

                
                
                
                
                
                float gray = 1.0f;

                
                String grayOperator = operator.equals("k") ? "g" : "G";

                String replacement = String.format("%.6f %s", gray, grayOperator);
                cmykMatcher.appendReplacement(sb, replacement);
                cmykCount++;

                log.debug("    CMYK→Gray: C={} M={} Y={} K={} → Gray={} (opaque) [{}→{}]",
                    c, m, y, k, gray, operator, grayOperator);
            }
            cmykMatcher.appendTail(sb);
            content = sb.toString();

            
            if (content.equals(originalContent)) {
                log.debug("  SMask '{}' has no CMYK color operators", name);
                return false;
            }

            
            byte[] newContentBytes = content.getBytes(StandardCharsets.ISO_8859_1);
            maskXObject.setData(newContentBytes);

            
            maskXObject.put(PdfName.ColorSpace, PdfName.DeviceGray);

            log.info("  ✅ SMask '{}' 后处理完成: {} 个 CMYK 颜色 → 灰度, ColorSpace设置为DeviceGray", name, cmykCount);

            return true;

        } catch (Exception e) {
            log.warn("  Failed to convert SMask '{}' content: {}", name, e.getMessage());
            return false;
        }
    }

    


    private PdfDictionary resolveDict(PdfObject obj) {
        if (obj == null) return null;
        if (obj.isDictionary()) return (PdfDictionary) obj;
        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isDictionary()) {
                return (PdfDictionary) resolved;
            }
        }
        return null;
    }

    


    private PdfStream resolveStream(PdfObject obj) {
        if (obj == null) return null;
        if (obj.isStream()) return (PdfStream) obj;
        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isStream()) {
                return (PdfStream) resolved;
            }
        }
        return null;
    }

    


    private static class PageConversionResult {
        int totalSMasks = 0;
        int convertedSMasks = 0;
        int skippedSMasks = 0;
        int errorSMasks = 0;
    }

    


    public static class ConversionStats {
        public int totalPages = 0;
        public int totalSMasks = 0;
        public int convertedSMasks = 0;
        public int skippedSMasks = 0;
        public int errorSMasks = 0;

        @Override
        public String toString() {
            return String.format("ConversionStats{pages=%d, total=%d, converted=%d, skipped=%d, errors=%d}",
                totalPages, totalSMasks, convertedSMasks, skippedSMasks, errorSMasks);
        }
    }
}
