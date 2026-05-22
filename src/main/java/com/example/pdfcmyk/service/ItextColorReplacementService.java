package com.example.pdfcmyk.service;

import com.example.pdfcmyk.config.PdfProcessingConfig;
import com.itextpdf.kernel.colors.*;
import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import com.itextpdf.kernel.pdf.colorspace.PdfColorSpace;
import com.itextpdf.kernel.pdf.colorspace.PdfDeviceCs;
import com.itextpdf.kernel.geom.PageSize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;





@Service
public class ItextColorReplacementService {
    
    private static final Logger log = LoggerFactory.getLogger(ItextColorReplacementService.class);
    private static final Path BASE_TEMP_DIR = initBaseTempDir();
    
    @Autowired
    private GhostscriptCmykService ghostscriptCmykService;
    
    @Autowired
    private CmykValueReplacementService cmykValueReplacementService;
    
    @Autowired
    private SpotColorConversionService spotColorConversionService;
    
    @Autowired
    private OverprintService overprintService;
    
    @Autowired
    private SimpleOverprintService simpleOverprintService;
    
    @Autowired
    private SpotColorOverprintService spotColorOverprintService;

    @Autowired
    private com.example.pdfcmyk.service.shading.PreConvertShadingService preConvertShadingService;

    @Autowired
    private com.example.pdfcmyk.service.shading.PreConvertSMaskService preConvertSMaskService;

    @Autowired
    private com.example.pdfcmyk.service.shading.PostProcessSMaskService postProcessSMaskService;

    @Autowired
    private IccProfileManager iccProfileManager;

    @Autowired
    private PdfOutputIntentService pdfOutputIntentService;

    


    public static class ColorMapping {
        private final float[] sourceRgb;
        private final float[] targetCmyk;
        private final String description;
        
        public ColorMapping(float[] sourceRgb, float[] targetCmyk, String description) {
            this.sourceRgb = sourceRgb;
            this.targetCmyk = targetCmyk;
            this.description = description;
        }
        
        public float[] getSourceRgb() { return sourceRgb; }
        public float[] getTargetCmyk() { return targetCmyk; }
        public String getDescription() { return description; }
        
        @Override
        public String toString() {
            return String.format("%s: RGB(%.1f,%.1f,%.1f) -> CMYK(%.1f,%.1f,%.1f,%.1f)",
                description, sourceRgb[0]*255, sourceRgb[1]*255, sourceRgb[2]*255,
                targetCmyk[0]*100, targetCmyk[1]*100, targetCmyk[2]*100, targetCmyk[3]*100);
        }
    }

    public static class ShadingInputScanResult {
        public int totalShadings;
        public int directShadings;
        public int patternShadings;
        public int shadingType2;
        public int shadingType3;
        public int functionType0;
        public int functionType2;
        public int functionType3;
        public int functionType4;

        public boolean hasType4() {
            return functionType4 > 0;
        }

        @Override
        public String toString() {
            return String.format(
                "ShadingInputScanResult{total=%d,direct=%d,pattern=%d,shadingType2=%d,shadingType3=%d,functionType0=%d,functionType2=%d,functionType3=%d,functionType4=%d}",
                totalShadings, directShadings, patternShadings, shadingType2, shadingType3,
                functionType0, functionType2, functionType3, functionType4
            );
        }
    }
    
    







