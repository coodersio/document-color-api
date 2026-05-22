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

/**
 * SMask 预转换服务
 *
 * 核心功能：在 Ghostscript 处理之前，将 PDF 中的 SMask 蒙版形状从 RGB 转换为灰度
 *
 * 问题背景：
 * - Ghostscript 在转换 RGB→CMYK 时，会将 SMask 蒙版形状中的颜色也转换为 CMYK
 * - 但是 Alpha SMask 规范要求使用灰度值定义透明度
 * - CMYK 颜色在 SMask 中的解释是不确定的
 * - Adobe Illustrator 严格解析，无法正确解释 CMYK 格式的 Alpha 蒙版
 * - 结果：部分元素在 Illustrator 中不可见
 *
 * 解决方案：
 * - 在 Ghostscript 处理之前，将 SMask 蒙版形状中的 RGB 颜色预转换为灰度
 * - 这样 Ghostscript 就不会将其转换为 CMYK
 * - 蒙版将保持灰度格式，正确定义透明度
 *
 * 工作流程：
 * 1. 遍历所有页面的 Resources
 * 2. 找到所有 ExtGState 中的 SMask 定义
 * 3. 获取 SMask 的蒙版形状 XObject
 * 4. 将蒙版形状中的 RGB 颜色操作符转换为灰度
 * 5. 保存修改后的 PDF
 */
@Service
public class PreConvertSMaskService {

    private static final Logger log = LoggerFactory.getLogger(PreConvertSMaskService.class);

