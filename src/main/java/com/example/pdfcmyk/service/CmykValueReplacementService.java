package com.example.pdfcmyk.service;

import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.geom.PageSize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CMYK值精确替换服务
 * 在已经是CMYK格式的PDF中进行精确的CMYK值替换
 */
@Service
public class CmykValueReplacementService {
    
    private static final Logger log = LoggerFactory.getLogger(CmykValueReplacementService.class);
    
    /**
     * CMYK颜色映射配置
     */
    public static class CmykMapping {
        private float[] sourceCmyk;
        private final float[] targetCmyk;
        private final String description;
        private final float tolerance;
        
        public CmykMapping(float[] sourceCmyk, float[] targetCmyk, String description, float tolerance) {
            this.sourceCmyk = sourceCmyk;
            this.targetCmyk = targetCmyk;
            this.description = description;
            this.tolerance = tolerance;
        }
        
        public float[] getSourceCmyk() { return sourceCmyk; }
        public float[] getTargetCmyk() { return targetCmyk; }
        public String getDescription() { return description; }
        public float getTolerance() { return tolerance; }
        
        public void updateSourceCmyk(float[] newSourceCmyk) {
            this.sourceCmyk = Arrays.copyOf(newSourceCmyk, newSourceCmyk.length);
        }
        
