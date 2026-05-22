package com.example.pdfcmyk.service;

import com.itextpdf.kernel.colors.*;
import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.colorspace.PdfColorSpace;
import com.itextpdf.kernel.pdf.colorspace.PdfSpecialCs;
import com.itextpdf.kernel.pdf.colorspace.PdfDeviceCs;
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
 * 专色转换服务
 * 将CMYK颜色转换为Pantone专色
 */
@Service
public class SpotColorConversionService {
    
    private static final Logger log = LoggerFactory.getLogger(SpotColorConversionService.class);
    
    /**
     * 专色映射配置
     */
    public static class SpotColorMapping {
        private float[] sourceCmyk;
        private final String spotColorName;
        private final float[] spotColorCmyk;
        private final float density;
        private final float tolerance;
        private final String description;
        
        public SpotColorMapping(float[] sourceCmyk, String spotColorName, 
                              float[] spotColorCmyk, float density, float tolerance, String description) {
            this.sourceCmyk = sourceCmyk;
            this.spotColorName = spotColorName;
            this.spotColorCmyk = spotColorCmyk;
            this.density = density;
            this.tolerance = tolerance;
            this.description = description;
        }
        
        public float[] getSourceCmyk() { return sourceCmyk; }
        public String getSpotColorName() { return spotColorName; }
        public float[] getSpotColorCmyk() { return spotColorCmyk; }
        public float getDensity() { return density; }
        public float getTolerance() { return tolerance; }
        public String getDescription() { return description; }
        
        public void updateSourceCmyk(float[] newSourceCmyk) {
            this.sourceCmyk = Arrays.copyOf(newSourceCmyk, newSourceCmyk.length);
        }
        
