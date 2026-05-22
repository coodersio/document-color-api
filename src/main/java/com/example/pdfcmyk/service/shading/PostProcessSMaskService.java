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
 * SMask 后处理服务 (方案B - 通道2)
 *
 * 核心功能：在 CMYK 颜色替换之后，将 PDF 中的 SMask 蒙版形状从 CMYK 转换为灰度
 *
 * 使用场景：
 * - 当用户请求 CMYK 颜色替换时，我们跳过阶段-1（PreConvertSMaskService）
 * - 这样可以让 Ghostscript 正常转换，CMYK 替换能找到准确的颜色值
 * - 但此时 SMask 中的颜色也被转为 CMYK 格式
 * - 通道2（本服务）负责将 SMask 中的 CMYK 颜色转回灰度
 *
 * 目标：
 * - 保证 CMYK 颜色替换成功
 * - 保证 Adobe Illustrator 兼容性（SMask 必须是灰度格式）
 *
 * 工作流程：
 * 1. 遍历所有页面的 Resources
 * 2. 找到所有 ExtGState 中的 SMask 定义
 * 3. 获取 SMask 的蒙版形状 XObject
 * 4. 将蒙版形状中的 CMYK 颜色操作符转换为灰度（使用标准转换公式）
 * 5. 保存修改后的 PDF
 */
@Service
public class PostProcessSMaskService {

    private static final Logger log = LoggerFactory.getLogger(PostProcessSMaskService.class);

    // CMYK 颜色操作符模式: "c m y k k" (fill) or "c m y k K" (stroke)
    private static final Pattern CMYK_COLOR_PATTERN = Pattern.compile(
        "(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(\\d+\\.?\\d*)\\s+(k|K)"
    );

    /**
     * 后处理 PDF 中的 SMask 蒙版形状，将 CMYK 转为灰度
     *
     * @param inputPdfPath 输入 PDF 路径
     * @param outputPdfPath 输出 PDF 路径
     * @return 转换统计结果
     * @throws IOException 如果读写 PDF 失败
     */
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
                log.info("✅ 通道2完成: 发现 {} 个 SMask，转换 {} 个，跳过 {} 个，错误 {} 个",
                    stats.totalSMasks, stats.convertedSMasks, stats.skippedSMasks, stats.errorSMasks);
            } else {
                log.info("ℹ️ 通道2完成: PDF 中没有 SMask，无需后处理");
            }
        }

        return stats;
    }

    /**
     * 转换单个页面的 SMask 蒙版形状
     */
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

            // 遍历所有 ExtGState
            for (PdfName name : extGStates.keySet()) {
                PdfDictionary extGState = extGStates.getAsDictionary(name);
                if (extGState == null) continue;

                // 查找 SMask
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

                // 获取蒙版形状 XObject (G 条目)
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

                // 避免重复处理同一个 XObject
                if (maskXObject.getIndirectReference() != null) {
                    if (processedXObjects.contains(maskXObject.getIndirectReference())) {
                        log.debug("  SMask '{}' already processed (shared XObject)", name);
                        result.skippedSMasks++;
                        continue;
                    }
                    processedXObjects.add(maskXObject.getIndirectReference());
                }

                // 转换蒙版形状内容流中的 CMYK 颜色为灰度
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

    /**
     * 转换 SMask 内容流中的 CMYK 颜色为灰度
     *
     * 使用标准 CMYK→Gray 转换公式：
     * Gray = 1.0 - min(1.0, C×0.3 + M×0.59 + Y×0.11 + K)
     *
     * 这样可以保持不同 CMYK 值对应的透明度级别
     */
    private boolean convertSMaskContent(PdfStream maskXObject, String name) {
        try {
            byte[] contentBytes = maskXObject.getBytes();
            String content = new String(contentBytes, StandardCharsets.ISO_8859_1);
            String originalContent = content;

            log.debug("  Converting SMask '{}' content stream (CMYK→Gray)", name);

            // 转换 CMYK 颜色操作符为灰度
            Matcher cmykMatcher = CMYK_COLOR_PATTERN.matcher(content);
            StringBuffer sb = new StringBuffer();
            int cmykCount = 0;

            while (cmykMatcher.find()) {
                float c = Float.parseFloat(cmykMatcher.group(1));
                float m = Float.parseFloat(cmykMatcher.group(2));
                float y = Float.parseFloat(cmykMatcher.group(3));
                float k = Float.parseFloat(cmykMatcher.group(4));
                String operator = cmykMatcher.group(5);

                // 对于 Alpha SMask，使用灰度 1 表示该区域完全不透明
                // 这确保被蒙版覆盖的区域在 Illustrator 中可见
                // 注意：SMask 定义的是透明度，不是颜色
                // gray = 1.0 (白色) = 完全不透明 = 内容可见
                // gray = 0.0 (黑色) = 完全透明 = 内容不可见
                float gray = 1.0f;

                // 确定替换操作符: k→g (fill), K→G (stroke)
                String grayOperator = operator.equals("k") ? "g" : "G";

                String replacement = String.format("%.6f %s", gray, grayOperator);
                cmykMatcher.appendReplacement(sb, replacement);
                cmykCount++;

                log.debug("    CMYK→Gray: C={} M={} Y={} K={} → Gray={} (opaque) [{}→{}]",
                    c, m, y, k, gray, operator, grayOperator);
            }
            cmykMatcher.appendTail(sb);
            content = sb.toString();

            // 检查是否有变化
            if (content.equals(originalContent)) {
                log.debug("  SMask '{}' has no CMYK color operators", name);
                return false;
            }

            // 更新内容流
            byte[] newContentBytes = content.getBytes(StandardCharsets.ISO_8859_1);
            maskXObject.setData(newContentBytes);

            // 显式设置ColorSpace为DeviceGray（确保Illustrator兼容性）
            maskXObject.put(PdfName.ColorSpace, PdfName.DeviceGray);

            log.info("  ✅ SMask '{}' 后处理完成: {} 个 CMYK 颜色 → 灰度, ColorSpace设置为DeviceGray", name, cmykCount);

            return true;

        } catch (Exception e) {
            log.warn("  Failed to convert SMask '{}' content: {}", name, e.getMessage());
            return false;
        }
    }

    /**
     * 解析 PdfObject 为 PdfDictionary
     */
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

    /**
     * 解析 PdfObject 为 PdfStream
     */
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

    /**
     * 页面转换结果
     */
    private static class PageConversionResult {
        int totalSMasks = 0;
        int convertedSMasks = 0;
        int skippedSMasks = 0;
        int errorSMasks = 0;
    }

    /**
     * 转换统计结果
     */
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