        @Override
        public String toString() {
            return String.format("%s: CMYK(%.3f,%.3f,%.3f,%.3f) -> CMYK(%.3f,%.3f,%.3f,%.3f) [容差:%.3f]",
                description, 
                sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3],
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3],
                tolerance);
        }
    }
    
    /**
     * 执行CMYK值的精确替换
     * 
     * @param inputPdfBytes 输入PDF字节数组
     * @param outputPath 输出PDF文件路径
     * @param cmykMappings CMYK颜色映射配置
     * @return 替换结果信息
     */
    public ReplacementResult replaceCmykValues(byte[] inputPdfBytes, String outputPath, 
                                             CmykMapping... cmykMappings) {
        try {
            log.info("🎨 开始CMYK值精确替换处理");
            
            // 创建CMYK映射表
            List<CmykMapping> mappingList = new ArrayList<>();
            for (CmykMapping mapping : cmykMappings) {
                mappingList.add(mapping);
                log.info("📋 添加CMYK映射: {}", mapping);
            }
            
            // 读取源PDF
            PdfDocument sourcePdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputPdfBytes)));
            
            // 创建目标PDF
            PdfDocument targetPdf = new PdfDocument(new PdfWriter(new FileOutputStream(outputPath)));
            
            int totalReplacements = 0;
            int totalPages = sourcePdf.getNumberOfPages();
            
            // 逐页处理
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage sourcePage = sourcePdf.getPage(pageNum);
                PdfPage targetPage = targetPdf.addNewPage(PageSize.A4);
                
                // 复制页面内容并替换CMYK值
                int pageReplacements = processPageWithCmykReplacement(sourcePage, targetPage, mappingList);
                totalReplacements += pageReplacements;
                
                log.info("✓ 第{}页完成，替换了{}个CMYK值", pageNum, pageReplacements);
            }
            
            // 关闭PDF文档
            sourcePdf.close();
            targetPdf.close();
            
            String message = String.format("CMYK值替换完成！总共替换了%d个颜色值，处理了%d页", 
                totalReplacements, totalPages);
            log.info("✅ {}", message);
            
            return new ReplacementResult(true, message, totalReplacements, totalPages);
            
        } catch (Exception e) {
            String error = "CMYK值替换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new ReplacementResult(false, error, 0, 0);
        }
    }
    
    /**
     * 处理单页的CMYK值替换
     */
    private int processPageWithCmykReplacement(PdfPage sourcePage, PdfPage targetPage, 
                                              List<CmykMapping> mappingList) {
        try {
            log.info("🔧 开始处理页面CMYK值替换");
            
            // 复制页面资源和属性
            copyPageResources(sourcePage, targetPage);
            
            // 获取页面内容流
            PdfDictionary pageDict = sourcePage.getPdfObject();
            PdfStream contentStream = pageDict.getAsStream(PdfName.Contents);
            
            if (contentStream == null) {
                log.warn("⚠️ 页面没有内容流");
                return 0;
            }
            
            // 读取原始内容
            byte[] contentBytes = contentStream.getBytes();
            String contentString = new String(contentBytes);
            
            log.info("📄 原始内容长度: {} 字节", contentBytes.length);
            
            // 执行CMYK值替换
            String modifiedContent = replaceCmykValuesInContent(contentString, mappingList);
            
            // 创建新的内容流并设置到目标页面
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            int replacements = countReplacements(contentString, modifiedContent);
            log.info("✅ 页面内容流处理完成，替换了 {} 个CMYK值", replacements);

            // 处理XObject资源中的CMYK颜色 (递归扫描)
            int xobjectReplacements = processXObjectResources(targetPage, mappingList);
            log.info("✅ XObject处理完成，替换了 {} 个CMYK值", xobjectReplacements);

            int totalReplacements = replacements + xobjectReplacements;
            log.info("✅ 页面总共替换了 {} 个CMYK值 (内容流:{}, XObject:{})",
                totalReplacements, replacements, xobjectReplacements);

            return totalReplacements;

        } catch (Exception e) {
            log.error("❌ 处理页面CMYK值替换失败", e);
            return 0;
        }
    }
    
    /**
     * 处理页面Resources中的XObject，递归替换CMYK颜色
     */
    private int processXObjectResources(PdfPage page, List<CmykMapping> mappingList) {
        int totalReplacements = 0;

        try {
            PdfDictionary pageDict = page.getPdfObject();
            PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);

            if (resources == null) {
                log.debug("页面没有Resources");
                return 0;
            }

            PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
            if (xobjects == null) {
                log.debug("页面Resources中没有XObject");
                return 0;
            }

            log.info("🔍 开始处理XObject资源，共 {} 个XObject", xobjects.size());

            // 遍历所有XObject
            for (PdfName xobjName : xobjects.keySet()) {
                PdfObject xobjRef = xobjects.get(xobjName);
                PdfStream xobjStream = resolveToStream(xobjRef);

                if (xobjStream == null) {
                    log.debug("  跳过XObject '{}': 无法解析为Stream", xobjName);
                    continue;
                }

                // 检查是否是Form XObject (只处理Form XObject，不处理Image XObject)
                PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
                if (subtype == null || !PdfName.Form.equals(subtype)) {
                    log.debug("  跳过XObject '{}': 不是Form XObject (Subtype={})", xobjName, subtype);
                    continue;
                }

                log.info("  📄 处理Form XObject '{}'", xobjName);

                // 获取XObject内容流
                byte[] xobjBytes = xobjStream.getBytes();
                String xobjContent = new String(xobjBytes);

                log.debug("    原始内容长度: {} 字节", xobjBytes.length);

                // 在XObject内容中替换CMYK值
                String modifiedXobjContent = replaceCmykValuesInContent(xobjContent, mappingList);

                // 如果内容有变化，更新XObject
                int xobjReplacements = countReplacements(xobjContent, modifiedXobjContent);
                if (xobjReplacements > 0) {
                    xobjStream.setData(modifiedXobjContent.getBytes());
                    log.info("    ✅ XObject '{}' 替换了 {} 个CMYK值", xobjName, xobjReplacements);
                    totalReplacements += xobjReplacements;
                } else {
                    log.debug("    XObject '{}' 没有需要替换的CMYK值", xobjName);
                }

                // 递归处理XObject内部的Resources (如果存在嵌套XObject)
                PdfDictionary xobjResources = xobjStream.getAsDictionary(PdfName.Resources);
                if (xobjResources != null && xobjResources.containsKey(PdfName.XObject)) {
                    log.info("    🔄 发现嵌套XObject，递归处理");
                    // 创建临时页面对象用于递归
                    PdfPage tempPage = page.getDocument().addNewPage();
                    tempPage.getPdfObject().put(PdfName.Resources, xobjResources);
                    int nestedReplacements = processXObjectResources(tempPage, mappingList);
                    page.getDocument().removePage(tempPage);
                    totalReplacements += nestedReplacements;
                    log.info("    ✅ 嵌套XObject处理完成，替换了 {} 个CMYK值", nestedReplacements);
                }
            }

            return totalReplacements;

        } catch (Exception e) {
            log.error("❌ 处理XObject资源失败", e);
            return totalReplacements;
        }
    }

    /**
     * 将PdfObject解析为PdfStream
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
     * 在内容字符串中替换CMYK值
     * 支持 \"c m y k k\" 和 \"c m y k K\" 操作符
     */
    private String replaceCmykValuesInContent(String content, List<CmykMapping> mappingList) {
        String modifiedContent = content;
        int replacementCount = 0;
        
        // CMYK颜色操作符模式: "c m y k k/K"
        // 支持小数和整数格式，包括科学计数法
        Pattern cmykPattern = Pattern.compile(
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([kK])"
        );
        
        Matcher matcher = cmykPattern.matcher(content);
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;
        
        log.info("🔍 开始扫描CMYK颜色操作符，映射表大小: {}", mappingList.size());
        log.info("📋 内容预览: {}", content.length() > 200 ? content.substring(0, 200) + "..." : content);
        
        while (matcher.find()) {
            try {
                // 提取CMYK值
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                // log.info("🎨 发现CMYK颜色: {},{},{},{} {}", c, m, y, k, operator);
                
                // 查找最佳匹配的CMYK映射
                CmykMapping bestMapping = findBestCmykMatch(new float[]{c, m, y, k}, mappingList);
                
                if (bestMapping != null) {
                    // 添加之前的内容
                    result.append(content, lastEnd, matcher.start());
                    
                    // 替换为新的CMYK值
                    float[] newCmyk = bestMapping.getTargetCmyk();
                    String replacement = String.format("%.6f %.6f %.6f %.6f %s", 
                        newCmyk[0], newCmyk[1], newCmyk[2], newCmyk[3], operator);
                    
                    result.append(replacement);
                    replacementCount++;
                    
                    log.info("✅ 成功替换CMYK: ({},{},{},{}) -> ({},{},{},{}) [{}]", 
                        c, m, y, k, newCmyk[0], newCmyk[1], newCmyk[2], newCmyk[3], 
                        bestMapping.getDescription());
                } else {
                    // 没有找到匹配，保持原样
                    result.append(content, lastEnd, matcher.end());
                    // log.debug("⚠️ 未找到匹配的CMYK映射: ({},{},{},{})", c, m, y, k);
                }
                
                lastEnd = matcher.end();
                
            } catch (NumberFormatException e) {
                log.warn("⚠️ 解析CMYK值失败: {}", matcher.group(0));
                result.append(content, lastEnd, matcher.end());
                lastEnd = matcher.end();
            }
        }
        
        // 添加剩余内容
        result.append(content.substring(lastEnd));
        
        log.info("✓ CMYK值替换完成，共替换 {} 个颜色", replacementCount);
        return result.toString();
    }
    
    /**
     * 查找最佳匹配的CMYK映射
     */
    private CmykMapping findBestCmykMatch(float[] targetCmyk, List<CmykMapping> mappingList) {
        CmykMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (CmykMapping mapping : mappingList) {
            float[] sourceCmyk = mapping.getSourceCmyk();
            
            // 计算欧几里得距离
            float distance = calculateCmykDistance(targetCmyk, sourceCmyk);
            
            // log.debug("🔍 CMYK匹配检查: 目标CMYK({},{},{},{}) vs 源CMYK({},{},{},{}) 距离={} 容差={}", 
            //     targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3],
            //     sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3], 
            //     String.format("%.6f", distance), String.format("%.6f", mapping.getTolerance()));
            
            if (distance <= mapping.getTolerance() && distance < bestDistance) {
                bestMatch = mapping;
                bestDistance = distance;
                log.info("✅ 找到更好的CMYK匹配: {} 距离={}", mapping.getDescription(), String.format("%.6f", distance));
            }
        }
        
        if (bestMatch != null) {
            log.info("🎯 最终选择CMYK匹配: {} 距离={}", bestMatch.getDescription(), String.format("%.6f", bestDistance));
        }
        
        return bestMatch;
    }
    
    /**
     * 计算两个CMYK颜色之间的欧几里得距离
     */
    private float calculateCmykDistance(float[] cmyk1, float[] cmyk2) {
        float dc = cmyk1[0] - cmyk2[0];
        float dm = cmyk1[1] - cmyk2[1];
        float dy = cmyk1[2] - cmyk2[2];
        float dk = cmyk1[3] - cmyk2[3];
        return (float) Math.sqrt(dc * dc + dm * dm + dy * dy + dk * dk);
    }
    
    /**
     * 复制页面资源和属性
     */
    private void copyPageResources(PdfPage sourcePage, PdfPage targetPage) {
        try {
            PdfDictionary sourceDict = sourcePage.getPdfObject();
            PdfDictionary targetDict = targetPage.getPdfObject();
            
            // 复制页面资源 (Resources)
            PdfDictionary resources = sourceDict.getAsDictionary(PdfName.Resources);
            if (resources != null) {
                targetDict.put(PdfName.Resources, resources.copyTo(targetPage.getDocument()));
            }
            
            // 复制媒体盒 (MediaBox)
            PdfArray mediaBox = sourceDict.getAsArray(PdfName.MediaBox);
            if (mediaBox != null) {
                targetDict.put(PdfName.MediaBox, mediaBox.copyTo(targetPage.getDocument()));
            }
            
            // 复制其他重要属性
            String[] attributesToCopy = {
                "CropBox", "BleedBox", "TrimBox", "ArtBox", 
                "Rotate", "UserUnit"
            };
            
            for (String attr : attributesToCopy) {
                PdfName attrName = new PdfName(attr);
                PdfObject attrValue = sourceDict.get(attrName);
                if (attrValue != null) {
                    targetDict.put(attrName, attrValue.copyTo(targetPage.getDocument()));
                }
            }
            
        } catch (Exception e) {
            log.warn("⚠️ 复制页面资源时出错: {}", e.getMessage());
        }
    }
    
    /**
     * 统计替换次数
     */
    private int countReplacements(String original, String modified) {
        // 简单的替换计数 - 计算内容变化
        return Math.abs(original.length() - modified.length()) / 20; // 估算值
    }
    
    /**
     * 创建测试用的CMYK映射
     * 例如：将 0 0.957 0.996 0 替换为 1 1 0 0
     */
    public static CmykMapping createTestCmykMapping() {
        return new CmykMapping(
            new float[]{0.0f, 0.957f, 0.996f, 0.0f}, // 源CMYK
            new float[]{1.0f, 1.0f, 0.0f, 0.0f},     // 目标CMYK
            "测试CMYK替换",
            0.005f // 容差
        );
    }
    
    /**
     * 替换结果类
     */
    public static class ReplacementResult {
        private final boolean success;
        private final String message;
        private final int totalReplacements;
        private final int totalPages;
        
        public ReplacementResult(boolean success, String message, int totalReplacements, int totalPages) {
            this.success = success;
            this.message = message;
            this.totalReplacements = totalReplacements;
            this.totalPages = totalPages;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public int getTotalReplacements() { return totalReplacements; }
        public int getTotalPages() { return totalPages; }
        
        @Override
        public String toString() {
            return String.format("ReplacementResult{success=%s, message='%s', replacements=%d, pages=%d}", 
                success, message, totalReplacements, totalPages);
        }
    }
}