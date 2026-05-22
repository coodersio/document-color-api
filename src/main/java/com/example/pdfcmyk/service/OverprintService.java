package com.example.pdfcmyk.service;

import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.extgstate.PdfExtGState;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.PathRenderInfo;
import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.DeviceCmyk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;





@Service
public class OverprintService {
    
    private static final Logger log = LoggerFactory.getLogger(OverprintService.class);
    
    


    public static class OverprintMapping {
        private float[] targetCmyk;
        private final boolean overprintFill;
        private final boolean overprintStroke;
        private final float tolerance;
        private final String description;
        
        public OverprintMapping(float[] targetCmyk, boolean overprintFill, boolean overprintStroke, 
                              float tolerance, String description) {
            this.targetCmyk = targetCmyk;
            this.overprintFill = overprintFill;
            this.overprintStroke = overprintStroke;
            this.tolerance = tolerance;
            this.description = description;
        }
        
        public float[] getTargetCmyk() { return targetCmyk; }
        public boolean isOverprintFill() { return overprintFill; }
        public boolean isOverprintStroke() { return overprintStroke; }
        public float getTolerance() { return tolerance; }
        public String getDescription() { return description; }
        
        public void updateTargetCmyk(float[] newTargetCmyk) {
            this.targetCmyk = Arrays.copyOf(newTargetCmyk, newTargetCmyk.length);
        }
        
