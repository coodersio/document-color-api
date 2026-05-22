package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;






















@Service
public class PreConvertShadingService {

    private static final Logger log = LoggerFactory.getLogger(PreConvertShadingService.class);

    







    public ConversionStats preprocessShadings(String inputPdfPath, String outputPdfPath) throws IOException {
        return preprocessShadings(inputPdfPath, outputPdfPath, null);
    }

    








    public ConversionStats preprocessShadings(String inputPdfPath, String outputPdfPath, String iccProfilePath) throws IOException {
        log.debug("Pre-converting Shadings: {} → {}", inputPdfPath, outputPdfPath);
        if (iccProfilePath != null && !iccProfilePath.isEmpty()) {
            if ("default".equals(iccProfilePath)) {
                log.debug("Using default ICC Profile handling");
            } else {
                log.debug("Using custom ICC Profile: {}", iccProfilePath);
            }
        }

        File inputFile = new File(inputPdfPath);
        if (!inputFile.exists()) {
            throw new IOException("Input PDF not found: " + inputPdfPath);
        }

        ConversionStats stats = new ConversionStats();
        Set<String> seenShadingKeys = new HashSet<>();
        Set<String> seenFunctionKeys = new HashSet<>();
        Set<String> convertedFunctionKeys = new HashSet<>();
        Set<String> seenFormKeys = new HashSet<>();

        
        
        
        
        if (iccProfilePath != null && !iccProfilePath.isEmpty() && !"default".equals(iccProfilePath)) {
            FunctionConverter.setIccProfilePath(iccProfilePath);
        }

        try (PdfReader reader = new PdfReader(inputPdfPath);
             PdfWriter writer = new PdfWriter(outputPdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader, writer)) {

            int totalPages = pdfDoc.getNumberOfPages();
            log.info("Total pages: {}", totalPages);

            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);

                log.info("\nProcessing Page {}/{}", pageNum, totalPages);

                PageConversionResult pageResult =
                    convertPageShadings(page, pageNum, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys, seenFormKeys);

                
                stats.totalPages++;
                stats.totalShadings += pageResult.totalShadings;
                stats.directShadings += pageResult.directShadings;
                stats.patternShadings += pageResult.patternShadings;
                stats.convertedShadings += pageResult.convertedShadings;
                stats.skippedShadings += pageResult.skippedShadings;
                stats.unsupportedShadings += pageResult.unsupportedShadings;
                stats.errorShadings += pageResult.errorShadings;
                stats.functionType0Seen += pageResult.functionType0Seen;
                stats.functionType2Seen += pageResult.functionType2Seen;
                stats.functionType3Seen += pageResult.functionType3Seen;
                stats.functionType4Seen += pageResult.functionType4Seen;
                stats.functionType2Converted += pageResult.functionType2Converted;
                stats.functionType3Converted += pageResult.functionType3Converted;
                stats.functionType4Converted += pageResult.functionType4Converted;
                stats.type4EvalByIText += pageResult.type4EvalByIText;
                stats.type4EvalByGhostscript += pageResult.type4EvalByGhostscript;
                stats.type4EvalBySimplified += pageResult.type4EvalBySimplified;
                stats.type4EvalFailed += pageResult.type4EvalFailed;
                if (pageResult.lastType4FailureReason != null) {
                    stats.lastType4FailureReason = pageResult.lastType4FailureReason;
                }
            }

            log.info("Stage 0 Shading conversion: {} shadings, {} converted, {} skipped, {} errors",
                stats.totalShadings, stats.convertedShadings, stats.skippedShadings, stats.errorShadings);
            log.info("[STAGE0_TYPE4_SUMMARY] seen={}, converted={}, evalIText={}, evalGhostscript={}, evalSimplified={}, evalFailed={}",
                stats.functionType4Seen, stats.functionType4Converted, stats.type4EvalByIText,
                stats.type4EvalByGhostscript, stats.type4EvalBySimplified, stats.type4EvalFailed);

