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





@Service
public class SpotColorConversionService {
    
    private static final Logger log = LoggerFactory.getLogger(SpotColorConversionService.class);
    
    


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
    
    







    public SpotColorResult convertToSpotColors(byte[] inputPdfBytes, String outputPath, 
                                             SpotColorMapping... spotColorMappings) {
        try {
            log.info("🎨 开始CMYK到专色转换处理");
            
            
            List<SpotColorMapping> mappingList = new ArrayList<>();
            for (SpotColorMapping mapping : spotColorMappings) {
                mappingList.add(mapping);
                log.info("📋 添加专色映射: {}", mapping);
            }
            
            
            PdfDocument sourcePdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputPdfBytes)));
            
            
            PdfDocument targetPdf = new PdfDocument(new PdfWriter(new FileOutputStream(outputPath)));
            
            
            Map<String, PdfColorSpace> spotColorSpaces = new HashMap<>();
            
            int totalReplacements = 0;
            int totalPages = sourcePdf.getNumberOfPages();
            
            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage sourcePage = sourcePdf.getPage(pageNum);
                PdfPage targetPage = targetPdf.addNewPage(PageSize.A4);
                
                
                int pageReplacements = processPageWithSpotColorConversion(
                    sourcePage, targetPage, mappingList, spotColorSpaces, targetPdf);
                totalReplacements += pageReplacements;
                
                log.info("✓ 第{}页完成，转换了{}个专色", pageNum, pageReplacements);
            }
            
            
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
    
    


    private int processPageWithSpotColorConversion(PdfPage sourcePage, PdfPage targetPage,
                                                 List<SpotColorMapping> mappingList,
                                                 Map<String, PdfColorSpace> spotColorSpaces,
                                                 PdfDocument targetPdf) {
        try {
            log.info("🔧 开始处理页面专色转换");
            
            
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
            
            
            String modifiedContent = convertCmykToSpotColorsInContent(
                contentString, mappingList, spotColorSpaces, targetPdf);
            
            
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            
            updatePageResourcesWithSpotColors(targetPage, spotColorSpaces);
            
            int replacements = countReplacements(contentString, modifiedContent);
            log.info("✅ 页面处理完成，转换了 {} 个专色", replacements);
            
            return replacements;
            
        } catch (Exception e) {
            log.error("❌ 处理页面专色转换失败", e);
            return 0;
        }
    }
    
    


    private String convertCmykToSpotColorsInContent(String content, 
                                                  List<SpotColorMapping> mappingList,
                                                  Map<String, PdfColorSpace> spotColorSpaces,
                                                  PdfDocument targetPdf) {
        String modifiedContent = content;
        int replacementCount = 0;
        
        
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
                
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                
                
                
                SpotColorMapping spotMapping = findBestSpotColorMatch(
                    new float[]{c, m, y, k}, mappingList);
                
                if (spotMapping != null) {
                    
                    result.append(content, lastEnd, matcher.start());
                    
                    
                    PdfColorSpace spotColorSpace = getOrCreateSpotColor(
                        spotMapping, spotColorSpaces, targetPdf);
                    
                    
                    String spotColorName = spotMapping.getSpotColorName();
                    
                    
                    
                    
                    String colorSpaceOp = operator.equals("k") ? "cs" : "CS";
                    String renderOp = operator.equals("k") ? "scn" : "SCN";
                    String replacement = String.format("/%s %s\n%.6f %s",
                        spotColorName.replace(" ", "#20"), colorSpaceOp, spotMapping.getDensity(), renderOp);
                    
                    result.append(replacement);
                    replacementCount++;
                    
                    log.info("✅ 成功转换为专色: CMYK({},{},{},{}) -> {} [{}]", 
                        c, m, y, k, spotColorName, spotMapping.getDescription());
                } else {
                    
                    result.append(content, lastEnd, matcher.end());
                    
                }
                
                lastEnd = matcher.end();
                
            } catch (NumberFormatException e) {
                log.warn("⚠️ 解析CMYK值失败: {}", matcher.group(0));
                result.append(content, lastEnd, matcher.end());
                lastEnd = matcher.end();
            }
        }
        
        
        result.append(content.substring(lastEnd));
        
        log.info("✓ 专色转换完成，共转换 {} 个颜色", replacementCount);
        return result.toString();
    }
    
    


    private SpotColorMapping findBestSpotColorMatch(float[] targetCmyk, 
                                                  List<SpotColorMapping> mappingList) {
        SpotColorMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (SpotColorMapping mapping : mappingList) {
            float[] sourceCmyk = mapping.getSourceCmyk();
            
            
            float distance = calculateCmykDistance(targetCmyk, sourceCmyk);
            
            
            
            
            
            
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
    
    


    private PdfColorSpace getOrCreateSpotColor(SpotColorMapping mapping,
                                             Map<String, PdfColorSpace> spotColorSpaces,
                                             PdfDocument targetPdf) {
        String spotColorName = mapping.getSpotColorName();
        
        if (spotColorSpaces.containsKey(spotColorName)) {
            return spotColorSpaces.get(spotColorName);
        }
        
        try {
            
            float[] cmyk = mapping.getSpotColorCmyk();
            
            
            PdfArray separationArray = new PdfArray();
            separationArray.add(PdfName.Separation);
            separationArray.add(new PdfName(spotColorName));
            separationArray.add(PdfName.DeviceCMYK);
            
            
            PdfDictionary functionDict = new PdfDictionary();
            functionDict.put(PdfName.FunctionType, new PdfNumber(2));
            functionDict.put(PdfName.Domain, new PdfArray(new float[]{0.0f, 1.0f}));
            functionDict.put(PdfName.Range, new PdfArray(new float[]{0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f}));
            functionDict.put(PdfName.C0, new PdfArray(new float[]{0.0f, 0.0f, 0.0f, 0.0f}));
            functionDict.put(PdfName.C1, new PdfArray(cmyk));
            functionDict.put(PdfName.N, new PdfNumber(1.0f));
            
            separationArray.add(functionDict);
            
            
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
            
            
            for (Map.Entry<String, PdfColorSpace> entry : spotColorSpaces.entrySet()) {
                colorSpaceDict.put(new PdfName(entry.getKey()), entry.getValue().getPdfObject());
                log.debug("📋 添加专色到页面资源: {}", entry.getKey());
            }
            
        } catch (Exception e) {
            log.warn("⚠️ 更新页面资源失败: {}", e.getMessage());
        }
    }
    
    


    private float calculateCmykDistance(float[] cmyk1, float[] cmyk2) {
        float dc = cmyk1[0] - cmyk2[0];
        float dm = cmyk1[1] - cmyk2[1];
        float dy = cmyk1[2] - cmyk2[2];
        float dk = cmyk1[3] - cmyk2[3];
        return (float) Math.sqrt(dc * dc + dm * dm + dy * dy + dk * dk);
    }
    
    


    private void copyPageResources(PdfPage sourcePage, PdfPage targetPage) {
        try {
            PdfDictionary sourceDict = sourcePage.getPdfObject();
            PdfDictionary targetDict = targetPage.getPdfObject();
            
            
            PdfDictionary sourceResources = sourceDict.getAsDictionary(PdfName.Resources);
            if (sourceResources != null) {
                PdfObject copiedObj = sourceResources.copyTo(targetPage.getDocument());
                if (copiedObj instanceof PdfDictionary) {
                    targetDict.put(PdfName.Resources, (PdfDictionary) copiedObj);
                    log.info("✓ 已完整复制页面资源");
                }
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
            
        } catch (Exception e) {
            log.warn("⚠️ 复制页面资源时出错: {}", e.getMessage());
        }
    }
    
    


    private int countReplacements(String original, String modified) {
        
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
    
    



    public static SpotColorMapping createTestPantoneMapping() {
        return new SpotColorMapping(
            new float[]{0.357f, 0.0f, 0.976f, 0.0f}, 
            "PANTONE 485 C", 
            new float[]{0.357f, 0.0f, 0.976f, 0.0f}, 
            1.0f, 
            0.01f, 
            "测试Pantone 485 C专色"
        );
    }
    
    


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