package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Shading 预转换服务
 *
 * 核心功能：在 Ghostscript 处理之前，将 PDF 中的 Shading 从 RGB/Gray 转换为 CMYK
 *
 * 工作流程：
 * 1. 读取 PDF
 * 2. 遍历所有页面的 Resources
 * 3. 找到所有 Shading 对象
 * 4. 将 RGB/Gray Shading 转换为 CMYK
 * 5. 保存修改后的 PDF
 * 6. 传递给 Ghostscript（Ghostscript 会保留 CMYK Shading 为矢量）
 *
 * 理论依据：
 * Ghostscript: "Shadings should generally only be rendered to images if
 * ColorConversionStrategy specifies a color space different to that of the shading"
 *
 * 因此：
 * - RGB Shading + GS CMYK 策略 = 栅格化 ❌
 * - CMYK Shading + GS CMYK 策略 = 保留矢量 ✅
 */
@Service
public class PreConvertShadingService {

    private static final Logger log = LoggerFactory.getLogger(PreConvertShadingService.class);

    /**
     * 预转换 PDF 中的 Shading 对象
     *
     * @param inputPdfPath 输入 PDF 路径
     * @param outputPdfPath 输出 PDF 路径
     * @return 转换统计结果
     * @throws IOException 如果读写 PDF 失败
     */
    public ConversionStats preprocessShadings(String inputPdfPath, String outputPdfPath) throws IOException {
        return preprocessShadings(inputPdfPath, outputPdfPath, null);
    }

    /**
     * 预转换 PDF 中的 Shading 对象（支持 ICC Profile）
     *
     * @param inputPdfPath 输入 PDF 路径
     * @param outputPdfPath 输出 PDF 路径
     * @param iccProfilePath ICC Profile 文件路径（可选，null 时使用简化公式）
     * @return 转换统计结果
     * @throws IOException 如果读写 PDF 失败
     */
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

        // 🔧 处理ICC Profile路径：区分"default"标记和自定义ICC
        // - 如果是"default"标记：不设置ThreadLocal，让FunctionConverter使用fallback搜索
        //   这样会优先找到default_cmyk.icc（因为我们已调整了优先级）
        // - 如果是自定义ICC路径：设置ThreadLocal，让FunctionConverter明确使用该ICC
        if (iccProfilePath != null && !iccProfilePath.isEmpty() && !"default".equals(iccProfilePath)) {
            FunctionConverter.setIccProfilePath(iccProfilePath);
        }

        try (PdfReader reader = new PdfReader(inputPdfPath);
             PdfWriter writer = new PdfWriter(outputPdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader, writer)) {

            int totalPages = pdfDoc.getNumberOfPages();
            log.info("Total pages: {}", totalPages);

            // 遍历所有页面
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);

                log.info("\nProcessing Page {}/{}", pageNum, totalPages);

                PageConversionResult pageResult =
                    convertPageShadings(page, pageNum, seenShadingKeys, seenFunctionKeys, convertedFunctionKeys, seenFormKeys);

                // 累计统计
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
            // 清除 ThreadLocal（防止内存泄漏）
            FunctionConverter.clearIccProfilePath();
        }

        return stats;
    }

    /**
     * 转换单个页面的所有 Shading
     *
     * @param page PDF 页面
     * @param pageNum 页码（用于日志）
     * @return 页面转换结果
     */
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

    /**
     * 转换 Pattern 中的 Shading（Pattern Type 2 - Shading Pattern）
     *
     * 一些设计工具导出的 PDF 会将渐变放在 Pattern 中而不是直接在 Shading 中
     *
     * @param resources 页面 Resources
     * @param result 累计结果
     * @param pageNum 页码
     * @return 更新后的结果
     */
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

            // 检查 PatternType
            PdfNumber patternType = pattern.getAsNumber(PdfName.PatternType);
            if (patternType == null || patternType.intValue() != 2) {
                // Pattern Type 2 才是 Shading Pattern
                continue;
            }

            // Pattern Type 2 包含 Shading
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
                // ignore unsupported function type counts for now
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

    /**
     * 解析 PdfObject 为 PdfDictionary
     *
     * 处理间接引用
     *
     * @param obj PDF 对象
     * @return PdfDictionary 或 null
     */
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

    /**
     * 转换统计
     */
    public static class ConversionStats {
        public int totalPages = 0;
        public int totalShadings = 0;
        public int directShadings = 0;
        public int patternShadings = 0;
        public int convertedShadings = 0;     // 成功转换
        public int skippedShadings = 0;       // 已经是 CMYK
        public int unsupportedShadings = 0;   // 不支持的类型
        public int errorShadings = 0;         // 转换失败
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

    /**
     * 页面转换结果
     */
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