            if (stats.unsupportedShadings > 0 || stats.errorShadings > 0) {
                log.warn("Some Shadings could not be converted and may be rasterized by Ghostscript");
            }

        } catch (Exception e) {
            log.error("Failed to preprocess PDF: {}", e.getMessage(), e);
            throw new IOException("PDF preprocessing failed", e);
        } finally {
            
            FunctionConverter.clearIccProfilePath();
        }

        return stats;
    }

    






    private PageConversionResult convertPageShadings(PdfPage page, int pageNum,
                                                     Set<String> seenShadingKeys,
                                                     Set<String> seenFunctionKeys,
                                                     Set<String> convertedFunctionKeys,
                                                     Set<String> seenFormKeys) {
        PageConversionResult result = new PageConversionResult();

        try {
            PdfDictionary resources = page.getResources().getPdfObject();

            if (resources == null) {
                log.debug("  Page {} has no Resources", pageNum);
                return result;
            }

            result = convertResourcesShadings(
                resources, result, "Page" + pageNum, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys, seenFormKeys);

        } catch (Exception e) {
            log.error("  Failed to process page {}: {}", pageNum, e.getMessage(), e);
            result.errorShadings++;
        }

        return result;
    }

    private PageConversionResult convertResourcesShadings(PdfDictionary resources,
                                                          PageConversionResult result,
                                                          String ownerName,
                                                          Set<String> seenShadingKeys,
                                                          Set<String> seenFunctionKeys,
                                                          Set<String> convertedFunctionKeys,
                                                          Set<String> seenFormKeys) {
        if (resources == null) {
            return result;
        }

        PdfDictionary shadings = resources.getAsDictionary(PdfName.Shading);
        if (shadings != null && shadings.size() > 0) {
            log.info("  Found {} Shading(s) in {}", shadings.size(), ownerName);

            Set<PdfName> shadingNames = shadings.keySet();
            for (PdfName shadingName : shadingNames) {
                PdfObject shadingObj = shadings.get(shadingName);
                PdfDictionary shading = resolveToDictionary(shadingObj);

                if (shading == null) {
                    log.warn("  Shading '{}' is not a dictionary, skipping", shadingName);
                    result.errorShadings++;
                    continue;
                }

                processShading(
                    shadingObj, shading, ownerName + "/" + shadingName.getValue(), false,
                    result, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys);
            }
        }

        result = convertPatternsWithShadings(
            resources, result, ownerName, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys);
        result = convertFormXObjectShadings(
            resources, result, ownerName, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys, seenFormKeys);
        return result;
    }

    









    private PageConversionResult convertPatternsWithShadings(PdfDictionary resources,
                                                             PageConversionResult result,
                                                             String ownerName,
                                                             Set<String> seenShadingKeys,
                                                             Set<String> seenFunctionKeys,
                                                             Set<String> convertedFunctionKeys) {
        PdfDictionary patterns = resources.getAsDictionary(PdfName.Pattern);

        if (patterns == null || patterns.size() == 0) {
            return result;
        }

        log.info("  Found {} Pattern(s) in {}, checking for Shadings inside...", patterns.size(), ownerName);

        Set<PdfName> patternNames = patterns.keySet();
        for (PdfName patternName : patternNames) {
            PdfObject patternObj = patterns.get(patternName);
            PdfDictionary pattern = resolveToDictionary(patternObj);

            if (pattern == null) {
                continue;
            }

            
            PdfNumber patternType = pattern.getAsNumber(PdfName.PatternType);
            if (patternType == null || patternType.intValue() != 2) {
                
                continue;
            }

            
            PdfObject shadingObj = pattern.get(PdfName.Shading);
            if (shadingObj == null) {
                continue;
            }

            PdfDictionary shading = resolveToDictionary(shadingObj);
            if (shading == null) {
                log.warn("  Pattern '{}' has invalid Shading, skipping", patternName);
                result.errorShadings++;
                continue;
            }

            processShading(
                shadingObj, shading, ownerName + "/" + patternName.getValue() + "/Shading", true,
                result, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys);
        }

        return result;
    }

    private PageConversionResult convertFormXObjectShadings(PdfDictionary resources,
                                                            PageConversionResult result,
                                                            String ownerName,
                                                            Set<String> seenShadingKeys,
                                                            Set<String> seenFunctionKeys,
                                                            Set<String> convertedFunctionKeys,
                                                            Set<String> seenFormKeys) {
        PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
        if (xobjects == null) {
            return result;
        }

        for (PdfName xobjName : xobjects.keySet()) {
            PdfStream xobjStream = resolveToStream(xobjects.get(xobjName));
            if (xobjStream == null) {
                continue;
            }

            PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
            if (!PdfName.Form.equals(subtype)) {
                continue;
            }

            String formKey = buildObjectKey(xobjStream);
            if (!seenFormKeys.add(formKey)) {
                continue;
            }

            PdfDictionary formResources = xobjStream.getAsDictionary(PdfName.Resources);
            if (formResources == null) {
                continue;
            }

            log.info("  Entering Form XObject '{}' in {}", xobjName, ownerName);
            result = convertResourcesShadings(formResources, result,
                ownerName + "/" + xobjName.getValue(),
                seenShadingKeys, seenFunctionKeys, convertedFunctionKeys, seenFormKeys);
        }

        return result;
    }

    private void processShading(PdfObject shadingObj,
                                PdfDictionary shading,
                                String shadingName,
                                boolean fromPattern,
                                PageConversionResult result,
                                Set<String> seenShadingKeys,
                                Set<String> seenFunctionKeys,
                                Set<String> convertedFunctionKeys) {
        boolean firstEncounter = scanShadingDefinition(
            shadingObj, shading, result, seenShadingKeys, seenFunctionKeys, fromPattern);
        if (!firstEncounter) {
            log.debug("  Shading '{}' already processed, skipping duplicate reference", shadingName);
            return;
        }

        Set<String> shadingFunctionKeys = collectFunctionKeys(shading.get(PdfName.Function));
        if (!shadingFunctionKeys.isEmpty() && convertedFunctionKeys.containsAll(shadingFunctionKeys)) {
            shading.put(PdfName.ColorSpace, PdfName.DeviceCMYK);
            result.convertedShadings++;
            log.info("  Reusing already converted Function(s) for '{}', updating ColorSpace only", shadingName);
            return;
        }

        ShadingConverter.ConversionResult conversionResult = ShadingConverter.convertShading(shading, shadingName);
        applyShadingConversionResult(conversionResult, result);

        if (conversionResult.isSuccess() && !shadingFunctionKeys.isEmpty()) {
            convertedFunctionKeys.addAll(shadingFunctionKeys);
        }
    }

    private boolean scanShadingDefinition(PdfObject shadingObj, PdfDictionary shading, PageConversionResult result,
                                          Set<String> seenShadingKeys, Set<String> seenFunctionKeys,
                                          boolean fromPattern) {
        String shadingKey = buildObjectKey(shadingObj != null ? shadingObj : shading);
        if (!seenShadingKeys.add(shadingKey)) {
            return false;
        }

        result.totalShadings++;
        if (fromPattern) {
            result.patternShadings++;
        } else {
            result.directShadings++;
        }

        PdfNumber shadingType = shading.getAsNumber(PdfName.ShadingType);
        if (shadingType != null) {
            if (shadingType.intValue() == 2) {
                result.shadingType2++;
            } else if (shadingType.intValue() == 3) {
                result.shadingType3++;
            }
        }

        recordFunctionTypes(shading.get(PdfName.Function), result, seenFunctionKeys);
        return true;
    }

    private Set<String> collectFunctionKeys(PdfObject functionObj) {
        Set<String> functionKeys = new HashSet<>();
        collectFunctionKeys(functionObj, functionKeys);
        return functionKeys;
    }

    private void collectFunctionKeys(PdfObject functionObj, Set<String> functionKeys) {
        if (functionObj == null) {
            return;
        }

        if (functionObj.isIndirectReference()) {
            PdfIndirectReference reference = (PdfIndirectReference) functionObj;
            functionKeys.add(reference.getObjNumber() + ":" + reference.getGenNumber());
            PdfObject resolved = reference.getRefersTo();
            if (resolved != null) {
                collectFunctionKeys(resolved, functionKeys);
            }
            return;
        }

        if (functionObj.isArray()) {
            PdfArray array = (PdfArray) functionObj;
            for (int i = 0; i < array.size(); i++) {
                collectFunctionKeys(array.get(i), functionKeys);
            }
            return;
        }

        if (!functionObj.isDictionary() && !functionObj.isStream()) {
            return;
        }

        functionKeys.add(buildObjectKey(functionObj));
    }

    private void recordFunctionTypes(PdfObject functionObj, PageConversionResult result, Set<String> seenFunctionKeys) {
        if (functionObj == null) {
            return;
        }

        if (functionObj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) functionObj).getRefersTo();
            if (resolved != null) {
                recordFunctionTypes(resolved, result, seenFunctionKeys);
            }
            return;
        }

        if (functionObj.isArray()) {
            PdfArray array = (PdfArray) functionObj;
            for (int i = 0; i < array.size(); i++) {
                recordFunctionTypes(array.get(i), result, seenFunctionKeys);
            }
            return;
        }

        if (!functionObj.isDictionary() && !functionObj.isStream()) {
            return;
        }

        String functionKey = buildObjectKey(functionObj);
        if (!seenFunctionKeys.add(functionKey)) {
            return;
        }

        PdfDictionary functionDict = (PdfDictionary) functionObj;
        PdfNumber functionType = functionDict.getAsNumber(PdfName.FunctionType);
        if (functionType == null) {
            return;
        }

        switch (functionType.intValue()) {
            case 0 -> result.functionType0Seen++;
            case 2 -> result.functionType2Seen++;
            case 3 -> result.functionType3Seen++;
            case 4 -> result.functionType4Seen++;
            default -> {
                
            }
        }
    }

    private void applyShadingConversionResult(ShadingConverter.ConversionResult conversionResult, PageConversionResult result) {
        if (conversionResult.isSuccess()) {
            result.convertedShadings++;
        } else if (conversionResult.isSkipped()) {
            result.skippedShadings++;
        } else if (conversionResult.isUnsupported()) {
            result.unsupportedShadings++;
            log.warn("    ⚠️  {}", conversionResult.getMessage());
        } else {
            result.errorShadings++;
            log.error("    ❌ {}", conversionResult.getMessage());
        }

        applyFunctionConversionStats(conversionResult.getFunctionResult(), result);
    }

    private void applyFunctionConversionStats(FunctionConverter.ConversionResult functionResult, PageConversionResult result) {
        if (functionResult == null) {
            return;
        }

        result.functionType2Converted += functionResult.getConvertedType2Count();
        result.functionType3Converted += functionResult.getConvertedType3Count();
        result.functionType4Converted += functionResult.getConvertedType4Count();
        result.type4EvalByIText += functionResult.getType4EvalByITextCount();
        result.type4EvalByGhostscript += functionResult.getType4EvalByGhostscriptCount();
        result.type4EvalBySimplified += functionResult.getType4EvalBySimplifiedCount();
        result.type4EvalFailed += functionResult.getType4EvalFailedCount();
        if (functionResult.getFailureReason() != null) {
            result.lastType4FailureReason = functionResult.getFailureReason();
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

    private String buildObjectKey(PdfObject obj) {
        if (obj == null) {
            return "null";
        }

        PdfIndirectReference indirectReference = null;
        if (obj.isIndirectReference()) {
            indirectReference = (PdfIndirectReference) obj;
        } else if (obj.getIndirectReference() != null) {
            indirectReference = obj.getIndirectReference();
        }

        if (indirectReference != null) {
            return indirectReference.getObjNumber() + ":" + indirectReference.getGenNumber();
        }

        return obj.getType() + ":" + System.identityHashCode(obj);
    }

    


    public static class ConversionStats {
        public int totalPages = 0;
        public int totalShadings = 0;
        public int directShadings = 0;
        public int patternShadings = 0;
        public int convertedShadings = 0;     
        public int skippedShadings = 0;       
        public int unsupportedShadings = 0;   
        public int errorShadings = 0;         
        public int functionType0Seen = 0;
        public int functionType2Seen = 0;
        public int functionType3Seen = 0;
        public int functionType4Seen = 0;
        public int functionType2Converted = 0;
        public int functionType3Converted = 0;
        public int functionType4Converted = 0;
        public int type4EvalByIText = 0;
        public int type4EvalByGhostscript = 0;
        public int type4EvalBySimplified = 0;
        public int type4EvalFailed = 0;
        public String lastType4FailureReason = null;

        public boolean hasErrors() {
            return errorShadings > 0;
        }

        public boolean hasUnsupported() {
            return unsupportedShadings > 0;
        }

        public boolean allConverted() {
            return totalShadings > 0 &&
                   convertedShadings == totalShadings;
        }

        public boolean allSkipped() {
            return totalShadings > 0 &&
                   skippedShadings == totalShadings;
        }

        public double getConversionRate() {
            if (totalShadings == 0) return 0.0;
            return (double) convertedShadings / totalShadings;
        }

        @Override
        public String toString() {
            return String.format(
                "ConversionStats{pages=%d, total=%d, direct=%d, pattern=%d, converted=%d, skipped=%d, unsupported=%d, errors=%d, type4Seen=%d, type4Converted=%d, type4EvalFailed=%d}",
                totalPages, totalShadings, directShadings, patternShadings, convertedShadings, skippedShadings,
                unsupportedShadings, errorShadings, functionType4Seen, functionType4Converted, type4EvalFailed
            );
        }
    }

    


    private static class PageConversionResult {
        int totalShadings = 0;
        int directShadings = 0;
        int patternShadings = 0;
        int convertedShadings = 0;
        int skippedShadings = 0;
        int unsupportedShadings = 0;
        int errorShadings = 0;
        int shadingType2 = 0;
        int shadingType3 = 0;
        int functionType0Seen = 0;
        int functionType2Seen = 0;
        int functionType3Seen = 0;
        int functionType4Seen = 0;
        int functionType2Converted = 0;
        int functionType3Converted = 0;
        int functionType4Converted = 0;
        int type4EvalByIText = 0;
        int type4EvalByGhostscript = 0;
        int type4EvalBySimplified = 0;
        int type4EvalFailed = 0;
        String lastType4FailureReason = null;
    }
}
