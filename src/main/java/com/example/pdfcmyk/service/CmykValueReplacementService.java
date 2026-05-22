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





@Service
public class CmykValueReplacementService {
    
    private static final Logger log = LoggerFactory.getLogger(CmykValueReplacementService.class);
    
    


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
    
    







    public ReplacementResult replaceCmykValues(byte[] inputPdfBytes, String outputPath, 
                                             CmykMapping... cmykMappings) {
        try {
            log.info("🎨 开始CMYK值精确替换处理");
            
            
            List<CmykMapping> mappingList = new ArrayList<>();
            for (CmykMapping mapping : cmykMappings) {
                mappingList.add(mapping);
                log.info("📋 添加CMYK映射: {}", mapping);
            }
            
            
            PdfDocument sourcePdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputPdfBytes)));
            
            
            PdfDocument targetPdf = new PdfDocument(new PdfWriter(new FileOutputStream(outputPath)));
            
            int totalReplacements = 0;
            int totalPages = sourcePdf.getNumberOfPages();
            
            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage sourcePage = sourcePdf.getPage(pageNum);
                PdfPage targetPage = targetPdf.addNewPage(PageSize.A4);
                
                
                int pageReplacements = processPageWithCmykReplacement(sourcePage, targetPage, mappingList);
                totalReplacements += pageReplacements;
                
                log.info("✓ 第{}页完成，替换了{}个CMYK值", pageNum, pageReplacements);
            }
            
            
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
    
    


    private int processPageWithCmykReplacement(PdfPage sourcePage, PdfPage targetPage, 
                                              List<CmykMapping> mappingList) {
        try {
            log.info("🔧 开始处理页面CMYK值替换");
            
            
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
            
            
            String modifiedContent = replaceCmykValuesInContent(contentString, mappingList);
            
            
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            int replacements = countReplacements(contentString, modifiedContent);
            log.info("✅ 页面内容流处理完成，替换了 {} 个CMYK值", replacements);

            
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

            
            for (PdfName xobjName : xobjects.keySet()) {
                PdfObject xobjRef = xobjects.get(xobjName);
                PdfStream xobjStream = resolveToStream(xobjRef);

                if (xobjStream == null) {
                    log.debug("  跳过XObject '{}': 无法解析为Stream", xobjName);
                    continue;
                }

                
                PdfName subtype = xobjStream.getAsName(PdfName.Subtype);
                if (subtype == null || !PdfName.Form.equals(subtype)) {
                    log.debug("  跳过XObject '{}': 不是Form XObject (Subtype={})", xobjName, subtype);
                    continue;
                }

                log.info("  📄 处理Form XObject '{}'", xobjName);

                
                byte[] xobjBytes = xobjStream.getBytes();
                String xobjContent = new String(xobjBytes);

                log.debug("    原始内容长度: {} 字节", xobjBytes.length);

                
                String modifiedXobjContent = replaceCmykValuesInContent(xobjContent, mappingList);

                
                int xobjReplacements = countReplacements(xobjContent, modifiedXobjContent);
                if (xobjReplacements > 0) {
                    xobjStream.setData(modifiedXobjContent.getBytes());
                    log.info("    ✅ XObject '{}' 替换了 {} 个CMYK值", xobjName, xobjReplacements);
                    totalReplacements += xobjReplacements;
                } else {
                    log.debug("    XObject '{}' 没有需要替换的CMYK值", xobjName);
                }

                
                PdfDictionary xobjResources = xobjStream.getAsDictionary(PdfName.Resources);
                if (xobjResources != null && xobjResources.containsKey(PdfName.XObject)) {
                    log.info("    🔄 发现嵌套XObject，递归处理");
                    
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

    



    private String replaceCmykValuesInContent(String content, List<CmykMapping> mappingList) {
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
        
        log.info("🔍 开始扫描CMYK颜色操作符，映射表大小: {}", mappingList.size());
        log.info("📋 内容预览: {}", content.length() > 200 ? content.substring(0, 200) + "..." : content);
        
        while (matcher.find()) {
            try {
                
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                
                
                
                CmykMapping bestMapping = findBestCmykMatch(new float[]{c, m, y, k}, mappingList);
                
                if (bestMapping != null) {
                    
                    result.append(content, lastEnd, matcher.start());
                    
                    
                    float[] newCmyk = bestMapping.getTargetCmyk();
                    String replacement = String.format("%.6f %.6f %.6f %.6f %s", 
                        newCmyk[0], newCmyk[1], newCmyk[2], newCmyk[3], operator);
                    
                    result.append(replacement);
                    replacementCount++;
                    
                    log.info("✅ 成功替换CMYK: ({},{},{},{}) -> ({},{},{},{}) [{}]", 
                        c, m, y, k, newCmyk[0], newCmyk[1], newCmyk[2], newCmyk[3], 
                        bestMapping.getDescription());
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
        
        log.info("✓ CMYK值替换完成，共替换 {} 个颜色", replacementCount);
        return result.toString();
    }
    
    


    private CmykMapping findBestCmykMatch(float[] targetCmyk, List<CmykMapping> mappingList) {
        CmykMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (CmykMapping mapping : mappingList) {
            float[] sourceCmyk = mapping.getSourceCmyk();
            
            
            float distance = calculateCmykDistance(targetCmyk, sourceCmyk);
            
            
            
            
            
            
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
            
            
            PdfDictionary resources = sourceDict.getAsDictionary(PdfName.Resources);
            if (resources != null) {
                targetDict.put(PdfName.Resources, resources.copyTo(targetPage.getDocument()));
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
        
        return Math.abs(original.length() - modified.length()) / 20; 
    }
    
    



    public static CmykMapping createTestCmykMapping() {
        return new CmykMapping(
            new float[]{0.0f, 0.957f, 0.996f, 0.0f}, 
            new float[]{1.0f, 1.0f, 0.0f, 0.0f},     
            "测试CMYK替换",
            0.005f 
        );
    }
    
    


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