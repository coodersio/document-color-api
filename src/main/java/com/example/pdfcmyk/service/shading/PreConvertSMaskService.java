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
public class PreConvertSMaskService {

    private static final Logger log = LoggerFactory.getLogger(PreConvertSMaskService.class);

    
    private static final Pattern RGB_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(rg|RG|scn|SCN|sc|SC)"
    );

    
    private static final Pattern CMYK_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(k|K)"
    );

    







    public ConversionStats preprocessSMasks(String inputPdfPath, String outputPdfPath) throws IOException {
        log.debug("Pre-converting SMasks to grayscale: {} → {}", inputPdfPath, outputPdfPath);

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
                log.info("SMask grayscale conversion: {} SMasks found, {} converted, {} skipped, {} errors",
                    stats.totalSMasks, stats.convertedSMasks, stats.skippedSMasks, stats.errorSMasks);
            }

        } catch (Exception e) {
            log.error("Failed to preprocess SMasks: {}", e.getMessage(), e);
            throw new IOException("SMask preprocessing failed", e);
        }

        return stats;
    }

    


    private PageConversionResult convertPageSMasks(PdfPage page, int pageNum,
                                                    Set<PdfIndirectReference> processedXObjects) {
        PageConversionResult result = new PageConversionResult();

        try {
            PdfDictionary resources = page.getResources().getPdfObject();

            if (resources == null) {
                log.debug("  Page {} has no Resources", pageNum);
                return result;
            }

            
            PdfDictionary extGStates = resources.getAsDictionary(PdfName.ExtGState);

            if (extGStates != null && extGStates.size() > 0) {
                log.debug("  Found {} ExtGState(s)", extGStates.size());

                
                for (PdfName gsName : extGStates.keySet()) {
                    PdfObject gsObj = extGStates.get(gsName);
                    PdfDictionary extGState = resolveToDictionary(gsObj);

                    if (extGState == null) {
                        continue;
                    }

                    
                    PdfObject smaskObj = extGState.get(PdfName.SMask);
                    if (smaskObj == null || smaskObj.isName()) {
                        
                        continue;
                    }

                    result.totalSMasks++;

                    
                    boolean converted = processSMask(smaskObj, gsName.getValue(), processedXObjects);
                    if (converted) {
                        result.convertedSMasks++;
                    } else {
                        result.skippedSMasks++;
                    }
                }
            }

            
            PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
            if (xobjects != null) {
                for (PdfName xobjName : xobjects.keySet()) {
                    PdfObject xobjObj = xobjects.get(xobjName);
                    PdfStream xobjStream = resolveToStream(xobjObj);

                    if (xobjStream != null) {
                        PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
                        if (PdfName.Form.equals(subtype)) {
                            
                            PdfDictionary formResources = xobjStream.getAsDictionary(PdfName.Resources);
                            if (formResources != null) {
                                PageConversionResult formResult = convertFormXObjectSMasks(
                                    formResources, xobjName.getValue(), processedXObjects);
                                result.totalSMasks += formResult.totalSMasks;
                                result.convertedSMasks += formResult.convertedSMasks;
                                result.skippedSMasks += formResult.skippedSMasks;
                                result.errorSMasks += formResult.errorSMasks;
                            }
                        }
                    }
                }
            }

        } catch (Exception e) {
            log.error("  Failed to process page {}: {}", pageNum, e.getMessage(), e);
            result.errorSMasks++;
        }

        return result;
    }

    


    private PageConversionResult convertFormXObjectSMasks(PdfDictionary resources, String formName,
                                                           Set<PdfIndirectReference> processedXObjects) {
        PageConversionResult result = new PageConversionResult();

        PdfDictionary extGStates = resources.getAsDictionary(PdfName.ExtGState);
        if (extGStates == null) {
            return result;
        }

        for (PdfName gsName : extGStates.keySet()) {
            PdfObject gsObj = extGStates.get(gsName);
            PdfDictionary extGState = resolveToDictionary(gsObj);

            if (extGState == null) {
                continue;
            }

            PdfObject smaskObj = extGState.get(PdfName.SMask);
            if (smaskObj == null || smaskObj.isName()) {
                continue;
            }

            result.totalSMasks++;

            boolean converted = processSMask(smaskObj, formName + "/" + gsName.getValue(), processedXObjects);
            if (converted) {
                result.convertedSMasks++;
            } else {
                result.skippedSMasks++;
            }
        }

        return result;
    }

    








    private boolean processSMask(PdfObject smaskObj, String name,
                                  Set<PdfIndirectReference> processedXObjects) {
        try {
            PdfDictionary smask = resolveToDictionary(smaskObj);
            if (smask == null) {
                log.debug("  SMask '{}' is not a dictionary", name);
                return false;
            }

            
            PdfName subtype = smask.getAsName(new PdfName("S"));
            if (subtype == null) {
                log.debug("  SMask '{}' has no /S entry", name);
                return false;
            }

            
            PdfObject gObj = smask.get(new PdfName("G"));
            if (gObj == null) {
                log.debug("  SMask '{}' has no /G entry", name);
                return false;
            }

            PdfStream maskXObject = resolveToStream(gObj);
            if (maskXObject == null) {
                log.debug("  SMask '{}' /G is not a stream", name);
                return false;
            }

            
            PdfIndirectReference ref = maskXObject.getIndirectReference();
            if (ref != null && processedXObjects.contains(ref)) {
                log.debug("  SMask '{}' already processed, skipping", name);
                return false;
            }

            
            boolean converted = convertMaskContentToGrayscale(maskXObject, name);

            if (converted && ref != null) {
                processedXObjects.add(ref);
            }

            return converted;

        } catch (Exception e) {
            log.warn("  Failed to process SMask '{}': {}", name, e.getMessage());
            return false;
        }
    }

    











    private boolean convertMaskContentToGrayscale(PdfStream maskXObject, String name) {
        try {
            
            byte[] contentBytes = maskXObject.getBytes();
            if (contentBytes == null || contentBytes.length == 0) {
                log.debug("  SMask '{}' has empty content", name);
                return false;
            }

            String content = new String(contentBytes, StandardCharsets.ISO_8859_1);
            String originalContent = content;

            
            Matcher rgbMatcher = RGB_COLOR_PATTERN.matcher(content);
            StringBuffer sb = new StringBuffer();
            int rgbCount = 0;

            while (rgbMatcher.find()) {
                float r = Float.parseFloat(rgbMatcher.group(1));
                float g = Float.parseFloat(rgbMatcher.group(2));
                float b = Float.parseFloat(rgbMatcher.group(3));
                String operator = rgbMatcher.group(4);

                
                float gray = 1.0f;

                
                String grayOperator;
                if (operator.equals("rg") || operator.equals("scn") || operator.equals("sc")) {
                    grayOperator = "g";  
                } else {
                    grayOperator = "G";  
                }

                String replacement = String.format("%.6f %s", gray, grayOperator);
                rgbMatcher.appendReplacement(sb, replacement);
                rgbCount++;

                log.debug("    RGB→Gray: ({},{},{}) → {} (opaque) [{}→{}]",
                    r, g, b, gray, operator, grayOperator);
            }
            rgbMatcher.appendTail(sb);
            content = sb.toString();

            
            Matcher cmykMatcher = CMYK_COLOR_PATTERN.matcher(content);
            sb = new StringBuffer();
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

                log.debug("    CMYK→Gray: ({},{},{},{}) → {} (opaque) [{}→{}]",
                    c, m, y, k, gray, operator, grayOperator);
            }
            cmykMatcher.appendTail(sb);
            content = sb.toString();

            
            if (content.equals(originalContent)) {
                log.debug("  SMask '{}' has no color operators to convert", name);
                return false;
            }

            
            byte[] newContentBytes = content.getBytes(StandardCharsets.ISO_8859_1);
            maskXObject.setData(newContentBytes);

            log.info("  ✅ SMask '{}' converted: {} RGB + {} CMYK → grayscale (1.0 = opaque)",
                name, rgbCount, cmykCount);

            return true;

        } catch (Exception e) {
            log.warn("  Failed to convert SMask '{}' content: {}", name, e.getMessage());
            return false;
        }
    }

    


    private PdfDictionary resolveToDictionary(PdfObject obj) {
        if (obj == null) {
            return null;
        }

        if (obj.isDictionary()) {
            return (PdfDictionary) obj;
        }

        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isDictionary()) {
                return (PdfDictionary) resolved;
            }
            if (resolved != null && resolved.isStream()) {
                return (PdfStream) resolved;
            }
        }

        return null;
    }

    


    private PdfStream resolveToStream(PdfObject obj) {
        if (obj == null) {
            return null;
        }

        if (obj.isStream()) {
            return (PdfStream) obj;
        }

        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isStream()) {
                return (PdfStream) resolved;
            }
        }

        return null;
    }

    


    public static class ConversionStats {
        public int totalPages = 0;
        public int totalSMasks = 0;
        public int convertedSMasks = 0;
        public int skippedSMasks = 0;
        public int errorSMasks = 0;

        public boolean hasErrors() {
            return errorSMasks > 0;
        }

        public boolean allConverted() {
            return totalSMasks > 0 && convertedSMasks == totalSMasks;
        }

        @Override
        public String toString() {
            return String.format(
                "SMaskStats{pages=%d, total=%d, converted=%d, skipped=%d, errors=%d}",
                totalPages, totalSMasks, convertedSMasks, skippedSMasks, errorSMasks
            );
        }
    }

    


    private static class PageConversionResult {
        int totalSMasks = 0;
        int convertedSMasks = 0;
        int skippedSMasks = 0;
        int errorSMasks = 0;
    }
}