    public String replaceRgbToCmyk(byte[] inputPdfBytes, String outputPath, ColorMapping... colorMappings) {
        try {
            log.info("🎨 开始RGB到CMYK颜色替换处理");
            
            
            Map<String, ColorMapping> mappingTable = new HashMap<>();
            for (ColorMapping mapping : colorMappings) {
                String rgbKey = rgbToKey(mapping.getSourceRgb());
                mappingTable.put(rgbKey, mapping);
                log.info("📋 添加颜色映射: {}", mapping);
            }
            
            
            PdfDocument sourcePdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputPdfBytes)));
            
            
            PdfDocument targetPdf = new PdfDocument(new PdfWriter(new FileOutputStream(outputPath)));
            
            int totalReplacements = 0;
            int totalPages = sourcePdf.getNumberOfPages();
            
            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage sourcePage = sourcePdf.getPage(pageNum);
                PdfPage targetPage = targetPdf.addNewPage(PageSize.A4);
                
                
                int pageReplacements = processPageWithColorReplacement(sourcePage, targetPage, mappingTable);
                totalReplacements += pageReplacements;
                
                log.info("✓ 第{}页完成，替换了{}个颜色", pageNum, pageReplacements);
            }
            
            
            sourcePdf.close();
            targetPdf.close();
            
            String result = String.format("颜色替换完成！总共替换了%d个颜色，处理了%d页", totalReplacements, totalPages);
            log.info("✅ {}", result);
            
            return result;
            
        } catch (Exception e) {
            String error = "RGB到CMYK颜色替换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return error;
        }
    }
    
    



    private int processPageWithColorReplacement(PdfPage sourcePage, PdfPage targetPage, Map<String, ColorMapping> mappingTable) {
        try {
            log.info("🔧 开始处理页面颜色替换");
            
            
            copyPageResources(sourcePage, targetPage);
            
            
            PdfDictionary pageDict = sourcePage.getPdfObject();
            PdfStream contentStream = pageDict.getAsStream(PdfName.Contents);
            
            if (contentStream == null) {
                log.warn("⚠️ 页面没有内容流");
                return 0;
            }
            
            
            byte[] contentBytes = contentStream.getBytes();
            String contentString = new String(contentBytes);
            
            log.info("📄 原始内容长度: {} 字节", contentBytes.length);
            
            
            String modifiedContent = replaceRgbColorsInContent(contentString, mappingTable);
            
            
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            int replacements = countReplacements(contentString, modifiedContent);
            log.info("✅ 页面处理完成，替换了 {} 个颜色", replacements);
            
            return replacements;
            
        } catch (Exception e) {
            log.error("❌ 处理页面颜色替换失败", e);
            return 0;
        }
    }
    
    



    private void copyPageResources(PdfPage sourcePage, PdfPage targetPage) {
        try {
            PdfDictionary sourceDict = sourcePage.getPdfObject();
            PdfDictionary targetDict = targetPage.getPdfObject();
            
            
            PdfDictionary resources = sourceDict.getAsDictionary(PdfName.Resources);
            if (resources != null) {
                targetDict.put(PdfName.Resources, resources.copyTo(targetPage.getDocument()));
                log.info("✓ 已复制页面资源");
            }
            
            
            PdfArray mediaBox = sourceDict.getAsArray(PdfName.MediaBox);
            if (mediaBox != null) {
                targetDict.put(PdfName.MediaBox, mediaBox.copyTo(targetPage.getDocument()));
            }
            
            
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
            
            log.info("✓ 页面属性复制完成");
            
        } catch (Exception e) {
            log.warn("⚠️ 复制页面资源时出错: {}", e.getMessage());
        }
    }
    
    



    private String replaceRgbColorsInContent(String content, Map<String, ColorMapping> mappingTable) {
        String modifiedContent = content;
        int replacementCount = 0;
        
        
        
        java.util.regex.Pattern rgbPattern = java.util.regex.Pattern.compile(
            "([0-9]*\\.?[0-9]+)\\s+([0-9]*\\.?[0-9]+)\\s+([0-9]*\\.?[0-9]+)\\s+(rg|RG|scn|SCN)"
        );
        
        java.util.regex.Matcher matcher = rgbPattern.matcher(content);
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;
        
        log.info("🔍 开始扫描RGB颜色操作符，映射表大小: {}", mappingTable.size());
        log.info("📋 内容预览: {}", content.length() > 200 ? content.substring(0, 200) + "..." : content);
        
        while (matcher.find()) {
            try {
                
                float r = Float.parseFloat(matcher.group(1));
                float g = Float.parseFloat(matcher.group(2));
                float b = Float.parseFloat(matcher.group(3));
                String operator = matcher.group(4);
                
                log.info("🎨 发现RGB颜色: {},{},{} {}", r, g, b, operator);
                
                
                ColorMapping bestMapping = findBestColorMatch(new float[]{r, g, b}, mappingTable);
                
                if (bestMapping != null) {
                    
                    result.append(content, lastEnd, matcher.start());
                    
                    
                    float[] cmyk = bestMapping.getTargetCmyk();
                    String cmykOperator;
                    
                    
                    switch (operator.toLowerCase()) {
                        case "rg":   
                            cmykOperator = "k";
                            break;
                        case "RG":   
                            cmykOperator = "K";
                            break;
                        case "scn":  
                            cmykOperator = "k";
                            break;
                        case "SCN":  
                            cmykOperator = "K";
                            break;
                        default:
                            cmykOperator = "k"; 
                            log.warn("⚠️ 未知的颜色操作符: {}, 使用默认填充操作符 k", operator);
                    }
                    
                    String replacement = String.format("%.3f %.3f %.3f %.3f %s", 
                        cmyk[0], cmyk[1], cmyk[2], cmyk[3], cmykOperator);
                    
                    result.append(replacement);
                    replacementCount++;
                    
                    log.info("✅ 成功替换颜色: RGB({},{},{}) -> CMYK({},{},{},{}) [{}]", 
                        r, g, b, cmyk[0], cmyk[1], cmyk[2], cmyk[3], bestMapping.getDescription());
                } else {
                    
                    result.append(content, lastEnd, matcher.end());
                    
                }
                
                lastEnd = matcher.end();
                
            } catch (NumberFormatException e) {
                log.warn("⚠️ 解析RGB值失败: {}", matcher.group(0));
                result.append(content, lastEnd, matcher.end());
                lastEnd = matcher.end();
            }
        }
        
        
        result.append(content.substring(lastEnd));
        
        log.info("✓ 内容替换完成，共替换 {} 个颜色", replacementCount);
        return result.toString();
    }
    
    



    private ColorMapping findBestColorMatch(float[] targetRgb, Map<String, ColorMapping> mappingTable) {
        final float TOLERANCE = 0.02f; 
        ColorMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (ColorMapping mapping : mappingTable.values()) {
            float[] sourceRgb = mapping.getSourceRgb();
            
            
            float distance = calculateColorDistance(targetRgb, sourceRgb);
            
            log.info("🔍 颜色匹配检查: 目标RGB({},{},{}) vs 源RGB({},{},{}) 距离={:.4f}", 
                targetRgb[0], targetRgb[1], targetRgb[2],
                sourceRgb[0], sourceRgb[1], sourceRgb[2], distance);
            
            if (distance <= TOLERANCE && distance < bestDistance) {
                bestMatch = mapping;
                bestDistance = distance;
                log.info("✅ 找到更好的匹配: {} 距离={:.4f}", mapping.getDescription(), distance);
            }
        }
        
        if (bestMatch != null) {
            log.info("🎯 最终选择匹配: {} 距离={:.4f}", bestMatch.getDescription(), bestDistance);
        } else {
            log.info("❌ 未找到在容差范围内的匹配");
        }
        
        return bestMatch;
    }
    
    


    private float calculateColorDistance(float[] rgb1, float[] rgb2) {
        float dr = rgb1[0] - rgb2[0];
        float dg = rgb1[1] - rgb2[1];
        float db = rgb1[2] - rgb2[2];
        return (float) Math.sqrt(dr * dr + dg * dg + db * db);
    }
    
    


    private String rgbToKey(float[] rgb) {
        return String.format("%.3f,%.3f,%.3f", rgb[0], rgb[1], rgb[2]);
    }
    
    


    private int countReplacements(String original, String modified) {
        
        return Math.abs(original.length() - modified.length()) / 10; 
    }
    
    



    public static ColorMapping createTestRedMapping() {
        return new ColorMapping(
            new float[]{1.0f, 0.0f, 0.0f}, 
            new float[]{0.20f, 1.0f, 0.0f, 0.0f}, 
            "测试红色"
        );
    }
    
    


    public static ColorMapping createTestRedMapping2() {
        return new ColorMapping(
            new float[]{1.0f, 0.0f, 0.0f}, 
            new float[]{0.01f, 0.01f, 0.0f, 0.0f}, 
            "测试红色2"
        );
    }
    
    











    public EnhancedConversionResult enhancedRgbToCmykConversion(
            byte[] inputPdfBytes, String outputPath, 
            float[] sourceCmyk, float[] targetCmyk, 
            float tolerance) {
        
        try {
            log.info("🚀 开始增强的两阶段RGB到CMYK转换");
            log.info("📋 源CMYK: [{},{},{},{}] -> 目标CMYK: [{},{},{},{}]", 
                sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3],
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            
            
            log.info("🔄 阶段1: 使用Ghostscript转换为CMYK颜色空间");
            
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            String tempInputPath = "./temp_input_" + requestId + ".pdf";
            String tempCmykPath = "./temp_cmyk_" + requestId + ".pdf";
            
            try {
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                GhostscriptCmykService.ConversionResult gsResult = 
                    ghostscriptCmykService.convertToCmyk(tempInputPath, tempCmykPath, null);
                
                if (!gsResult.isSuccess()) {
                    return new EnhancedConversionResult(false, 
                        "阶段1失败: " + gsResult.getMessage(), null, null);
                }
                
                log.info("✅ 阶段1完成: {}", gsResult.getMessage());
                
                
                log.info("🔄 阶段2: 精确替换CMYK值");
                
                
                byte[] cmykPdfBytes = Files.readAllBytes(Paths.get(tempCmykPath));
                
                
                CmykValueReplacementService.CmykMapping cmykMapping = 
                    new CmykValueReplacementService.CmykMapping(
                        sourceCmyk, targetCmyk, 
                        String.format("CMYK转换: [%.3f,%.3f,%.3f,%.3f] -> [%.3f,%.3f,%.3f,%.3f]",
                            sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3],
                            targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]),
                        tolerance);
                
                
                CmykValueReplacementService.ReplacementResult replaceResult = 
                    cmykValueReplacementService.replaceCmykValues(cmykPdfBytes, outputPath, cmykMapping);
                
                if (!replaceResult.isSuccess()) {
                    return new EnhancedConversionResult(false, 
                        "阶段2失败: " + replaceResult.getMessage(), gsResult, null);
                }
                
                log.info("✅ 阶段2完成: {}", replaceResult.getMessage());
                
                
                String finalMessage = String.format(
                    "两阶段转换成功！阶段1: %s | 阶段2: 替换了%d个CMYK值",
                    gsResult.getMessage(), replaceResult.getTotalReplacements());
                
                log.info("🎉 {}", finalMessage);
                
                return new EnhancedConversionResult(true, finalMessage, gsResult, replaceResult);
                
            } finally {
                
                try {
                    Files.deleteIfExists(Paths.get(tempInputPath));
                    Files.deleteIfExists(Paths.get(tempCmykPath));
                    log.debug("🧹 清理临时文件完成");
                } catch (Exception e) {
                    log.warn("⚠️ 清理临时文件失败: {}", e.getMessage());
                }
            }
            
        } catch (Exception e) {
            String error = "增强的RGB到CMYK转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new EnhancedConversionResult(false, error, null, null);
        }
    }
    
    


    public static class EnhancedConversionResult {
        private final boolean success;
        private final String message;
        private final GhostscriptCmykService.ConversionResult ghostscriptResult;
        private final CmykValueReplacementService.ReplacementResult replacementResult;
        
        public EnhancedConversionResult(boolean success, String message, 
                                      GhostscriptCmykService.ConversionResult ghostscriptResult,
                                      CmykValueReplacementService.ReplacementResult replacementResult) {
            this.success = success;
            this.message = message;
            this.ghostscriptResult = ghostscriptResult;
            this.replacementResult = replacementResult;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public GhostscriptCmykService.ConversionResult getGhostscriptResult() { return ghostscriptResult; }
        public CmykValueReplacementService.ReplacementResult getReplacementResult() { return replacementResult; }
        
        @Override
        public String toString() {
            return String.format("EnhancedConversionResult{success=%s, message='%s'}", success, message);
        }
    }
    
    











    public UltimateConversionResult ultimateRgbToCmykToSpotConversion(
            byte[] inputPdfBytes, String outputPath,
            CmykValueReplacementService.CmykMapping cmykReplacementMapping,
            SpotColorConversionService.SpotColorMapping spotColorMapping) {
        
        try {
            log.info("🚀 开始终极三阶段RGB到CMYK到专色转换");
            log.info("📋 CMYK替换: CMYK({},{},{},{}) -> CMYK({},{},{},{})",
                cmykReplacementMapping.getSourceCmyk()[0], cmykReplacementMapping.getSourceCmyk()[1],
                cmykReplacementMapping.getSourceCmyk()[2], cmykReplacementMapping.getSourceCmyk()[3],
                cmykReplacementMapping.getTargetCmyk()[0], cmykReplacementMapping.getTargetCmyk()[1],
                cmykReplacementMapping.getTargetCmyk()[2], cmykReplacementMapping.getTargetCmyk()[3]);
            log.info("📋 专色转换: CMYK({},{},{},{}) -> 专色[{}]",
                spotColorMapping.getSourceCmyk()[0], spotColorMapping.getSourceCmyk()[1],
                spotColorMapping.getSourceCmyk()[2], spotColorMapping.getSourceCmyk()[3],
                spotColorMapping.getSpotColorName());
            
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            String tempInputPath = "./temp_input_" + requestId + ".pdf";
            String tempCmykPath = "./temp_cmyk_" + requestId + ".pdf";
            String tempReplacedPath = "./temp_replaced_" + requestId + ".pdf";
            
            try {
                
                log.info("🔄 阶段1: 使用Ghostscript转换为CMYK颜色空间");
                
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                GhostscriptCmykService.ConversionResult gsResult = 
                    ghostscriptCmykService.convertToCmyk(tempInputPath, tempCmykPath, null);
                
                if (!gsResult.isSuccess()) {
                    return new UltimateConversionResult(false, 
                        "阶段1失败: " + gsResult.getMessage(), null, null, null);
                }
                
                log.info("✅ 阶段1完成: {}", gsResult.getMessage());
                
                
                log.info("🔄 阶段2: 精确替换CMYK值");
                
                
                byte[] cmykPdfBytes = Files.readAllBytes(Paths.get(tempCmykPath));
                
                
                CmykValueReplacementService.ReplacementResult replaceResult = 
                    cmykValueReplacementService.replaceCmykValues(
                        cmykPdfBytes, tempReplacedPath, cmykReplacementMapping);
                
                if (!replaceResult.isSuccess()) {
                    return new UltimateConversionResult(false, 
                        "阶段2失败: " + replaceResult.getMessage(), gsResult, null, null);
                }
                
                log.info("✅ 阶段2完成: {}", replaceResult.getMessage());
                
                
                log.info("🔄 阶段3: 转换CMYK为Pantone专色");
                
                
                byte[] replacedPdfBytes = Files.readAllBytes(Paths.get(tempReplacedPath));
                
                
                SpotColorConversionService.SpotColorResult spotResult = 
                    spotColorConversionService.convertToSpotColors(
                        replacedPdfBytes, outputPath, spotColorMapping);
                
                if (!spotResult.isSuccess()) {
                    return new UltimateConversionResult(false, 
                        "阶段3失败: " + spotResult.getMessage(), gsResult, replaceResult, null);
                }
                
                log.info("✅ 阶段3完成: {}", spotResult.getMessage());
                
                
                String finalMessage = String.format(
                    "三阶段转换成功！阶段1: %s | 阶段2: 替换了%d个CMYK值 | 阶段3: 创建了%d个专色",
                    gsResult.getMessage(), replaceResult.getTotalReplacements(), 
                    spotResult.getSpotColorsCreated());
                
                log.info("🎉 {}", finalMessage);
                
                return new UltimateConversionResult(true, finalMessage, gsResult, replaceResult, spotResult);
                
            } finally {
                
                try {
                    Files.deleteIfExists(Paths.get(tempInputPath));
                    Files.deleteIfExists(Paths.get(tempCmykPath));
                    Files.deleteIfExists(Paths.get(tempReplacedPath));
                    log.debug("🧹 清理临时文件完成");
                } catch (Exception e) {
                    log.warn("⚠️ 清理临时文件失败: {}", e.getMessage());
                }
            }
            
        } catch (Exception e) {
            String error = "终极三阶段转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new UltimateConversionResult(false, error, null, null, null);
        }
    }
    
    


    public static class UltimateConversionResult {
        private final boolean success;
        private final String message;
        private final GhostscriptCmykService.ConversionResult ghostscriptResult;
        private final CmykValueReplacementService.ReplacementResult replacementResult;
        private final SpotColorConversionService.SpotColorResult spotColorResult;
        
        public UltimateConversionResult(boolean success, String message,
                                      GhostscriptCmykService.ConversionResult ghostscriptResult,
                                      CmykValueReplacementService.ReplacementResult replacementResult,
                                      SpotColorConversionService.SpotColorResult spotColorResult) {
            this.success = success;
            this.message = message;
            this.ghostscriptResult = ghostscriptResult;
            this.replacementResult = replacementResult;
            this.spotColorResult = spotColorResult;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public GhostscriptCmykService.ConversionResult getGhostscriptResult() { return ghostscriptResult; }
        public CmykValueReplacementService.ReplacementResult getReplacementResult() { return replacementResult; }
        public SpotColorConversionService.SpotColorResult getSpotColorResult() { return spotColorResult; }
        
        @Override
        public String toString() {
            return String.format("UltimateConversionResult{success=%s, message='%s'}", success, message);
        }
    }
    
    














    public EnhancedUltimateConversionResult enhancedUltimateRgbToCmykToSpotToOverprintWithConfig(
            byte[] inputPdfBytes, String outputPath,
            CmykValueReplacementService.CmykMapping cmykReplacementMapping,
            SpotColorConversionService.SpotColorMapping spotColorMapping,
            OverprintService.OverprintMapping overprintMapping,
            PdfProcessingConfig config) {
        
        try {
            log.info("🚀 开始增强版四阶段转换（支持配置）");
            log.info("📋 CMYK替换: CMYK({},{},{},{}) -> CMYK({},{},{},{})",
                cmykReplacementMapping.getSourceCmyk()[0], cmykReplacementMapping.getSourceCmyk()[1],
                cmykReplacementMapping.getSourceCmyk()[2], cmykReplacementMapping.getSourceCmyk()[3],
                cmykReplacementMapping.getTargetCmyk()[0], cmykReplacementMapping.getTargetCmyk()[1],
                cmykReplacementMapping.getTargetCmyk()[2], cmykReplacementMapping.getTargetCmyk()[3]);
            
            log.info("📋 处理配置: {}", config);
            
            if (spotColorMapping != null) {
                log.info("📋 专色转换: CMYK({},{},{},{}) -> {} 密度: {}",
                    spotColorMapping.getSourceCmyk()[0], spotColorMapping.getSourceCmyk()[1],
                    spotColorMapping.getSourceCmyk()[2], spotColorMapping.getSourceCmyk()[3],
                    spotColorMapping.getSpotColorName(), spotColorMapping.getDensity());
            }
            
            if (overprintMapping != null) {
                log.info("📋 叠印处理: CMYK({},{},{},{}) 填充叠印:{} 描边叠印:{}",
                    overprintMapping.getTargetCmyk()[0], overprintMapping.getTargetCmyk()[1],
                    overprintMapping.getTargetCmyk()[2], overprintMapping.getTargetCmyk()[3],
                    overprintMapping.isOverprintFill(), overprintMapping.isOverprintStroke());
            }
            
            
            if (!config.isValid()) {
                return new EnhancedUltimateConversionResult(false, "无效的PDF处理配置", null, null, null, null);
            }
            
            
            log.info("🔄 阶段1: 使用Ghostscript转换为{}颜色空间", config.getColorConversion().getDisplayName());
            
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            String tempInputPath = "./temp_config_input_" + requestId + ".pdf";
            String tempConvertedPath = "./temp_config_converted_" + requestId + ".pdf";
            String tempReplacedPath = "./temp_config_replaced_" + requestId + ".pdf";
            String tempSpotPath = "./temp_config_spot_" + requestId + ".pdf";
            
            try {
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                GhostscriptCmykService.ConversionResult gsResult = 
                    ghostscriptCmykService.convertWithConfig(tempInputPath, tempConvertedPath, config);
                
                if (!gsResult.isSuccess()) {
                    return new EnhancedUltimateConversionResult(false, 
                        "阶段1失败: " + gsResult.getMessage(), gsResult, null, null, null);
                }
                
                log.info("✅ 阶段1完成: {}", gsResult.getMessage());
                
                
                byte[] stage2Bytes;
                CmykValueReplacementService.ReplacementResult replaceResult = null;
                
                if (config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
                    log.info("🔄 阶段2: 精确替换CMYK值");
                    
                    byte[] convertedPdfBytes = Files.readAllBytes(Paths.get(tempConvertedPath));
                    
                    replaceResult = cmykValueReplacementService.replaceCmykValues(
                        convertedPdfBytes, tempReplacedPath, cmykReplacementMapping);
                    
                    if (!replaceResult.isSuccess()) {
                        return new EnhancedUltimateConversionResult(false, 
                            "阶段2失败: " + replaceResult.getMessage(), gsResult, replaceResult, null, null);
                    }
                    
                    log.info("✅ 阶段2完成: {}", replaceResult.getMessage());
                    stage2Bytes = Files.readAllBytes(Paths.get(tempReplacedPath));
                } else {
                    log.info("⏭️ 阶段2跳过: 非CMYK颜色模式不支持CMYK值替换");
                    stage2Bytes = Files.readAllBytes(Paths.get(tempConvertedPath));
                    
                    replaceResult = new CmykValueReplacementService.ReplacementResult(true, 
                        "跳过CMYK替换（非CMYK模式）", 0, 0);
                }
                
                
                byte[] stage3Bytes = stage2Bytes;
                SpotColorConversionService.SpotColorResult spotResult = null;
                
                if (spotColorMapping != null && config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
                    log.info("🔄 阶段3: 转换CMYK为Pantone专色");
                    
                    spotResult = spotColorConversionService.convertToSpotColors(
                        stage2Bytes, tempSpotPath, spotColorMapping);
                    
                    if (!spotResult.isSuccess()) {
                        return new EnhancedUltimateConversionResult(false, 
                            "阶段3失败: " + spotResult.getMessage(), gsResult, replaceResult, spotResult, null);
                    }
                    
                    log.info("✅ 阶段3完成: {}", spotResult.getMessage());
                    stage3Bytes = Files.readAllBytes(Paths.get(tempSpotPath));
                } else {
                    log.info("⏭️ 阶段3跳过: 未启用专色转换或非CMYK模式");
                    spotResult = new SpotColorConversionService.SpotColorResult(true, 
                        "跳过专色转换", 0, 0, 0);
                }
                
                
                OverprintService.OverprintResult overprintResult = null;
                
                if (overprintMapping != null && config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
                    log.info("🔄 阶段4: 使用SimpleOverprintService方法2添加叠印处理");
                    
                    try {
                        
                        String tempStage3Path = "./temp_stage3_" + requestId + ".pdf";
                        Files.write(Paths.get(tempStage3Path), stage3Bytes);
                        
                        
                        float[] targetCmyk = overprintMapping.getTargetCmyk();
                        boolean success = simpleOverprintService.processSimpleOverprint(
                            tempStage3Path, outputPath, targetCmyk);
                        
                        if (!success) {
                            return new EnhancedUltimateConversionResult(false, 
                                "阶段4失败: SimpleOverprintService叠印处理失败", 
                                gsResult, replaceResult, spotResult, 
                                new OverprintService.OverprintResult(false, "叠印处理失败", 0, 0));
                        }
                        
                        
                        overprintResult = new OverprintService.OverprintResult(true, 
                            "使用SimpleOverprintService方法2成功添加叠印", 1, 1);
                        
                        log.info("✅ 阶段4完成: 使用SimpleOverprintService方法2成功添加叠印");
                        
                        
                        try {
                            Files.deleteIfExists(Paths.get(tempStage3Path));
                        } catch (Exception e) {
                            log.warn("清理临时文件失败: {}", e.getMessage());
                        }
                        
                    } catch (Exception e) {
                        log.error("❌ 阶段4 SimpleOverprintService处理失败: {}", e.getMessage(), e);
                        return new EnhancedUltimateConversionResult(false, 
                            "阶段4失败: " + e.getMessage(), gsResult, replaceResult, spotResult, 
                            new OverprintService.OverprintResult(false, "叠印处理异常: " + e.getMessage(), 0, 0));
                    }
                } else {
                    log.info("⏭️ 阶段4跳过: 未启用叠印处理或非CMYK模式");
                    
                    Files.write(Paths.get(outputPath), stage3Bytes);
                    overprintResult = new OverprintService.OverprintResult(true, 
                        "跳过叠印处理", 0, 0);
                }
                
                
                String finalMessage = String.format(
                    "增强配置四阶段转换成功！阶段1: %s | 阶段2: 替换了%d个CMYK值 | 阶段3: 创建了%d个专色 | 阶段4: 添加了%d个叠印",
                    gsResult.getMessage(), 
                    replaceResult != null ? replaceResult.getTotalReplacements() : 0,
                    spotResult != null ? spotResult.getSpotColorsCreated() : 0,
                    overprintResult != null ? overprintResult.getTotalOverprints() : 0);
                
                log.info("🎉 {}", finalMessage);
                
                return new EnhancedUltimateConversionResult(true, finalMessage, 
                    gsResult, replaceResult, spotResult, overprintResult);
                
            } finally {
                
                cleanupTempFiles(tempInputPath, tempConvertedPath, tempReplacedPath, tempSpotPath);
            }
            
        } catch (Exception e) {
            String error = "增强配置四阶段转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new EnhancedUltimateConversionResult(false, error, null, null, null, null);
        }
    }

    













    public EnhancedUltimateConversionResult enhancedUltimateRgbToCmykToSpotToOverprint(
            byte[] inputPdfBytes, String outputPath,
            CmykValueReplacementService.CmykMapping cmykReplacementMapping,
            SpotColorConversionService.SpotColorMapping spotColorMapping,
            OverprintService.OverprintMapping overprintMapping) {
        
        try {
            log.info("🚀 开始增强版四阶段RGB到CMYK到专色到叠印转换");
            log.info("📋 CMYK替换: CMYK({},{},{},{}) -> CMYK({},{},{},{})",
                cmykReplacementMapping.getSourceCmyk()[0], cmykReplacementMapping.getSourceCmyk()[1],
                cmykReplacementMapping.getSourceCmyk()[2], cmykReplacementMapping.getSourceCmyk()[3],
                cmykReplacementMapping.getTargetCmyk()[0], cmykReplacementMapping.getTargetCmyk()[1],
                cmykReplacementMapping.getTargetCmyk()[2], cmykReplacementMapping.getTargetCmyk()[3]);
            
            if (spotColorMapping != null) {
                log.info("📋 专色转换: CMYK({},{},{},{}) -> 专色[{}]",
                    spotColorMapping.getSourceCmyk()[0], spotColorMapping.getSourceCmyk()[1],
                    spotColorMapping.getSourceCmyk()[2], spotColorMapping.getSourceCmyk()[3],
                    spotColorMapping.getSpotColorName());
            }
            
            if (overprintMapping != null) {
                log.info("📋 叠印处理: CMYK({},{},{},{}) 填充叠印:{} 描边叠印:{}",
                    overprintMapping.getTargetCmyk()[0], overprintMapping.getTargetCmyk()[1],
                    overprintMapping.getTargetCmyk()[2], overprintMapping.getTargetCmyk()[3],
                    overprintMapping.isOverprintFill(), overprintMapping.isOverprintStroke());
            }
            
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            String tempInputPath = "./temp_input_" + requestId + ".pdf";
            String tempCmykPath = "./temp_cmyk_" + requestId + ".pdf";
            String tempReplacedPath = "./temp_replaced_" + requestId + ".pdf";
            String tempSpotPath = "./temp_spot_" + requestId + ".pdf";
            
            try {
                
                log.info("🔄 阶段1: 使用Ghostscript转换为CMYK颜色空间");
                
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                GhostscriptCmykService.ConversionResult gsResult = 
                    ghostscriptCmykService.convertToCmyk(tempInputPath, tempCmykPath, null);
                
                if (!gsResult.isSuccess()) {
                    return new EnhancedUltimateConversionResult(false, 
                        "阶段1失败: " + gsResult.getMessage(), null, null, null, null);
                }
                
                log.info("✅ 阶段1完成: {}", gsResult.getMessage());
                
                
                log.info("🔄 阶段2: 精确替换CMYK值");
                
                byte[] cmykPdfBytes = Files.readAllBytes(Paths.get(tempCmykPath));
                
                CmykValueReplacementService.ReplacementResult replaceResult = 
                    cmykValueReplacementService.replaceCmykValues(
                        cmykPdfBytes, tempReplacedPath, cmykReplacementMapping);
                
                if (!replaceResult.isSuccess()) {
                    return new EnhancedUltimateConversionResult(false, 
                        "阶段2失败: " + replaceResult.getMessage(), gsResult, null, null, null);
                }
                
                log.info("✅ 阶段2完成: {}", replaceResult.getMessage());
                
                
                SpotColorConversionService.SpotColorResult spotResult = null;
                String currentPath = tempReplacedPath;
                
                if (spotColorMapping != null) {
                    log.info("🔄 阶段3: 转换CMYK为Pantone专色");
                    
                    byte[] replacedPdfBytes = Files.readAllBytes(Paths.get(tempReplacedPath));
                    
                    spotResult = spotColorConversionService.convertToSpotColors(
                        replacedPdfBytes, tempSpotPath, spotColorMapping);
                    
                    if (!spotResult.isSuccess()) {
                        return new EnhancedUltimateConversionResult(false, 
                            "阶段3失败: " + spotResult.getMessage(), gsResult, replaceResult, null, null);
                    }
                    
                    log.info("✅ 阶段3完成: {}", spotResult.getMessage());
                    currentPath = tempSpotPath;
                } else {
                    log.info("⏭️ 跳过阶段3: 未指定专色转换");
                }
                
                
                OverprintService.OverprintResult overprintResult = null;
                
                if (overprintMapping != null) {
                    log.info("🔄 阶段4: 使用SimpleOverprintService方法2添加叠印处理");
                    
                    try {
                        
                        float[] targetCmyk = overprintMapping.getTargetCmyk();
                        boolean success = simpleOverprintService.processSimpleOverprint(
                            currentPath, outputPath, targetCmyk);
                        
                        if (!success) {
                            return new EnhancedUltimateConversionResult(false, 
                                "阶段4失败: SimpleOverprintService叠印处理失败", 
                                gsResult, replaceResult, spotResult, 
                                new OverprintService.OverprintResult(false, "叠印处理失败", 0, 0));
                        }
                        
                        
                        overprintResult = new OverprintService.OverprintResult(true, 
                            "使用SimpleOverprintService方法2成功添加叠印", 1, 1);
                        
                        log.info("✅ 阶段4完成: 使用SimpleOverprintService方法2成功添加叠印");
                        
                    } catch (Exception e) {
                        log.error("❌ 阶段4 SimpleOverprintService处理失败: {}", e.getMessage(), e);
                        return new EnhancedUltimateConversionResult(false, 
                            "阶段4失败: " + e.getMessage(), gsResult, replaceResult, spotResult, 
                            new OverprintService.OverprintResult(false, "叠印处理异常: " + e.getMessage(), 0, 0));
                    }
                } else {
                    log.info("⏭️ 跳过阶段4: 未指定叠印处理");
                    
                    Files.copy(Paths.get(currentPath), Paths.get(outputPath));
                    overprintResult = new OverprintService.OverprintResult(true, 
                        "跳过叠印处理", 0, 0);
                }
                
                
                StringBuilder finalMessageBuilder = new StringBuilder("增强版四阶段转换成功！");
                finalMessageBuilder.append(" 阶段1: ").append(gsResult.getMessage());
                finalMessageBuilder.append(" | 阶段2: 替换了").append(replaceResult.getTotalReplacements()).append("个CMYK值");
                
                if (spotResult != null) {
                    finalMessageBuilder.append(" | 阶段3: 创建了").append(spotResult.getSpotColorsCreated()).append("个专色");
                }
                
                if (overprintResult != null) {
                    finalMessageBuilder.append(" | 阶段4: 添加了").append(overprintResult.getTotalOverprints()).append("个叠印");
                }
                
                String finalMessage = finalMessageBuilder.toString();
                log.info("🎉 {}", finalMessage);
                
                return new EnhancedUltimateConversionResult(true, finalMessage, gsResult, replaceResult, spotResult, overprintResult);
                
            } finally {
                
                try {
                    Files.deleteIfExists(Paths.get(tempInputPath));
                    Files.deleteIfExists(Paths.get(tempCmykPath));
                    Files.deleteIfExists(Paths.get(tempReplacedPath));
                    Files.deleteIfExists(Paths.get(tempSpotPath));
                    log.debug("🧹 清理临时文件完成");
                } catch (Exception e) {
                    log.warn("⚠️ 清理临时文件失败: {}", e.getMessage());
                }
            }
            
        } catch (Exception e) {
            String error = "增强版四阶段转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new EnhancedUltimateConversionResult(false, error, null, null, null, null);
        }
    }
    
    


    public static class EnhancedUltimateConversionResult {
        private final boolean success;
        private final String message;
        private final GhostscriptCmykService.ConversionResult ghostscriptResult;
        private final CmykValueReplacementService.ReplacementResult replacementResult;
        private final SpotColorConversionService.SpotColorResult spotColorResult;
        private final OverprintService.OverprintResult overprintResult;
        private final ShadingInputScanResult stage0InputScan;
        private final com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats stage0Stats;
        private final boolean stage0FailClosedTriggered;
        private final PdfOutputIntentService.OutputIntentResult outputIntentResult;

        public EnhancedUltimateConversionResult(boolean success, String message,
                                              GhostscriptCmykService.ConversionResult ghostscriptResult,
                                              CmykValueReplacementService.ReplacementResult replacementResult,
                                              SpotColorConversionService.SpotColorResult spotColorResult,
                                              OverprintService.OverprintResult overprintResult) {
            this(success, message, ghostscriptResult, replacementResult, spotColorResult, overprintResult, null, null, false, null);
        }

        public EnhancedUltimateConversionResult(boolean success, String message,
                                              GhostscriptCmykService.ConversionResult ghostscriptResult,
                                              CmykValueReplacementService.ReplacementResult replacementResult,
                                              SpotColorConversionService.SpotColorResult spotColorResult,
                                              OverprintService.OverprintResult overprintResult,
                                              ShadingInputScanResult stage0InputScan,
                                              com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats stage0Stats,
                                              boolean stage0FailClosedTriggered) {
            this(success, message, ghostscriptResult, replacementResult, spotColorResult, overprintResult,
                stage0InputScan, stage0Stats, stage0FailClosedTriggered, null);
        }

        public EnhancedUltimateConversionResult(boolean success, String message,
                                              GhostscriptCmykService.ConversionResult ghostscriptResult,
                                              CmykValueReplacementService.ReplacementResult replacementResult,
                                              SpotColorConversionService.SpotColorResult spotColorResult,
                                              OverprintService.OverprintResult overprintResult,
                                              ShadingInputScanResult stage0InputScan,
                                              com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats stage0Stats,
                                              boolean stage0FailClosedTriggered,
                                              PdfOutputIntentService.OutputIntentResult outputIntentResult) {
            this.success = success;
            this.message = message;
            this.ghostscriptResult = ghostscriptResult;
            this.replacementResult = replacementResult;
            this.spotColorResult = spotColorResult;
            this.overprintResult = overprintResult;
            this.stage0InputScan = stage0InputScan;
            this.stage0Stats = stage0Stats;
            this.stage0FailClosedTriggered = stage0FailClosedTriggered;
            this.outputIntentResult = outputIntentResult;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public GhostscriptCmykService.ConversionResult getGhostscriptResult() { return ghostscriptResult; }
        public CmykValueReplacementService.ReplacementResult getReplacementResult() { return replacementResult; }
        public SpotColorConversionService.SpotColorResult getSpotColorResult() { return spotColorResult; }
        public OverprintService.OverprintResult getOverprintResult() { return overprintResult; }
        public ShadingInputScanResult getStage0InputScan() { return stage0InputScan; }
        public com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats getStage0Stats() { return stage0Stats; }
        public boolean isStage0FailClosedTriggered() { return stage0FailClosedTriggered; }
        public PdfOutputIntentService.OutputIntentResult getOutputIntentResult() { return outputIntentResult; }
        
        @Override
        public String toString() {
            return String.format("EnhancedUltimateConversionResult{success=%s, message='%s'}", success, message);
        }
    }
    
    









    public EnhancedUltimateConversionResult multiColorEnhancedUltimateConversion(
            byte[] inputPdfBytes, String outputPath,
            List<CmykValueReplacementService.CmykMapping> cmykMappings,
            List<SpotColorConversionService.SpotColorMapping> spotColorMappings,
            List<OverprintService.OverprintMapping> overprintMappings) {
        
        try {
            log.info("🚀 开始多颜色增强版四阶段RGB到CMYK到专色到叠印转换");
            log.info("📋 配置: CMYK映射={}个, 专色映射={}个, 叠印映射={}个", 
                cmykMappings.size(), spotColorMappings.size(), overprintMappings.size());
            
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            String tempInputPath = "./temp_multi_input_" + requestId + ".pdf";
            String tempCmykPath = "./temp_multi_cmyk_" + requestId + ".pdf";
            String tempReplacedPath = "./temp_multi_replaced_" + requestId + ".pdf";
            String tempSpotPath = "./temp_multi_spot_" + requestId + ".pdf";
            
            try {
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                log.info("🔄 阶段1: 使用Ghostscript转换为CMYK颜色空间");
                GhostscriptCmykService.ConversionResult ghostscriptResult = 
                    ghostscriptCmykService.convertToCmyk(tempInputPath, tempCmykPath, "./icc/PSOcoated_v3.icc");
                
                if (!ghostscriptResult.isSuccess()) {
                    throw new RuntimeException("Ghostscript转换失败: " + ghostscriptResult.getMessage());
                }
                log.info("✅ 阶段1完成: {}", ghostscriptResult.getMessage());
                
                
                log.info("🔄 阶段2: 批量精确替换CMYK值");
                CmykValueReplacementService.ReplacementResult replacementResult = 
                    cmykValueReplacementService.replaceCmykValues(
                        Files.readAllBytes(Paths.get(tempCmykPath)), 
                        tempReplacedPath, 
                        cmykMappings.toArray(new CmykValueReplacementService.CmykMapping[0]));
                
                if (!replacementResult.isSuccess()) {
                    throw new RuntimeException("CMYK值替换失败: " + replacementResult.getMessage());
                }
                log.info("✅ 阶段2完成: 批量替换了{}个CMYK值", replacementResult.getTotalReplacements());
                
                String currentFilePath = tempReplacedPath;
                SpotColorConversionService.SpotColorResult spotColorResult = null;
                OverprintService.OverprintResult overprintResult = null;
                
                
                if (!spotColorMappings.isEmpty()) {
                    log.info("🔄 阶段3: 批量转换CMYK为Pantone专色");
                    spotColorResult = spotColorConversionService.convertToSpotColors(
                        Files.readAllBytes(Paths.get(currentFilePath)),
                        tempSpotPath,
                        spotColorMappings.toArray(new SpotColorConversionService.SpotColorMapping[0]));
                    
                    if (!spotColorResult.isSuccess()) {
                        throw new RuntimeException("专色转换失败: " + spotColorResult.getMessage());
                    }
                    log.info("✅ 阶段3完成: 批量创建了{}个专色", spotColorResult.getSpotColorsCreated());
                    currentFilePath = tempSpotPath;
                }
                
                
                if (!overprintMappings.isEmpty()) {
                    log.info("🔄 阶段4: 使用SimpleOverprintService方法2批量添加叠印处理");
                    
                    
                    if (!overprintMappings.isEmpty()) {
                        OverprintService.OverprintMapping firstMapping = overprintMappings.get(0);
                        float[] targetCmyk = firstMapping.getTargetCmyk();
                        boolean success = simpleOverprintService.processSimpleOverprint(
                            currentFilePath, outputPath, targetCmyk);
                        
                        if (!success) {
                            throw new RuntimeException("SimpleOverprintService叠印处理失败");
                        }
                        
                        overprintResult = new OverprintService.OverprintResult(true, 
                            "使用SimpleOverprintService方法2成功添加叠印", 1, 1);
                        log.info("✅ 阶段4完成: 使用SimpleOverprintService方法2添加了1个叠印");
                    }
                } else {
                    
                    Files.copy(Paths.get(currentFilePath), Paths.get(outputPath), StandardCopyOption.REPLACE_EXISTING);
                }
                
                String finalMessage = String.format(
                    "多颜色四阶段转换成功！阶段1: %s | 阶段2: 批量替换了%d个CMYK值 | 阶段3: 批量创建了%d个专色 | 阶段4: 批量添加了%d个叠印",
                    ghostscriptResult.getMessage(),
                    replacementResult.getTotalReplacements(),
                    spotColorResult != null ? spotColorResult.getSpotColorsCreated() : 0,
                    overprintResult != null ? overprintResult.getTotalOverprints() : 0
                );
                
                log.info("🎉 多颜色增强版四阶段转换成功！{}", finalMessage);
                
                return new EnhancedUltimateConversionResult(true, finalMessage, 
                    ghostscriptResult, replacementResult, spotColorResult, overprintResult);
                    
            } finally {
                
                log.info("🔍 调试模式：跳过临时文件清理");
                
            }
            
        } catch (Exception e) {
            String error = "多颜色增强版四阶段转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new EnhancedUltimateConversionResult(false, error, null, null, null, null);
        }
    }
    
    






    public EnhancedUltimateConversionResult multiColorEnhancedUltimateConversionWithConfig(
            byte[] inputPdfBytes, String outputPath,
            List<CmykValueReplacementService.CmykMapping> cmykMappings,
            List<SpotColorConversionService.SpotColorMapping> spotColorMappings,
            List<OverprintService.OverprintMapping> overprintMappings,
            PdfProcessingConfig config) {
        ShadingInputScanResult stage0InputScan = null;
        com.example.pdfcmyk.service.shading.PreConvertShadingService.ConversionStats stage0Stats = null;
        boolean stage0FailClosedTriggered = false;
        PdfOutputIntentService.OutputIntentResult outputIntentResult = null;

        try {
            log.info("🚀 开始多颜色增强版四阶段转换（支持配置）");
            log.info("📋 配置: CMYK映射={}个, 专色映射={}个, 叠印映射={}个", 
                cmykMappings.size(), spotColorMappings.size(), overprintMappings.size());
            log.info("📋 处理配置: {}", config);
            
            String requestId = java.util.UUID.randomUUID().toString().replace("-", "");
            Path tempWorkspace = createRequestWorkspace("multi-config-");
            String tempInputPath = tempPdfPath(tempWorkspace, "input", requestId);
            String smaskPreprocessedPath = tempPdfPath(tempWorkspace, "smask", requestId);
            String preconvertedPath = tempPdfPath(tempWorkspace, "preconverted", requestId);
            String tempConvertedPath = tempPdfPath(tempWorkspace, "converted", requestId);
            String tempReplacedPath = tempPdfPath(tempWorkspace, "replaced", requestId);
            String tempSpotPath = tempPdfPath(tempWorkspace, "spot", requestId);
            String tempPostProcessedPath = tempPdfPath(tempWorkspace, "postsmask", requestId);

            try {
                
                if (inputPdfBytes.length < 4 || 
                    inputPdfBytes[0] != 0x25 || inputPdfBytes[1] != 0x50 || 
                    inputPdfBytes[2] != 0x44 || inputPdfBytes[3] != 0x46) {
                    log.error("输入数据不是有效的PDF文件");
                    throw new IllegalArgumentException("输入数据不是有效的PDF文件");
                }
                
                
                Files.write(Paths.get(tempInputPath), inputPdfBytes);
                
                
                try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tempInputPath, "rw")) {
                    raf.getFD().sync();
                }
                
                
                Thread.sleep(100);

                
                
                boolean skipSMaskPreprocessing = !cmykMappings.isEmpty();
                boolean needPostProcessSMask = false;  

                
                String stageMinusOneOutput = tempInputPath;  
                if (skipSMaskPreprocessing) {
                    log.info("⏭️ 阶段-1跳过: 检测到CMYK颜色替换需求，将在阶段2后进行SMask后处理（方案B - 双通道）");
                    
                    Files.copy(Paths.get(tempInputPath), Paths.get(smaskPreprocessedPath), StandardCopyOption.REPLACE_EXISTING);
                    stageMinusOneOutput = smaskPreprocessedPath;
                    needPostProcessSMask = true;  
                } else {
                    log.info("🎭 阶段-1: 预转换SMask蒙版形状为灰度（避免Ghostscript将其转为CMYK）");
                    try {
                        com.example.pdfcmyk.service.shading.PreConvertSMaskService.ConversionStats smaskStats =
                            preConvertSMaskService.preprocessSMasks(tempInputPath, smaskPreprocessedPath);

                        if (smaskStats.totalSMasks > 0) {
                            log.info("✅ 阶段-1完成: {}/{} SMask蒙版转换为灰度",
                                smaskStats.convertedSMasks, smaskStats.totalSMasks);
                            stageMinusOneOutput = smaskPreprocessedPath;
                        } else {
                            log.info("ℹ️ 阶段-1完成: PDF中没有需要转换的SMask蒙版");
                            
                            Files.copy(Paths.get(tempInputPath), Paths.get(smaskPreprocessedPath), StandardCopyOption.REPLACE_EXISTING);
                            stageMinusOneOutput = smaskPreprocessedPath;
                        }
                    } catch (Exception e) {
                        log.warn("⚠️ SMask预转换失败: {}，将继续使用原始PDF", e.getMessage());
                        
                        Files.copy(Paths.get(tempInputPath), Paths.get(smaskPreprocessedPath), StandardCopyOption.REPLACE_EXISTING);
                        stageMinusOneOutput = smaskPreprocessedPath;
                    }
                }

                
                log.info("🎨 阶段0: 预转换Shading对象（保留矢量渐变）");
                stage0InputScan = scanShadingFunctions(smaskPreprocessedPath);
                log.info("[STAGE0_INPUT_SCAN] total={}, pattern={}, direct={}, shadingType2={}, shadingType3={}, functionType0={}, functionType2={}, functionType3={}, functionType4={}",
                    stage0InputScan.totalShadings, stage0InputScan.patternShadings, stage0InputScan.directShadings,
                    stage0InputScan.shadingType2, stage0InputScan.shadingType3, stage0InputScan.functionType0,
                    stage0InputScan.functionType2, stage0InputScan.functionType3, stage0InputScan.functionType4);
                if (stage0InputScan.hasType4()) {
                    log.info("[STAGE0_TYPE4_DETECTED] functionType4={}", stage0InputScan.functionType4);
                }
                try {
                    
                    String iccProfilePath = null;

                    
                    if (config.isUsingCustomIccProfile()) {
                        String customIccFileId = config.getCustomIccFileId();
                        if (customIccFileId != null) {
                            iccProfilePath = iccProfileManager.resolveIccProfilePath(null, customIccFileId);
                            if (iccProfilePath != null) {
                                log.info("  使用自定义ICC Profile: {} (ID: {})", iccProfilePath, customIccFileId);
                            } else {
                                log.warn("  ⚠️ 无法解析自定义ICC Profile ID: {}", customIccFileId);
                                
                                iccProfilePath = "default";
                            }
                        }
                    }
                    
                    else if (config.getIccProfile() != null && config.getIccProfile().getFilePath() != null) {
                        String profilePath = config.getIccProfile().getFilePath();
                        
                        if ("default".equals(config.getIccProfile().getValue())) {
                            log.debug("Using default ICC Profile");
                            iccProfilePath = "default";
                        } else {
                            iccProfilePath = profilePath;
                            log.debug("Using ICC Profile: {}", config.getIccProfile().getFullName());
                        }
                    }

                    
                    
                    if (iccProfilePath == null) {
                        log.debug("No ICC Profile configured, using system defaults");
                        iccProfilePath = "default";
                    }

                    stage0Stats =
                        preConvertShadingService.preprocessShadings(smaskPreprocessedPath, preconvertedPath, iccProfilePath);

                    if (stage0Stats.totalShadings > 0) {
                        log.info("✅ 阶段0完成: {}/{} Shading转换为CMYK（将被Ghostscript保留为矢量）",
                            stage0Stats.convertedShadings, stage0Stats.totalShadings);
                    } else {
                        log.info("ℹ️ 阶段0完成: PDF中没有Shading对象");
                    }

                    if (stage0InputScan.hasType4() &&
                        (stage0Stats.functionType4Converted != stage0InputScan.functionType4 ||
                         stage0Stats.unsupportedShadings > 0 ||
                         stage0Stats.errorShadings > 0)) {
                        stage0FailClosedTriggered = true;
                        log.error("[STAGE0_FAIL_CLOSED] inputType4={}, convertedType4={}, unsupported={}, errors={}, lastType4FailureReason={}",
                            stage0InputScan.functionType4,
                            stage0Stats.functionType4Converted,
                            stage0Stats.unsupportedShadings,
                            stage0Stats.errorShadings,
                            stage0Stats.lastType4FailureReason);
                        throw new IllegalStateException(
                            "Stage 0 failed for Type 4 shading. inputType4=" + stage0InputScan.functionType4 +
                            ", convertedType4=" + stage0Stats.functionType4Converted +
                            ", unsupported=" + stage0Stats.unsupportedShadings +
                            ", errors=" + stage0Stats.errorShadings +
                            ", lastType4FailureReason=" + stage0Stats.lastType4FailureReason
                        );
                    }
                } catch (Exception e) {
                    if (stage0InputScan != null && stage0InputScan.hasType4()) {
                        stage0FailClosedTriggered = true;
                        log.error("[STAGE0_FAIL_CLOSED] inputType4={}, convertedType4={}, unsupported={}, errors={}, reason={}",
                            stage0InputScan.functionType4,
                            stage0Stats != null ? stage0Stats.functionType4Converted : 0,
                            stage0Stats != null ? stage0Stats.unsupportedShadings : -1,
                            stage0Stats != null ? stage0Stats.errorShadings : -1,
                            stage0Stats != null ? stage0Stats.lastType4FailureReason : e.getMessage());
                        if (e instanceof RuntimeException runtimeException) {
                            throw runtimeException;
                        }
                        throw new RuntimeException(e);
                    }
                    log.warn("⚠️ Shading预转换失败: {}，将继续使用SMask预处理后的PDF", e.getMessage());
                    
                    Files.copy(Paths.get(smaskPreprocessedPath), Paths.get(preconvertedPath), StandardCopyOption.REPLACE_EXISTING);
                }

                
                log.info("[STAGE1_GS_START] input={}", preconvertedPath);
                log.info("🔄 阶段1: 使用Ghostscript转换为{}颜色空间", config.getColorConversion().getDescription());
                GhostscriptCmykService.ConversionResult ghostscriptResult =
                    ghostscriptCmykService.convertWithConfig(preconvertedPath, tempConvertedPath, config);
                
                if (!ghostscriptResult.isSuccess()) {
                    throw new RuntimeException("Ghostscript转换失败: " + ghostscriptResult.getMessage());
                }
                log.info("✅ 阶段1完成: {}", ghostscriptResult.getMessage());
                
                
                if (!cmykMappings.isEmpty() || !spotColorMappings.isEmpty() || !overprintMappings.isEmpty()) {
                    log.info("🔍 扫描Ghostscript转换后的实际CMYK值并更新映射表");
                    updateMappingsWithActualColors(tempConvertedPath, cmykMappings, spotColorMappings, overprintMappings);
                }
                
                String currentFilePath = tempConvertedPath;
                CmykValueReplacementService.ReplacementResult replacementResult = null;
                SpotColorConversionService.SpotColorResult spotColorResult = null;
                OverprintService.OverprintResult overprintResult = null;
                
                
                if (config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK && !cmykMappings.isEmpty()) {
                    log.info("🔄 阶段2: 批量精确替换CMYK值");
                    replacementResult = cmykValueReplacementService.replaceCmykValues(
                        Files.readAllBytes(Paths.get(currentFilePath)), 
                        tempReplacedPath, 
                        cmykMappings.toArray(new CmykValueReplacementService.CmykMapping[0]));
                    
                    if (!replacementResult.isSuccess()) {
                        throw new RuntimeException("CMYK值替换失败: " + replacementResult.getMessage());
                    }
                    log.info("✅ 阶段2完成: 批量替换了{}个CMYK值", replacementResult.getTotalReplacements());
                    currentFilePath = tempReplacedPath;
                } else {
                    if (config.getColorConversion() != PdfProcessingConfig.ColorConversion.CMYK) {
                        log.info("⏭️ 阶段2跳过: 非CMYK颜色模式不支持CMYK值替换");
                    } else {
                        log.info("⏭️ 阶段2跳过: 无CMYK替换映射");
                    }
                    
                    Files.copy(Paths.get(currentFilePath), Paths.get(tempReplacedPath), StandardCopyOption.REPLACE_EXISTING);
                    currentFilePath = tempReplacedPath;
                }

                
                
                if (needPostProcessSMask) {
                    log.info("🔧 通道2: SMask后处理（CMYK→灰度，恢复Illustrator兼容性）");
                    try {
                        com.example.pdfcmyk.service.shading.PostProcessSMaskService.ConversionStats postStats =
                            postProcessSMaskService.postProcessSMasks(currentFilePath, tempPostProcessedPath);

                        if (postStats.totalSMasks > 0) {
                            log.info("✅ 通道2完成: {}/{} SMask转换为灰度（保证Illustrator兼容性）",
                                postStats.convertedSMasks, postStats.totalSMasks);
                            currentFilePath = tempPostProcessedPath;
                        } else {
                            log.info("ℹ️ 通道2完成: PDF中没有SMask，无需后处理");
                            
                            Files.copy(Paths.get(currentFilePath), Paths.get(tempPostProcessedPath), StandardCopyOption.REPLACE_EXISTING);
                            currentFilePath = tempPostProcessedPath;
                        }
                    } catch (Exception e) {
                        log.warn("⚠️ SMask后处理失败: {}，将继续使用当前PDF", e.getMessage());
                        log.debug("SMask后处理失败详情", e);
                        
                        Files.copy(Paths.get(currentFilePath), Paths.get(tempPostProcessedPath), StandardCopyOption.REPLACE_EXISTING);
                        currentFilePath = tempPostProcessedPath;
                    }
                } else {
                    log.debug("ℹ️ 通道2跳过: 未使用双通道模式（阶段-1已运行或无CMYK替换）");
                }

                
                if (!spotColorMappings.isEmpty() && config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
                    log.info("🔄 阶段3: 批量专色转换，目标专色数量: {}", spotColorMappings.size());
                    spotColorResult = spotColorConversionService.convertToSpotColors(
                        Files.readAllBytes(Paths.get(currentFilePath)),
                        tempSpotPath,
                        spotColorMappings.toArray(new SpotColorConversionService.SpotColorMapping[0]));
                    
                    if (!spotColorResult.isSuccess()) {
                        throw new RuntimeException("专色转换失败: " + spotColorResult.getMessage());
                    }
                    log.info("✅ 阶段3完成: 批量创建了{}个专色", spotColorResult.getSpotColorsCreated());
                    currentFilePath = tempSpotPath;
                } else {
                    log.info("⏭️ 阶段3跳过: 未启用专色转换或非CMYK模式");
                    
                    Files.copy(Paths.get(currentFilePath), Paths.get(tempSpotPath), StandardCopyOption.REPLACE_EXISTING);
                    currentFilePath = tempSpotPath;
                }
                
                
                if (!overprintMappings.isEmpty() && config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
                    log.info("🔄 阶段4: 智能叠印处理，目标叠印数量: {}", overprintMappings.size());
                    
                    boolean hasSpotColors = !spotColorMappings.isEmpty();
                    int totalOverprintsProcessed = 0;
                    int totalSpotOverprints = 0;
                    int totalCmykOverprints = 0;
                    String currentOverprintPath = currentFilePath;
                    
                    
                    for (int overprintIndex = 0; overprintIndex < overprintMappings.size(); overprintIndex++) {
                        OverprintService.OverprintMapping mapping = overprintMappings.get(overprintIndex);
                        float[] targetCmyk = mapping.getTargetCmyk();
                        
                        log.info("📋 处理叠印 {}/{}: CMYK({:.3f},{:.3f},{:.3f},{:.3f}) - {}", 
                            overprintIndex + 1, overprintMappings.size(),
                            targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3], 
                            mapping.getDescription());
                        
                        
                        String spotColorName = null;
                        if (hasSpotColors) {
                            
                            for (SpotColorConversionService.SpotColorMapping spotMapping : spotColorMappings) {
                                if (isColorMatch(targetCmyk, spotMapping.getSourceCmyk(), 0.01f)) {
                                    spotColorName = spotMapping.getSpotColorName();
                                    log.info("🌈 检测到匹配的专色转换: CMYK({:.3f},{:.3f},{:.3f},{:.3f}) -> {}", 
                                        targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3], spotColorName);
                                    break;
                                }
                            }
                        }
                        
                        
                        String stepOutputPath;
                        if (overprintIndex == overprintMappings.size() - 1) {
                            
                            stepOutputPath = outputPath;
                        } else {
                            
                            stepOutputPath = tempPdfPath(tempWorkspace, "overprint_step_" + overprintIndex, requestId);
                        }
                        
                        
                        boolean success;
                        if (spotColorName != null) {
                            
                            log.info("🔄 使用SpotColorOverprintService处理专色叠印: {}", spotColorName);
                            success = spotColorOverprintService.processSpotColorOverprint(
                                currentOverprintPath, stepOutputPath, targetCmyk, spotColorName);
                            
                            if (success) {
                                totalSpotOverprints++;
                                log.info("✅ 专色叠印 {}/{} 完成", overprintIndex + 1, overprintMappings.size());
                            }
                        } else {
                            
                            log.info("🔄 使用SimpleOverprintService处理CMYK叠印");
                            success = simpleOverprintService.processSimpleOverprint(
                                currentOverprintPath, stepOutputPath, targetCmyk);
                            
                            if (success) {
                                totalCmykOverprints++;
                                log.info("✅ CMYK叠印 {}/{} 完成", overprintIndex + 1, overprintMappings.size());
                            }
                        }
                        
                        if (!success) {
                            throw new RuntimeException("叠印处理失败 " + (overprintIndex + 1) + "/" + overprintMappings.size() + ": " + mapping.getDescription());
                        }
                        
                        totalOverprintsProcessed++;
                        
                        currentOverprintPath = stepOutputPath;
                    }
                    
                    
                    overprintResult = new OverprintService.OverprintResult(true, 
                        String.format("智能叠印处理完成: %d个总叠印（%d个专色叠印, %d个CMYK叠印）", 
                            totalOverprintsProcessed, totalSpotOverprints, totalCmykOverprints), 
                        totalOverprintsProcessed, totalOverprintsProcessed);
                    
                    log.info("✅ 阶段4完成: 处理了{}个叠印（{}个专色叠印, {}个CMYK叠印）", 
                        totalOverprintsProcessed, totalSpotOverprints, totalCmykOverprints);
                } else {
                    log.info("⏭️ 阶段4跳过: 未启用叠印处理或非CMYK模式");
                    
                    Files.copy(Paths.get(currentFilePath), Paths.get(outputPath), StandardCopyOption.REPLACE_EXISTING);
                }

                
                log.info("📌 阶段5: 写入OutputIntent / DestOutputProfile");
                outputIntentResult = pdfOutputIntentService.attachOutputIntent(outputPath, config);
                if (!outputIntentResult.isSuccess()) {
                    throw new RuntimeException(outputIntentResult.getMessage());
                }
                if (outputIntentResult.isApplied()) {
                    log.info("✅ 阶段5完成: {}", outputIntentResult.getMessage());
                } else {
                    log.info("⏭️ 阶段5跳过: {}", outputIntentResult.getMessage());
                }
                
                String successMessage = String.format(
                    "阶段1: %s | 阶段2: 替换了%d个CMYK值 | 阶段3: 创建了%d个专色 | 阶段4: 添加了%d个叠印 | 阶段5: %s",
                    ghostscriptResult.getMessage(),
                    replacementResult != null ? replacementResult.getTotalReplacements() : 0,
                    spotColorResult != null ? spotColorResult.getSpotColorsCreated() : 0,
                    overprintResult != null ? overprintResult.getTotalOverprints() : 0,
                    outputIntentResult != null ? outputIntentResult.getMessage() : "未处理"
                );
                
                log.info("🎉 多颜色配置四阶段转换成功！{}", successMessage);
                
                return new EnhancedUltimateConversionResult(
                    true, successMessage, ghostscriptResult, replacementResult, spotColorResult, overprintResult,
                    stage0InputScan, stage0Stats, stage0FailClosedTriggered, outputIntentResult);

            } finally {
                
                cleanupTempFiles(tempInputPath, smaskPreprocessedPath, preconvertedPath, tempConvertedPath, tempReplacedPath, tempSpotPath, tempPostProcessedPath);

                
                try {
                    if (!overprintMappings.isEmpty()) {
                        
                        for (int i = 0; i < overprintMappings.size() - 1; i++) {
                            String tempOverprintFile = tempPdfPath(tempWorkspace, "overprint_step_" + i, requestId);
                            if (Files.exists(Paths.get(tempOverprintFile))) {
                                Files.deleteIfExists(Paths.get(tempOverprintFile));
                                log.debug("🗑️ 清理叠印步骤临时文件: {}", tempOverprintFile);
                            }
                        }
                    }
                } catch (Exception e) {
                    log.warn("⚠️ 清理叠印步骤临时文件失败: {}", e.getMessage());
                }

                cleanupTempDirectory(tempWorkspace);
                
                log.info("🧹 清理临时文件完成");
            }
            
        } catch (Exception e) {
            String error = "多颜色配置增强版四阶段转换失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new EnhancedUltimateConversionResult(false, error, null, null, null, null,
                stage0InputScan, stage0Stats, stage0FailClosedTriggered, outputIntentResult);
        }
    }

    


    private void cleanupTempFiles(String... filePaths) {
        for (String filePath : filePaths) {
            if (filePath != null) {
                try {
                    Files.deleteIfExists(Paths.get(filePath));
                    log.debug("🗑️ 清理临时文件: {}", filePath);
                } catch (Exception e) {
                    log.warn("⚠️ 清理临时文件失败: {}", filePath);
                }
            }
        }
    }

    private static Path initBaseTempDir() {
        String configured = System.getenv("DOCUMENT_COLOR_TEMP_DIR");
        if (configured == null || configured.isBlank()) {
            configured = System.getProperty("document.color.temp-dir");
        }
        if (configured == null || configured.isBlank()) {
            configured = Paths.get(System.getProperty("java.io.tmpdir"), "document-color-api").toString();
        }
        return Paths.get(configured).toAbsolutePath().normalize();
    }

    private Path createRequestWorkspace(String prefix) {
        try {
            Files.createDirectories(BASE_TEMP_DIR);
            return Files.createTempDirectory(BASE_TEMP_DIR, prefix);
        } catch (IOException e) {
            log.error("创建请求临时目录失败: {}", e.getMessage());
            throw new RuntimeException("无法创建请求临时目录", e);
        }
    }

    private String tempPdfPath(Path workspace, String name, String requestId) {
        return workspace.resolve("temp_multi_config_" + name + "_" + requestId + ".pdf").toString();
    }

    private void cleanupTempDirectory(Path workspace) {
        if (workspace == null) {
            return;
        }
        try {
            Files.deleteIfExists(workspace);
        } catch (Exception e) {
            log.warn("⚠️ 清理临时目录失败: {}", workspace);
        }
    }
    
    







    private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
        if (color1.length != 4 || color2.length != 4) {
            return false;
        }
        
        float distance = (float) Math.sqrt(
            Math.pow(color1[0] - color2[0], 2) +
            Math.pow(color1[1] - color2[1], 2) +
            Math.pow(color1[2] - color2[2], 2) +
            Math.pow(color1[3] - color2[3], 2)
        );
        
        return distance <= tolerance;
    }

    private ShadingInputScanResult scanShadingFunctions(String pdfPath) throws IOException {
        ShadingInputScanResult result = new ShadingInputScanResult();
        Set<String> seenShadingKeys = new HashSet<>();
        Set<String> seenFunctionKeys = new HashSet<>();
        Set<String> seenFormKeys = new HashSet<>();

        try (PdfReader reader = new PdfReader(pdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader)) {
            for (int pageNum = 1; pageNum <= pdfDoc.getNumberOfPages(); pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);
                PdfDictionary resources = page.getResources().getPdfObject();
                if (resources == null) {
                    continue;
                }

                scanShadingResources(resources, "Page" + pageNum, result, seenShadingKeys, seenFunctionKeys, seenFormKeys);
            }
        }

        return result;
    }

    private void scanShadingResources(PdfDictionary resources, String ownerName, ShadingInputScanResult result,
                                      Set<String> seenShadingKeys, Set<String> seenFunctionKeys,
                                      Set<String> seenFormKeys) {
        if (resources == null) {
            return;
        }

        scanDirectShadings(resources.getAsDictionary(PdfName.Shading), result, seenShadingKeys, seenFunctionKeys);
        scanPatternShadings(resources.getAsDictionary(PdfName.Pattern), result, seenShadingKeys, seenFunctionKeys);

        PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
        if (xobjects == null) {
            return;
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

            scanShadingResources(formResources, ownerName + "/" + xobjName.getValue(),
                result, seenShadingKeys, seenFunctionKeys, seenFormKeys);
        }
    }

    private void scanDirectShadings(PdfDictionary shadings, ShadingInputScanResult result,
                                    Set<String> seenShadingKeys, Set<String> seenFunctionKeys) {
        if (shadings == null) {
            return;
        }

        for (PdfName shadingName : shadings.keySet()) {
            PdfObject shadingObj = shadings.get(shadingName);
            PdfDictionary shading = resolveToDictionary(shadingObj);
            if (shading != null) {
                scanSingleShading(shadingObj, shading, false, result, seenShadingKeys, seenFunctionKeys);
            }
        }
    }

    private void scanPatternShadings(PdfDictionary patterns, ShadingInputScanResult result,
                                     Set<String> seenShadingKeys, Set<String> seenFunctionKeys) {
        if (patterns == null) {
            return;
        }

        for (PdfName patternName : patterns.keySet()) {
            PdfDictionary pattern = resolveToDictionary(patterns.get(patternName));
            if (pattern == null) {
                continue;
            }

            PdfNumber patternType = pattern.getAsNumber(PdfName.PatternType);
            if (patternType == null || patternType.intValue() != 2) {
                continue;
            }

            PdfObject shadingObj = pattern.get(PdfName.Shading);
            PdfDictionary shading = resolveToDictionary(shadingObj);
            if (shading != null) {
                scanSingleShading(shadingObj, shading, true, result, seenShadingKeys, seenFunctionKeys);
            }
        }
    }

    private void scanSingleShading(PdfObject shadingObj, PdfDictionary shading, boolean fromPattern,
                                   ShadingInputScanResult result, Set<String> seenShadingKeys,
                                   Set<String> seenFunctionKeys) {
        String shadingKey = buildObjectKey(shadingObj != null ? shadingObj : shading);
        if (!seenShadingKeys.add(shadingKey)) {
            return;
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

        scanFunctionTypes(shading.get(PdfName.Function), result, seenFunctionKeys);
    }

    private void scanFunctionTypes(PdfObject functionObj, ShadingInputScanResult result, Set<String> seenFunctionKeys) {
        if (functionObj == null) {
            return;
        }

        if (functionObj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) functionObj).getRefersTo();
            if (resolved != null) {
                scanFunctionTypes(resolved, result, seenFunctionKeys);
            }
            return;
        }

        if (functionObj.isArray()) {
            PdfArray array = (PdfArray) functionObj;
            for (int i = 0; i < array.size(); i++) {
                scanFunctionTypes(array.get(i), result, seenFunctionKeys);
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
            case 0 -> result.functionType0++;
            case 2 -> result.functionType2++;
            case 3 -> result.functionType3++;
            case 4 -> result.functionType4++;
            default -> {
                
            }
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
    
    



    private void updateMappingsWithActualColors(
            String convertedPdfPath,
            List<CmykValueReplacementService.CmykMapping> cmykMappings,
            List<SpotColorConversionService.SpotColorMapping> spotColorMappings,
            List<OverprintService.OverprintMapping> overprintMappings) {
        
        try {
            log.info("📊 开始扫描转换后PDF的实际CMYK值: {}", convertedPdfPath);
            
            
            Set<float[]> actualCmykColors = scanPdfCmykColors(convertedPdfPath);
            log.info("📊 发现 {} 种实际CMYK颜色", actualCmykColors.size());
            
            
            int cmykUpdated = updateCmykMappings(cmykMappings, actualCmykColors);
            log.info("✅ 更新了 {} 个CMYK替换映射", cmykUpdated);
            
            
            int spotUpdated = updateSpotColorMappings(spotColorMappings, actualCmykColors);
            log.info("✅ 更新了 {} 个专色映射", spotUpdated);
            
            
            int overprintUpdated = updateOverprintMappings(overprintMappings, actualCmykColors);
            log.info("✅ 更新了 {} 个叠印映射", overprintUpdated);
            
            log.info("🎯 映射表更新完成: CMYK={}, 专色={}, 叠印={}", cmykUpdated, spotUpdated, overprintUpdated);
            
        } catch (Exception e) {
            log.error("⚠️ 更新映射表失败: {}", e.getMessage(), e);
            
        }
    }
    
    


    private Set<float[]> scanPdfCmykColors(String pdfPath) throws Exception {
        Set<float[]> cmykColors = new HashSet<>();
        
        try (PdfReader reader = new PdfReader(pdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader)) {
            
            for (int pageNum = 1; pageNum <= pdfDoc.getNumberOfPages(); pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);

                
                byte[] contentBytes = page.getContentBytes();
                String contentStr = new String(contentBytes);
                scanCmykInContent(contentStr, cmykColors);

                
                scanCmykInXObjects(page, cmykColors);
            }
        }
        
        log.info("扫描到CMYK颜色数量: {}", cmykColors.size());
        return cmykColors;
    }

    


    private void scanCmykInContent(String content, Set<float[]> cmykColors) {
        
        java.util.regex.Pattern cmykPattern = java.util.regex.Pattern.compile(
            "([0-9]*\\.?[0-9]+)\\s+([0-9]*\\.?[0-9]+)\\s+([0-9]*\\.?[0-9]+)\\s+([0-9]*\\.?[0-9]+)\\s+k");
        java.util.regex.Matcher matcher = cmykPattern.matcher(content);

        while (matcher.find()) {
            try {
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));

                
                cmykColors.add(new float[]{c, m, y, k});
                

            } catch (NumberFormatException e) {
                log.debug("解析CMYK颜色失败: {}", matcher.group());
            }
        }
    }

    


    private void scanCmykInXObjects(PdfPage page, Set<float[]> cmykColors) {
        try {
            PdfDictionary pageDict = page.getPdfObject();
            PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);

            if (resources == null) {
                return;
            }

            PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
            if (xobjects == null) {
                return;
            }

            
            for (PdfName xobjName : xobjects.keySet()) {
                PdfObject xobjRef = xobjects.get(xobjName);
                PdfStream xobjStream = resolveToStream(xobjRef);

                if (xobjStream == null) {
                    continue;
                }

                
                PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
                if (subtype == null || !PdfName.Form.equals(subtype)) {
                    continue;
                }

                
                byte[] xobjBytes = xobjStream.getBytes();
                String xobjContent = new String(xobjBytes);
                scanCmykInContent(xobjContent, cmykColors);

                
                PdfDictionary xobjResources = xobjStream.getAsDictionary(PdfName.Resources);
                if (xobjResources != null && xobjResources.containsKey(PdfName.XObject)) {
                    
                    PdfPage tempPage = page.getDocument().addNewPage();
                    tempPage.getPdfObject().put(PdfName.Resources, xobjResources);
                    scanCmykInXObjects(tempPage, cmykColors);
                    page.getDocument().removePage(tempPage);
                }
            }
        } catch (Exception e) {
            log.debug("扫描XObject中的CMYK颜色失败", e);
        }
    }

    


    private int updateCmykMappings(List<CmykValueReplacementService.CmykMapping> cmykMappings, Set<float[]> actualColors) {
        int updated = 0;
        
        for (CmykValueReplacementService.CmykMapping mapping : cmykMappings) {
            float[] originalSource = mapping.getSourceCmyk();
            float[] bestMatch = findBestMatch(originalSource, actualColors, 0.1f); 
            
            if (bestMatch != null && !Arrays.equals(originalSource, bestMatch)) {
                log.info("🔄 更新CMYK映射: {} -> {} (实际颜色: {})", 
                    formatCmyk(originalSource), 
                    formatCmyk(mapping.getTargetCmyk()),
                    formatCmyk(bestMatch));
                
                
                mapping.updateSourceCmyk(bestMatch);
                updated++;
            }
        }
        
        return updated;
    }
    
    


    private int updateSpotColorMappings(List<SpotColorConversionService.SpotColorMapping> spotMappings, Set<float[]> actualColors) {
        int updated = 0;
        
        for (SpotColorConversionService.SpotColorMapping mapping : spotMappings) {
            float[] originalSource = mapping.getSourceCmyk();
            float[] bestMatch = findBestMatch(originalSource, actualColors, 0.1f);
            
            if (bestMatch != null && !Arrays.equals(originalSource, bestMatch)) {
                log.info("🔄 更新专色映射: {} -> {} {} (实际颜色: {})", 
                    formatCmyk(originalSource), 
                    mapping.getSpotColorName(),
                    formatCmyk(mapping.getSpotColorCmyk()),
                    formatCmyk(bestMatch));
                
                
                mapping.updateSourceCmyk(bestMatch);
                updated++;
            }
        }
        
        return updated;
    }
    
    


    private int updateOverprintMappings(List<OverprintService.OverprintMapping> overprintMappings, Set<float[]> actualColors) {
        int updated = 0;
        
        for (OverprintService.OverprintMapping mapping : overprintMappings) {
            float[] originalTarget = mapping.getTargetCmyk();
            float[] bestMatch = findBestMatch(originalTarget, actualColors, 0.1f);
            
            if (bestMatch != null && !Arrays.equals(originalTarget, bestMatch)) {
                log.info("🔄 更新叠印映射: {} (实际颜色: {})", 
                    formatCmyk(originalTarget),
                    formatCmyk(bestMatch));
                
                
                mapping.updateTargetCmyk(bestMatch);
                updated++;
            }
        }
        
        return updated;
    }
    
    


    private float[] findBestMatch(float[] targetColor, Set<float[]> actualColors, float maxTolerance) {
        float[] bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (float[] actualColor : actualColors) {
            float distance = calculateCmykColorDistance(targetColor, actualColor);
            if (distance < bestDistance && distance <= maxTolerance) {
                bestDistance = distance;
                bestMatch = actualColor;
            }
        }
        
        return bestMatch;
    }
    
    


    private String formatCmyk(float[] cmyk) {
        return String.format("CMYK(%.3f,%.3f,%.3f,%.3f)", cmyk[0], cmyk[1], cmyk[2], cmyk[3]);
    }
    
    


    private float calculateCmykColorDistance(float[] color1, float[] color2) {
        return (float) Math.sqrt(
            Math.pow(color1[0] - color2[0], 2) +
            Math.pow(color1[1] - color2[1], 2) +
            Math.pow(color1[2] - color2[2], 2) +
            Math.pow(color1[3] - color2[3], 2)
        );
    }
}