        @Override
        public String toString() {
            return String.format("%s: CMYK(%.3f,%.3f,%.3f,%.3f) -> Spot[%s] 密度:%.2f 容差:%.3f",
                description, sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3],
                spotColorName, density, tolerance);
        }
    }
    
    /**
     * 将CMYK颜色转换为专色
     * 
     * @param inputPdfBytes 输入PDF字节数组
     * @param outputPath 输出PDF文件路径
     * @param spotColorMappings 专色映射配置
     * @return 转换结果信息
     */
    public SpotColorResult convertToSpotColors(byte[] inputPdfBytes, String outputPath, 
                                             SpotColorMapping... spotColorMappings) {
        try {
            log.info("🎨 开始CMYK到专色转换处理");
            
            // 创建专色映射表
            List<SpotColorMapping> mappingList = new ArrayList<>();
            for (SpotColorMapping mapping : spotColorMappings) {
                mappingList.add(mapping);
                log.info("📋 添加专色映射: {}", mapping);
            }
            
            // 读取源PDF
            PdfDocument sourcePdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputPdfBytes)));
            
            // 创建目标PDF
            PdfDocument targetPdf = new PdfDocument(new PdfWriter(new FileOutputStream(outputPath)));
            
            // 创建专色字典，用于存储已创建的专色
            Map<String, PdfColorSpace> spotColorSpaces = new HashMap<>();
            
            int totalReplacements = 0;
            int totalPages = sourcePdf.getNumberOfPages();
            
            // 逐页处理
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage sourcePage = sourcePdf.getPage(pageNum);
                PdfPage targetPage = targetPdf.addNewPage(PageSize.A4);
                
                // 复制页面内容并转换为专色
                int pageReplacements = processPageWithSpotColorConversion(
                    sourcePage, targetPage, mappingList, spotColorSpaces, targetPdf);
                totalReplacements += pageReplacements;
                
                log.info("✓ 第{}页完成，转换了{}个专色", pageNum, pageReplacements);
            }
            
            // 关闭PDF文档
            sourcePdf.close();
            targetPdf.close();
            
            String message = String.format("专色转换完成！总共转换了%d个颜色为专色，处理了%d页", 
                totalReplacements, totalPages);
            log.info("✅ {}", message);
            
            return new SpotColorResult(true, message, totalReplacements, totalPages, 
                spotColorSpaces.size());
            
        } catch (Exception e) {
            String error = "专色转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new SpotColorResult(false, error, 0, 0, 0);
        }
    }
    
    /**
     * 处理单页的专色转换
     */
    private int processPageWithSpotColorConversion(PdfPage sourcePage, PdfPage targetPage,
                                                 List<SpotColorMapping> mappingList,
                                                 Map<String, PdfColorSpace> spotColorSpaces,
                                                 PdfDocument targetPdf) {
        try {
            log.info("🔧 开始处理页面专色转换");
            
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
            
            // 执行专色转换
            String modifiedContent = convertCmykToSpotColorsInContent(
                contentString, mappingList, spotColorSpaces, targetPdf);
            
            // 创建新的内容流并设置到目标页面
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            // 更新页面资源以包含专色
            updatePageResourcesWithSpotColors(targetPage, spotColorSpaces);
            
            int replacements = countReplacements(contentString, modifiedContent);
            log.info("✅ 页面处理完成，转换了 {} 个专色", replacements);
            
            return replacements;
            
        } catch (Exception e) {
            log.error("❌ 处理页面专色转换失败", e);
            return 0;
        }
    }
    
    /**
     * 在内容字符串中进行专色转换
     */
    private String convertCmykToSpotColorsInContent(String content, 
                                                  List<SpotColorMapping> mappingList,
                                                  Map<String, PdfColorSpace> spotColorSpaces,
                                                  PdfDocument targetPdf) {
        String modifiedContent = content;
        int replacementCount = 0;
        
        // CMYK颜色操作符模式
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
        
        log.info("🔍 开始扫描CMYK颜色进行专色转换，映射表大小: {}", mappingList.size());
        
        while (matcher.find()) {
            try {
                // 提取CMYK值
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                // log.info("🎨 发现CMYK颜色: {},{},{},{} {}", c, m, y, k, operator);
                
                // 查找匹配的专色映射
                SpotColorMapping spotMapping = findBestSpotColorMatch(
                    new float[]{c, m, y, k}, mappingList);
                
                if (spotMapping != null) {
                    // 添加之前的内容
                    result.append(content, lastEnd, matcher.start());
                    
                    // 创建或获取专色
                    PdfColorSpace spotColorSpace = getOrCreateSpotColor(
                        spotMapping, spotColorSpaces, targetPdf);
                    
                    // 替换为专色操作符
                    String spotColorName = spotMapping.getSpotColorName();
                    // 注意: PDF专色名称可以包含空格，应使用标准Pantone格式 "PANTONE 485 C"
                    // PDF Name对象会自动处理空格编码
                    // 正确的PDF专色格式: 先设置颜色空间，再设置颜色值
                    // /SpotColorName cs density scn (填充) 或 /SpotColorName CS density SCN (描边)
                    String colorSpaceOp = operator.equals("k") ? "cs" : "CS";
                    String renderOp = operator.equals("k") ? "scn" : "SCN";
                    String replacement = String.format("/%s %s\n%.6f %s",
                        spotColorName.replace(" ", "#20"), colorSpaceOp, spotMapping.getDensity(), renderOp);
                    
                    result.append(replacement);
                    replacementCount++;
                    
                    log.info("✅ 成功转换为专色: CMYK({},{},{},{}) -> {} [{}]", 
                        c, m, y, k, spotColorName, spotMapping.getDescription());
                } else {
                    // 没有找到匹配，保持原样
                    result.append(content, lastEnd, matcher.end());
                    // log.debug("⚠️ 未找到匹配的专色映射: CMYK({},{},{},{})", c, m, y, k);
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
        
        log.info("✓ 专色转换完成，共转换 {} 个颜色", replacementCount);
        return result.toString();
    }
    
    /**
     * 查找最佳匹配的专色映射
     */
    private SpotColorMapping findBestSpotColorMatch(float[] targetCmyk, 
                                                  List<SpotColorMapping> mappingList) {
        SpotColorMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (SpotColorMapping mapping : mappingList) {
            float[] sourceCmyk = mapping.getSourceCmyk();
            
            // 计算欧几里得距离
            float distance = calculateCmykDistance(targetCmyk, sourceCmyk);
            
            // log.debug("🔍 专色匹配检查: 目标CMYK({},{},{},{}) vs 源CMYK({},{},{},{}) 距离={} 容差={}", 
            //     targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3],
            //     sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3], 
            //     String.format("%.6f", distance), String.format("%.6f", mapping.getTolerance()));
            
            if (distance <= mapping.getTolerance() && distance < bestDistance) {
                bestMatch = mapping;
                bestDistance = distance;
                log.info("✅ 找到更好的专色匹配: {} 距离={}", mapping.getDescription(), String.format("%.6f", distance));
            }
        }
        
        if (bestMatch != null) {
            log.info("🎯 最终选择专色匹配: {} 距离={}", bestMatch.getDescription(), String.format("%.6f", bestDistance));
        }
        
        return bestMatch;
    }
    
    /**
     * 获取或创建专色颜色空间
     */
    private PdfColorSpace getOrCreateSpotColor(SpotColorMapping mapping,
                                             Map<String, PdfColorSpace> spotColorSpaces,
                                             PdfDocument targetPdf) {
        String spotColorName = mapping.getSpotColorName();
        
        if (spotColorSpaces.containsKey(spotColorName)) {
            return spotColorSpaces.get(spotColorName);
        }
        
        try {
            // 创建专色颜色空间
            float[] cmyk = mapping.getSpotColorCmyk();
            
            // 创建简化的分离颜色空间数组，直接使用CMYK值
            PdfArray separationArray = new PdfArray();
            separationArray.add(PdfName.Separation);
            separationArray.add(new PdfName(spotColorName));
            separationArray.add(PdfName.DeviceCMYK);
            
            // 创建简单的恒等函数 - 直接映射到CMYK
            PdfDictionary functionDict = new PdfDictionary();
            functionDict.put(PdfName.FunctionType, new PdfNumber(2));
            functionDict.put(PdfName.Domain, new PdfArray(new float[]{0.0f, 1.0f}));
            functionDict.put(PdfName.Range, new PdfArray(new float[]{0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f}));
            functionDict.put(PdfName.C0, new PdfArray(new float[]{0.0f, 0.0f, 0.0f, 0.0f}));
            functionDict.put(PdfName.C1, new PdfArray(cmyk));
            functionDict.put(PdfName.N, new PdfNumber(1.0f));
            
            separationArray.add(functionDict);
            
            // 使用原始数组创建专色颜色空间
            PdfColorSpace spotColorSpace = PdfColorSpace.makeColorSpace(separationArray);
            
            spotColorSpaces.put(spotColorName, spotColorSpace);
            
            log.info("✅ 创建专色颜色空间: {} -> CMYK({},{},{},{})", 
                spotColorName, cmyk[0], cmyk[1], cmyk[2], cmyk[3]);
            
            return spotColorSpace;
            
        } catch (Exception e) {
            log.error("❌ 创建专色颜色空间失败: {}", e.getMessage(), e);
            return null;
        }
    }
    
    /**
     * 更新页面资源以包含专色
     */
    private void updatePageResourcesWithSpotColors(PdfPage targetPage,
                                                 Map<String, PdfColorSpace> spotColorSpaces) {
        try {
            PdfDictionary pageDict = targetPage.getPdfObject();
            PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);
            
            if (resources == null) {
                resources = new PdfDictionary();
                pageDict.put(PdfName.Resources, resources);
            }
            
            PdfDictionary colorSpaceDict = resources.getAsDictionary(PdfName.ColorSpace);
            if (colorSpaceDict == null) {
                colorSpaceDict = new PdfDictionary();
                resources.put(PdfName.ColorSpace, colorSpaceDict);
            }
            
            // 添加所有专色到颜色空间字典
            for (Map.Entry<String, PdfColorSpace> entry : spotColorSpaces.entrySet()) {
                colorSpaceDict.put(new PdfName(entry.getKey()), entry.getValue().getPdfObject());
                log.debug("📋 添加专色到页面资源: {}", entry.getKey());
            }
            
        } catch (Exception e) {
            log.warn("⚠️ 更新页面资源失败: {}", e.getMessage());
        }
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
            
            // 完整复制页面资源 (Resources) - 这是关键!
            PdfDictionary sourceResources = sourceDict.getAsDictionary(PdfName.Resources);
            if (sourceResources != null) {
                PdfObject copiedObj = sourceResources.copyTo(targetPage.getDocument());
                if (copiedObj instanceof PdfDictionary) {
                    targetDict.put(PdfName.Resources, (PdfDictionary) copiedObj);
                    log.info("✓ 已完整复制页面资源");
                }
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
        // 计算专色操作符的数量差异
        int originalScn = countOccurrences(original, "scn") + countOccurrences(original, "SCN");
        int modifiedScn = countOccurrences(modified, "scn") + countOccurrences(modified, "SCN");
        return Math.max(0, modifiedScn - originalScn);
    }
    
    private int countOccurrences(String text, String pattern) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(pattern, index)) != -1) {
            count++;
            index += pattern.length();
        }
        return count;
    }
    
    /**
     * 创建测试用的专色映射
     * 将CMYK(0.357, 0, 0.976, 0)转换为Pantone 485C专色
     */
    public static SpotColorMapping createTestPantoneMapping() {
        return new SpotColorMapping(
            new float[]{0.357f, 0.0f, 0.976f, 0.0f}, // 源CMYK
            "PANTONE 485 C", // 专色名称 - 必须使用标准格式(带空格)
            new float[]{0.357f, 0.0f, 0.976f, 0.0f}, // 专色CMYK值
            1.0f, // 密度
            0.01f, // 容差
            "测试Pantone 485 C专色"
        );
    }
    
    /**
     * 专色转换结果类
     */
    public static class SpotColorResult {
        private final boolean success;
        private final String message;
        private final int totalReplacements;
        private final int totalPages;
        private final int spotColorsCreated;
        
        public SpotColorResult(boolean success, String message, int totalReplacements, 
                             int totalPages, int spotColorsCreated) {
            this.success = success;
            this.message = message;
            this.totalReplacements = totalReplacements;
            this.totalPages = totalPages;
            this.spotColorsCreated = spotColorsCreated;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public int getTotalReplacements() { return totalReplacements; }
        public int getTotalPages() { return totalPages; }
        public int getSpotColorsCreated() { return spotColorsCreated; }
        
        @Override
        public String toString() {
            return String.format("SpotColorResult{success=%s, message='%s', replacements=%d, pages=%d, spotColors=%d}", 
                success, message, totalReplacements, totalPages, spotColorsCreated);
        }
    }
}