    // RGB 颜色操作符模式: "r g b rg" (stroke) or "r g b scn/sc" (fill)
    private static final Pattern RGB_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(rg|RG|scn|SCN|sc|SC)"
    );

    // CMYK 颜色操作符模式: "c m y k k" (fill) or "c m y k K" (stroke)
    private static final Pattern CMYK_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(k|K)"
    );

    /**
     * 预转换 PDF 中的 SMask 蒙版形状为灰度
     *
     * @param inputPdfPath 输入 PDF 路径
     * @param outputPdfPath 输出 PDF 路径
     * @return 转换统计结果
     * @throws IOException 如果读写 PDF 失败
     */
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

            // 跟踪已处理的 XObject（避免重复处理）
            Set<PdfIndirectReference> processedXObjects = new HashSet<>();

            // 遍历所有页面
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);

                log.debug("Processing Page {}/{}", pageNum, totalPages);

                PageConversionResult pageResult = convertPageSMasks(page, pageNum, processedXObjects);

                // 累计统计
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

    /**
     * 转换单个页面的所有 SMask
     */
    private PageConversionResult convertPageSMasks(PdfPage page, int pageNum,
                                                    Set<PdfIndirectReference> processedXObjects) {
        PageConversionResult result = new PageConversionResult();

        try {
            PdfDictionary resources = page.getResources().getPdfObject();

            if (resources == null) {
                log.debug("  Page {} has no Resources", pageNum);
                return result;
            }

            // 获取 ExtGState 字典（包含 SMask 定义）
            PdfDictionary extGStates = resources.getAsDictionary(PdfName.ExtGState);

            if (extGStates != null && extGStates.size() > 0) {
                log.debug("  Found {} ExtGState(s)", extGStates.size());

                // 遍历每个 ExtGState
                for (PdfName gsName : extGStates.keySet()) {
                    PdfObject gsObj = extGStates.get(gsName);
                    PdfDictionary extGState = resolveToDictionary(gsObj);

                    if (extGState == null) {
                        continue;
                    }

                    // 检查是否有 SMask
                    PdfObject smaskObj = extGState.get(PdfName.SMask);
                    if (smaskObj == null || smaskObj.isName()) {
                        // SMask 是 /None 或不存在
                        continue;
                    }

                    result.totalSMasks++;

                    // 处理 SMask
                    boolean converted = processSMask(smaskObj, gsName.getValue(), processedXObjects);
                    if (converted) {
                        result.convertedSMasks++;
                    } else {
                        result.skippedSMasks++;
                    }
                }
            }

            // 也检查 XObject 中的 Form（可能嵌套 SMask）
            PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
            if (xobjects != null) {
                for (PdfName xobjName : xobjects.keySet()) {
                    PdfObject xobjObj = xobjects.get(xobjName);
                    PdfStream xobjStream = resolveToStream(xobjObj);

                    if (xobjStream != null) {
                        PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
                        if (PdfName.Form.equals(subtype)) {
                            // Form XObject 可能有自己的 Resources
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

    /**
     * 处理 Form XObject 中的 SMask
     */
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

    /**
     * 处理单个 SMask 定义
     *
     * SMask 结构:
     * << /Type /Mask
     *    /S /Alpha (或 /Luminosity)
     *    /G reference_to_xobject  <- 这是蒙版形状
     * >>
     */
    private boolean processSMask(PdfObject smaskObj, String name,
                                  Set<PdfIndirectReference> processedXObjects) {
        try {
            PdfDictionary smask = resolveToDictionary(smaskObj);
            if (smask == null) {
                log.debug("  SMask '{}' is not a dictionary", name);
                return false;
            }

            // 获取 SMask 类型
            PdfName subtype = smask.getAsName(new PdfName("S"));
            if (subtype == null) {
                log.debug("  SMask '{}' has no /S entry", name);
                return false;
            }

            // 获取蒙版形状 XObject (G entry)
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

            // 检查是否已处理
            PdfIndirectReference ref = maskXObject.getIndirectReference();
            if (ref != null && processedXObjects.contains(ref)) {
                log.debug("  SMask '{}' already processed, skipping", name);
                return false;
            }

            // 转换蒙版形状内容为灰度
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

    /**
     * 将蒙版形状的内容流转换为灰度
     *
     * Alpha SMask 工作原理:
     * - 蒙版形状定义了哪些区域应用透明度效果
     * - 灰度值 1 (白色) = 完全不透明 (内容可见)
     * - 灰度值 0 (黑色) = 完全透明 (内容不可见)
     *
     * 转换规则:
     * - 所有 RGB/CMYK 颜色 → 灰度 1 (白色，表示该区域可见)
     * - 这确保被蒙版覆盖的区域完全不透明
     */
    private boolean convertMaskContentToGrayscale(PdfStream maskXObject, String name) {
        try {
            // 获取内容流
            byte[] contentBytes = maskXObject.getBytes();
            if (contentBytes == null || contentBytes.length == 0) {
                log.debug("  SMask '{}' has empty content", name);
                return false;
            }

            String content = new String(contentBytes, StandardCharsets.ISO_8859_1);
            String originalContent = content;

            // 转换 RGB 颜色为灰度 1 (白色 = 不透明)
            Matcher rgbMatcher = RGB_COLOR_PATTERN.matcher(content);
            StringBuffer sb = new StringBuffer();
            int rgbCount = 0;

            while (rgbMatcher.find()) {
                float r = Float.parseFloat(rgbMatcher.group(1));
                float g = Float.parseFloat(rgbMatcher.group(2));
                float b = Float.parseFloat(rgbMatcher.group(3));
                String operator = rgbMatcher.group(4);

                // 对于 Alpha SMask，使用灰度 1 表示该区域完全不透明
                float gray = 1.0f;

                // 确定替换操作符
                String grayOperator;
                if (operator.equals("rg") || operator.equals("scn") || operator.equals("sc")) {
                    grayOperator = "g";  // 填充灰度
                } else {
                    grayOperator = "G";  // 描边灰度
                }

                String replacement = String.format("%.6f %s", gray, grayOperator);
                rgbMatcher.appendReplacement(sb, replacement);
                rgbCount++;

                log.debug("    RGB→Gray: ({},{},{}) → {} (opaque) [{}→{}]",
                    r, g, b, gray, operator, grayOperator);
            }
            rgbMatcher.appendTail(sb);
            content = sb.toString();

            // 转换 CMYK 颜色为灰度 1 (白色 = 不透明)
            Matcher cmykMatcher = CMYK_COLOR_PATTERN.matcher(content);
            sb = new StringBuffer();
            int cmykCount = 0;

            while (cmykMatcher.find()) {
                float c = Float.parseFloat(cmykMatcher.group(1));
                float m = Float.parseFloat(cmykMatcher.group(2));
                float y = Float.parseFloat(cmykMatcher.group(3));
                float k = Float.parseFloat(cmykMatcher.group(4));
                String operator = cmykMatcher.group(5);

                // 对于 Alpha SMask，使用灰度 1 表示该区域完全不透明
                float gray = 1.0f;

                // 确定替换操作符
                String grayOperator = operator.equals("k") ? "g" : "G";

                String replacement = String.format("%.6f %s", gray, grayOperator);
                cmykMatcher.appendReplacement(sb, replacement);
                cmykCount++;

                log.debug("    CMYK→Gray: ({},{},{},{}) → {} (opaque) [{}→{}]",
                    c, m, y, k, gray, operator, grayOperator);
            }
            cmykMatcher.appendTail(sb);
            content = sb.toString();

            // 检查是否有变化
            if (content.equals(originalContent)) {
                log.debug("  SMask '{}' has no color operators to convert", name);
                return false;
            }

            // 更新内容流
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

    /**
     * 解析 PdfObject 为 PdfDictionary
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
            if (resolved != null && resolved.isStream()) {
                return (PdfStream) resolved;
            }
        }

        return null;
    }

    /**
     * 解析 PdfObject 为 PdfStream
     */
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

    /**
     * 转换统计
     */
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

    /**
     * 页面转换结果
     */
    private static class PageConversionResult {
        int totalSMasks = 0;
        int convertedSMasks = 0;
        int skippedSMasks = 0;
        int errorSMasks = 0;
    }
}