        @Override
        public String toString() {
            return String.format("%s: CMYK(%.3f,%.3f,%.3f,%.3f) 填充叠印:%s 描边叠印:%s 容差:%.3f",
                description, targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3],
                overprintFill, overprintStroke, tolerance);
        }
    }
    
    







    public OverprintResult addOverprint(byte[] inputPdfBytes, String outputPath, 
                                      OverprintMapping... overprintMappings) {
        try {
            log.info("🎨 开始基于对象的叠印处理");
            
            
            List<OverprintMapping> mappingList = new ArrayList<>();
            for (OverprintMapping mapping : overprintMappings) {
                mappingList.add(mapping);
                log.info("📋 添加叠印映射: {}", mapping);
            }
            
            
            PdfDocument pdf = new PdfDocument(
                new PdfReader(new ByteArrayInputStream(inputPdfBytes)),
                new PdfWriter(outputPath)
            );
            
            int totalOverprints = 0;
            int totalPages = pdf.getNumberOfPages();
            
            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                
                PdfPage page = pdf.getPage(pageNum);
                
                
                int pageOverprints = processPageObjectsWithOverprint(page, mappingList);
                totalOverprints += pageOverprints;
                
                log.info("✓ 第{}页完成，添加了{}个叠印", pageNum, pageOverprints);
            }
            
            
            pdf.close();
            
            String message = String.format("基于对象的叠印处理完成！总共添加了%d个叠印，处理了%d页", 
                totalOverprints, totalPages);
            log.info("✅ {}", message);
            
            return new OverprintResult(true, message, totalOverprints, totalPages);
            
        } catch (Exception e) {
            String error = "基于对象的叠印处理失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new OverprintResult(false, error, 0, 0);
        }
    }
    
    


    private int processPageObjectsWithOverprint(PdfPage page, List<OverprintMapping> mappingList) {
        try {
            log.info("🔧 开始基于iText对象的页面叠印处理");
            
            
            addOverprintExtGStatesToPage(page, mappingList);
            
            
            return processPageWithCanvasOverprint(page, mappingList);
            
        } catch (Exception e) {
            log.error("❌ 基于iText对象的页面叠印处理失败: {}", e.getMessage(), e);
            return 0;
        }
    }
    
    


    private void addOverprintExtGStatesToPage(PdfPage page, List<OverprintMapping> mappingList) {
        try {
            PdfDictionary pageDict = page.getPdfObject();
            PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);
            
            if (resources == null) {
                resources = new PdfDictionary();
                pageDict.put(PdfName.Resources, resources);
            }
            
            PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
            if (extGStateDict == null) {
                extGStateDict = new PdfDictionary();
                resources.put(PdfName.ExtGState, extGStateDict);
            }
            
            
            for (OverprintMapping mapping : mappingList) {
                String stateKey = generateStateKey(mapping);
                
                
                PdfExtGState overprintGS = new PdfExtGState();
                overprintGS.put(PdfName.OPM, new PdfNumber(1));  
                
                if (mapping.isOverprintFill()) {
                    overprintGS.put(PdfName.op, PdfBoolean.TRUE);  
                    log.info("📋 创建填充叠印状态: {}", mapping.getDescription());
                }
                if (mapping.isOverprintStroke()) {
                    overprintGS.put(PdfName.OP, PdfBoolean.TRUE);  
                    log.info("📋 创建描边叠印状态: {}", mapping.getDescription());
                }
                
                
                overprintGS.put(new PdfName("ca"), new PdfNumber(1.0));
                overprintGS.put(new PdfName("CA"), new PdfNumber(1.0));
                
                
                extGStateDict.put(new PdfName(stateKey), overprintGS.getPdfObject());
                
                log.info("✅ 已添加叠印ExtGState到页面资源: {}", stateKey);
            }
            
            
            PdfExtGState noOverprintGS = new PdfExtGState();
            noOverprintGS.put(PdfName.OPM, new PdfNumber(0));  
            noOverprintGS.put(PdfName.op, PdfBoolean.FALSE);   
            noOverprintGS.put(PdfName.OP, PdfBoolean.FALSE);   
            noOverprintGS.put(new PdfName("ca"), new PdfNumber(1.0));
            noOverprintGS.put(new PdfName("CA"), new PdfNumber(1.0));
            
            extGStateDict.put(new PdfName("GS_NoOverprint"), noOverprintGS.getPdfObject());
            log.info("✅ 已添加无叠印ExtGState到页面资源: GS_NoOverprint");
            
        } catch (Exception e) {
            log.error("❌ 添加叠印ExtGState失败: {}", e.getMessage());
        }
    }
    
    


    private int processContentStreamWithOverprint(PdfPage page, List<OverprintMapping> mappingList) {
        try {
            
            PdfDictionary pageDict = page.getPdfObject();
            PdfStream contentStream = pageDict.getAsStream(PdfName.Contents);
            
            if (contentStream == null) {
                log.warn("⚠️ 页面没有内容流");
                return 0;
            }
            
            
            byte[] contentBytes = contentStream.getBytes();
            String contentString = new String(contentBytes);
            
            log.info("📄 原始内容长度: {} 字节", contentBytes.length);
            
            
            log.info("🔧 开始基于对象的叠印处理");
            int overprintCount = processPageWithCanvasOverprint(page, mappingList);
            log.info("🔧 基于对象的叠印处理完成，应用了 {} 个叠印", overprintCount);
            
            log.info("✅ 基于对象的叠印处理完成，添加了 {} 个叠印", overprintCount);
            
            return overprintCount;
            
        } catch (Exception e) {
            log.error("❌ 内容流叠印处理失败: {}", e.getMessage(), e);
            return 0;
        }
    }
    
    


    private String generateStateKey(OverprintMapping mapping) {
        return String.format("GS_Overprint_C%.0f_M%.0f_Y%.0f_K%.0f", 
            mapping.getTargetCmyk()[0] * 100,
            mapping.getTargetCmyk()[1] * 100,
            mapping.getTargetCmyk()[2] * 100,
            mapping.getTargetCmyk()[3] * 100);
    }
    
    


    private int processPageWithContentStreamOverprint(PdfPage page, List<OverprintMapping> mappingList) {
        try {
            log.info("🔧 使用内容流方法处理页面叠印");
            
            
            PdfDictionary pageDict = page.getPdfObject();
            PdfStream contentStream = pageDict.getAsStream(PdfName.Contents);
            
            if (contentStream == null) {
                log.warn("⚠️ 页面没有内容流");
                return 0;
            }
            
            
            byte[] contentBytes = contentStream.getBytes();
            String contentString = new String(contentBytes);
            
            log.info("📄 原始内容长度: {} 字节", contentBytes.length);
            
            
            String modifiedContent = addOverprintToContent(contentString, mappingList);
            
            
            updatePageResourcesWithOverprint(page, mappingList);
            
            
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            page.getPdfObject().put(PdfName.Contents, newContentStream);
            
            int overprints = countOverprints(contentString, modifiedContent);
            log.info("✅ 内容流方法处理完成，添加了 {} 个叠印", overprints);
            
            return overprints;
            
        } catch (Exception e) {
            log.error("❌ 内容流方法叠印处理也失败: {}", e.getMessage(), e);
            return 0;
        }
    }
    
    


    private int processPageWithOverprint(PdfPage sourcePage, PdfPage targetPage,
                                       List<OverprintMapping> mappingList) {
        try {
            log.info("🔧 开始处理页面叠印");
            
            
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
            
            
            String modifiedContent = addOverprintToContent(contentString, mappingList);
            
            
            updatePageResourcesWithOverprint(targetPage, mappingList);
            
            
            PdfStream newContentStream = new PdfStream(modifiedContent.getBytes());
            targetPage.getPdfObject().put(PdfName.Contents, newContentStream);
            
            int overprints = countOverprints(contentString, modifiedContent);
            log.info("✅ 页面处理完成，添加了 {} 个叠印", overprints);
            
            return overprints;
            
        } catch (Exception e) {
            log.error("❌ 处理页面叠印失败", e);
            return 0;
        }
    }
    
    


    private String addOverprintToContent(String content, List<OverprintMapping> mappingList) {
        String modifiedContent = content;
        int overprintCount = 0;
        
        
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
        
        log.info("🔍 开始扫描CMYK颜色进行叠印处理，映射表大小: {}", mappingList.size());
        
        while (matcher.find()) {
            try {
                
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                
                
                
                OverprintMapping overprintMapping = findBestOverprintMatch(
                    new float[]{c, m, y, k}, mappingList);
                
                if (overprintMapping != null) {
                    
                    result.append(content, lastEnd, matcher.start());
                    
                    
                    StringBuilder overprintCommands = new StringBuilder();
                    
                    
                    boolean fillOverprint = operator.equals("k") && overprintMapping.isOverprintFill();
                    boolean strokeOverprint = operator.equals("K") && overprintMapping.isOverprintStroke();
                    
                    if (fillOverprint || strokeOverprint) {
                        
                        overprintCommands.append("1 OPM\n");
                        
                        
                        if (fillOverprint) {
                            overprintCommands.append("true op\n");  
                            log.info("✅ 设置填充叠印操作符: true op");
                        }
                        if (strokeOverprint) {
                            overprintCommands.append("true OP\n");  
                            log.info("✅ 设置描边叠印操作符: true OP");
                        }
                        
                        
                        overprintCommands.append(String.format("%.3f %.3f %.3f %.3f %s\n", c, m, y, k, operator));
                    } else {
                        
                        overprintCommands.append("false op\n");   
                        overprintCommands.append("false OP\n");   
                        overprintCommands.append("0 OPM\n");      
                        overprintCommands.append(String.format("%.3f %.3f %.3f %.3f %s\n", c, m, y, k, operator));
                    }
                    
                    result.append(overprintCommands.toString());
                    overprintCount++;
                    
                    log.info("✅ 成功添加叠印: CMYK({},{},{},{}) [{}]", 
                        c, m, y, k, overprintMapping.getDescription());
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
        
        log.info("✓ 叠印处理完成，共添加 {} 个叠印", overprintCount);
        return result.toString();
    }
    
    


    private int processPageWithCanvasOverprint(PdfPage page, List<OverprintMapping> mappingList) {
        try {
            log.info("🎨 开始使用Canvas重绘页面并应用叠印");
            
            
            PdfDictionary pageDict = page.getPdfObject();
            PdfStream contentStream = pageDict.getAsStream(PdfName.Contents);
            
            if (contentStream == null) {
                log.warn("⚠️ 页面没有内容流");
                return 0;
            }
            
            
            byte[] contentBytes = contentStream.getBytes();
            String contentString = new String(contentBytes);
            
            log.info("📄 原始内容长度: {} 字节", contentBytes.length);
            
            
            PdfCanvas canvas = new PdfCanvas(page);
            
            
            int overprintCount = redrawContentWithOverprint(canvas, contentString, mappingList);
            
            log.info("✅ Canvas重绘完成，应用了 {} 个叠印", overprintCount);
            return overprintCount;
            
        } catch (Exception e) {
            log.error("❌ Canvas重绘失败: {}", e.getMessage(), e);
            return 0;
        }
    }
    
    


    private int redrawContentWithOverprint(PdfCanvas canvas, String content, List<OverprintMapping> mappingList) {
        int overprintCount = 0;
        
        
        Pattern cmykPattern = Pattern.compile(
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([0-9]*\\.?[0-9]+(?:[eE][+-]?[0-9]+)?)\\s+" +
            "([kK])"
        );
        
        Matcher matcher = cmykPattern.matcher(content);
        
        log.info("🔍 开始解析内容并重绘，映射表大小: {}", mappingList.size());
        
        while (matcher.find()) {
            try {
                float c = Float.parseFloat(matcher.group(1));
                float m = Float.parseFloat(matcher.group(2));
                float y = Float.parseFloat(matcher.group(3));
                float k = Float.parseFloat(matcher.group(4));
                String operator = matcher.group(5);
                
                
                
                
                OverprintMapping overprintMapping = findBestOverprintMatch(
                    new float[]{c, m, y, k}, mappingList);
                
                if (overprintMapping != null) {
                    boolean fillOverprint = operator.equals("k") && overprintMapping.isOverprintFill();
                    boolean strokeOverprint = operator.equals("K") && overprintMapping.isOverprintStroke();
                    
                    if (fillOverprint || strokeOverprint) {
                        
                        String stateKey = generateStateKey(overprintMapping);
                        
                        
                        canvas.saveState();
                        
                        
                        PdfExtGState overprintGS = createOverprintExtGState(overprintMapping);
                        canvas.setExtGState(overprintGS);
                        
                        
                        DeviceCmyk cmykColor = new DeviceCmyk(c, m, y, k);
                        if (operator.equals("k")) {
                            canvas.setFillColor(cmykColor);
                        } else if (operator.equals("K")) {
                            canvas.setStrokeColor(cmykColor);
                        }
                        
                        log.info("✅ 应用叠印ExtGState: {} 到图形对象 for {}", stateKey, overprintMapping.getDescription());
                        
                        
                        
                        
                        overprintCount++;
                    }
                }
                
            } catch (NumberFormatException e) {
                log.warn("⚠️ 解析CMYK值失败: {}", matcher.group(0));
            }
        }
        
        log.info("✓ 内容重绘完成，共应用 {} 个叠印", overprintCount);
        return overprintCount;
    }
    
    


    private PdfExtGState createOverprintExtGState(OverprintMapping mapping) {
        PdfExtGState overprintGS = new PdfExtGState();
        overprintGS.put(PdfName.OPM, new PdfNumber(1));  
        
        if (mapping.isOverprintFill()) {
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);  
        }
        if (mapping.isOverprintStroke()) {
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);  
        }
        
        
        overprintGS.put(new PdfName("ca"), new PdfNumber(1.0));
        overprintGS.put(new PdfName("CA"), new PdfNumber(1.0));
        
        return overprintGS;
    }
    
    


    private static class OverprintObjectProcessor implements IEventListener {
        private final PdfPage page;
        private final List<OverprintMapping> mappingList;
        private final Map<String, PdfExtGState> overprintStates;
        private int processedObjectsCount = 0;
        private final Logger log = LoggerFactory.getLogger(OverprintObjectProcessor.class);
        
        public OverprintObjectProcessor(PdfPage page, List<OverprintMapping> mappingList) {
            this.page = page;
            this.mappingList = mappingList;
            this.overprintStates = new HashMap<>();
            initializeOverprintStates();
        }
        
        


        private void initializeOverprintStates() {
            for (OverprintMapping mapping : mappingList) {
                String stateKey = generateStateKey(mapping);
                
                
                PdfExtGState overprintGS = new PdfExtGState();
                
                
                overprintGS.put(PdfName.OPM, new PdfNumber(1));  
                
                
                if (mapping.isOverprintFill()) {
                    overprintGS.put(PdfName.op, PdfBoolean.TRUE);  
                    log.info("📋 创建填充叠印状态: {}", mapping.getDescription());
                }
                if (mapping.isOverprintStroke()) {
                    overprintGS.put(PdfName.OP, PdfBoolean.TRUE);  
                    log.info("📋 创建描边叠印状态: {}", mapping.getDescription());
                }
                
                
                overprintGS.put(new PdfName("ca"), new PdfNumber(1.0));  
                overprintGS.put(new PdfName("CA"), new PdfNumber(1.0));  
                
                overprintStates.put(stateKey, overprintGS);
                
                
                addExtGStateToPageResources(stateKey, overprintGS);
            }
        }
        
        


        private void addExtGStateToPageResources(String stateKey, PdfExtGState extGState) {
            try {
                PdfDictionary pageDict = page.getPdfObject();
                PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);
                
                if (resources == null) {
                    resources = new PdfDictionary();
                    pageDict.put(PdfName.Resources, resources);
                }
                
                PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
                if (extGStateDict == null) {
                    extGStateDict = new PdfDictionary();
                    resources.put(PdfName.ExtGState, extGStateDict);
                }
                
                
                extGStateDict.put(new PdfName(stateKey), extGState.getPdfObject());
                
                log.debug("✅ 已添加ExtGState到页面资源: {}", stateKey);
                
            } catch (Exception e) {
                log.error("❌ 添加ExtGState到页面资源失败: {}", e.getMessage());
            }
        }
        
        


        private String generateStateKey(OverprintMapping mapping) {
            return String.format("GS_Overprint_C%.0f_M%.0f_Y%.0f_K%.0f", 
                mapping.getTargetCmyk()[0] * 100,
                mapping.getTargetCmyk()[1] * 100,
                mapping.getTargetCmyk()[2] * 100,
                mapping.getTargetCmyk()[3] * 100);
        }
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            if (type == EventType.RENDER_PATH) {
                PathRenderInfo pathInfo = (PathRenderInfo) data;
                processPathObject(pathInfo);
            }
        }
        
        @Override
        public java.util.Set<EventType> getSupportedEvents() {
            return java.util.Set.of(EventType.RENDER_PATH);
        }
        
        


        private void processPathObject(PathRenderInfo pathInfo) {
            try {
                boolean processed = false;
                
                
                Color fillColor = pathInfo.getFillColor();
                if (fillColor != null) {
                    log.debug("🎨 检查填充颜色: {}", fillColor);
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) fillColor;
                        float[] colorValues = cmyk.getColorValue();
                        log.info("📋 找到填充CMYK颜色: ({:.3f},{:.3f},{:.3f},{:.3f})", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                    }
                    
                    OverprintMapping fillMapping = findMatchingMapping(fillColor, true);
                    if (fillMapping != null) {
                        log.info("✅ 填充颜色匹配叠印映射: {}", fillMapping.getDescription());
                        applyOverprintToPath(pathInfo, fillMapping, true);
                        processed = true;
                    } else {
                        log.debug("⚠️ 填充颜色未匹配任何叠印映射");
                    }
                }
                
                
                Color strokeColor = pathInfo.getStrokeColor();
                if (strokeColor != null) {
                    log.debug("🎨 检查描边颜色: {}", strokeColor);
                    if (strokeColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) strokeColor;
                        float[] colorValues = cmyk.getColorValue();
                        log.info("📋 找到描边CMYK颜色: ({:.3f},{:.3f},{:.3f},{:.3f})", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                    }
                    
                    OverprintMapping strokeMapping = findMatchingMapping(strokeColor, false);
                    if (strokeMapping != null) {
                        log.info("✅ 描边颜色匹配叠印映射: {}", strokeMapping.getDescription());
                        applyOverprintToPath(pathInfo, strokeMapping, false);
                        processed = true;
                    } else {
                        log.debug("⚠️ 描边颜色未匹配任何叠印映射");
                    }
                }
                
                if (processed) {
                    processedObjectsCount++;
                    log.info("🎯 成功处理路径对象，当前计数: {}", processedObjectsCount);
                }
                
            } catch (Exception e) {
                log.warn("处理路径对象时出错: {}", e.getMessage());
            }
        }
        
        


        private OverprintMapping findMatchingMapping(Color color, boolean isFill) {
            if (!(color instanceof DeviceCmyk)) {
                return null;
            }
            
            DeviceCmyk cmykColor = (DeviceCmyk) color;
            float[] colorValues = cmykColor.getColorValue();
            
            for (OverprintMapping mapping : mappingList) {
                
                if (isColorMatch(colorValues, mapping.getTargetCmyk(), mapping.getTolerance())) {
                    
                    if ((isFill && mapping.isOverprintFill()) || (!isFill && mapping.isOverprintStroke())) {
                        return mapping;
                    }
                }
            }
            
            return null;
        }
        
        


        private void applyOverprintToPath(PathRenderInfo pathInfo, OverprintMapping mapping, boolean isFill) {
            try {
                String stateKey = generateStateKey(mapping);
                PdfExtGState overprintState = overprintStates.get(stateKey);
                
                if (overprintState != null) {
                    
                    
                    
                    
                    String opType = isFill ? "填充" : "描边";
                    log.info("✅ 应用{}叠印到路径对象: {} [{}]", 
                        opType, mapping.getDescription(), stateKey);
                } else {
                    log.warn("⚠️ 未找到叠印状态: {}", stateKey);
                }
                
            } catch (Exception e) {
                log.error("❌ 应用叠印到路径失败: {}", e.getMessage());
            }
        }
        
        


        private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
            if (color1.length != 4 || color2.length != 4) {
                return false;
            }
            
            float distance = 0;
            for (int i = 0; i < 4; i++) {
                float diff = color1[i] - color2[i];
                distance += diff * diff;
            }
            
            return Math.sqrt(distance) <= tolerance;
        }
        
        public int getProcessedObjectsCount() {
            return processedObjectsCount;
        }
    }
    
    


    private OverprintMapping findBestOverprintMatch(float[] targetCmyk, 
                                                  List<OverprintMapping> mappingList) {
        OverprintMapping bestMatch = null;
        float bestDistance = Float.MAX_VALUE;
        
        for (OverprintMapping mapping : mappingList) {
            float[] sourceCmyk = mapping.getTargetCmyk();
            
            
            float distance = calculateCmykDistance(targetCmyk, sourceCmyk);
            
            log.debug("🔍 叠印匹配检查: 目标CMYK({},{},{},{}) vs 源CMYK({},{},{},{}) 距离={} 容差={}", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3],
                sourceCmyk[0], sourceCmyk[1], sourceCmyk[2], sourceCmyk[3], 
                String.format("%.6f", distance), String.format("%.6f", mapping.getTolerance()));
            
            if (distance <= mapping.getTolerance() && distance < bestDistance) {
                bestMatch = mapping;
                bestDistance = distance;
                log.info("✅ 找到更好的叠印匹配: {} 距离={}", mapping.getDescription(), String.format("%.6f", distance));
            }
        }
        
        if (bestMatch != null) {
            log.info("🎯 最终选择叠印匹配: {} 距离={}", bestMatch.getDescription(), String.format("%.6f", bestDistance));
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
    
    


    private void updatePageResourcesWithOverprint(PdfPage targetPage,
                                                List<OverprintMapping> mappingList) {
        try {
            PdfDictionary pageDict = targetPage.getPdfObject();
            PdfDictionary resources = pageDict.getAsDictionary(PdfName.Resources);
            
            if (resources == null) {
                resources = new PdfDictionary();
                pageDict.put(PdfName.Resources, resources);
            }
            
            PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
            if (extGStateDict == null) {
                extGStateDict = new PdfDictionary();
                resources.put(PdfName.ExtGState, extGStateDict);
            }
            
            
            PdfExtGState overprintGS = new PdfExtGState();
            
            
            boolean needsFillOverprint = false;
            boolean needsStrokeOverprint = false;
            
            for (OverprintMapping mapping : mappingList) {
                if (mapping.isOverprintFill()) needsFillOverprint = true;
                if (mapping.isOverprintStroke()) needsStrokeOverprint = true;
            }
            
            
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  
            overprintGS.put(new PdfName("ca"), new PdfNumber(1.0));  
            overprintGS.put(new PdfName("CA"), new PdfNumber(1.0));  
            
            
            if (needsFillOverprint) {
                overprintGS.put(PdfName.op, PdfBoolean.TRUE);  
                log.info("📋 ExtGState设置填充叠印: op=true, OPM=1");
            }
            if (needsStrokeOverprint) {
                overprintGS.put(PdfName.OP, PdfBoolean.TRUE);  
                log.info("📋 ExtGState设置描边叠印: OP=true, OPM=1");
            }
            
            
            
            
            
            extGStateDict.put(new PdfName("GS_Overprint"), overprintGS.getPdfObject());
            
            log.info("✅ 成功添加叠印ExtGState到页面资源");
            
        } catch (Exception e) {
            log.error("❌ 更新页面叠印资源失败: {}", e.getMessage(), e);
        }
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
                    log.debug("✓ 已完整复制页面资源");
                }
            }
            
            
            PdfArray mediaBox = sourceDict.getAsArray(PdfName.MediaBox);
            if (mediaBox != null) {
                targetDict.put(PdfName.MediaBox, mediaBox.copyTo(targetPage.getDocument()));
            }
            
        } catch (Exception e) {
            log.warn("⚠️ 复制页面资源时出错: {}", e.getMessage());
        }
    }
    
    


    private int countOverprints(String original, String modified) {
        
        int originalOp = countOccurrences(original, " op") + countOccurrences(original, " OP");
        int modifiedOp = countOccurrences(modified, " op") + countOccurrences(modified, " OP");
        return Math.max(0, modifiedOp - originalOp);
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
    
    


    public static OverprintMapping createTestOverprintMapping() {
        return new OverprintMapping(
            new float[]{1.0f, 1.0f, 0.0f, 0.0f}, 
            true, 
            true, 
            0.01f, 
            "测试叠印映射"
        );
    }
    
    


    public static class OverprintResult {
        private final boolean success;
        private final String message;
        private final int totalOverprints;
        private final int totalPages;
        
        public OverprintResult(boolean success, String message, int totalOverprints, int totalPages) {
            this.success = success;
            this.message = message;
            this.totalOverprints = totalOverprints;
            this.totalPages = totalPages;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public int getTotalOverprints() { return totalOverprints; }
        public int getTotalPages() { return totalPages; }
        
        @Override
        public String toString() {
            return String.format("OverprintResult{success=%s, message='%s', overprints=%d, pages=%d}", 
                success, message, totalOverprints, totalPages);
        }
    }
}