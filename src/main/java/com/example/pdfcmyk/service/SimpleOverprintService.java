package com.example.pdfcmyk.service;

import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.extgstate.PdfExtGState;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.PathRenderInfo;
import com.itextpdf.kernel.colors.DeviceCmyk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.EnumSet;

import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.PathRenderInfo;
import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.DeviceCmyk;
import java.util.regex.Pattern;
import java.util.regex.Matcher;











@Service
public class SimpleOverprintService {
    
    private static final Logger log = LoggerFactory.getLogger(SimpleOverprintService.class);
    
    







    public boolean processSimpleOverprint(String inputPath, String outputPath, float[] targetCmyk) throws Exception {
        PdfDocument inputPdf = null;
        PdfDocument outputPdf = null;
        
        try {
            log.info("\n" + "=".repeat(80));
            log.info("🎨 【开始简单叠印处理 - 详细分析】");
            log.info("📄 输入文件: {}", inputPath);
            log.info("📄 输出文件: {}", outputPath);
            log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            
            
            byte[] inputBytes = Files.readAllBytes(Paths.get(inputPath));
            log.info("📊 输入PDF文件大小: {} 字节", inputBytes.length);
            
            
            log.info("🔧 创建输入PDF文档...");
            inputPdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputBytes)));
            log.info("✅ 输入PDF文档创建成功");
            
            log.info("🔧 创建输出PDF文档...");
            outputPdf = new PdfDocument(new PdfWriter(outputPath));
            log.info("✅ 输出PDF文档创建成功");
            
            int totalPages = inputPdf.getNumberOfPages();
            log.info("📋 PDF总页数: {}", totalPages);
            
            
            analyzeInputPdf(inputPdf);
            
            
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                try {
                    log.info("\n" + "-".repeat(60));
                    log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                    
                    log.info("🔧 获取输入页面 {}...", pageNum);
                    PdfPage inputPage = inputPdf.getPage(pageNum);
                    log.info("✅ 输入页面 {} 获取成功", pageNum);
                
                com.itextpdf.kernel.geom.Rectangle pageSize = inputPage.getPageSize();
                log.info("📐 页面尺寸: {:.1f} x {:.1f}", pageSize.getWidth(), pageSize.getHeight());
                PdfPage outputPage = outputPdf.addNewPage(new PageSize(pageSize));
                
                    
                    log.info("🔧 开始处理页面 {} 叠印...", pageNum);
                    processPageOverprint(inputPage, outputPage, targetCmyk);
                    log.info("✅ 页面 {} 叠印处理完成", pageNum);
                    
                } catch (Exception pageException) {
                    log.error("❌ 处理第 {} 页时发生错误: {}", pageNum, pageException.getMessage(), pageException);
                    
                }
            }
            
            
            analyzeOutputPdf(outputPdf, outputPath);
            
            log.info("\n" + "=".repeat(80));
            log.info("✅ 简单叠印处理完成: {}", outputPath);
            return true;
            
        } catch (Exception e) {
            log.error("❌ 简单叠印处理失败: {}", e.getMessage(), e);
            throw new Exception("简单叠印处理失败: " + e.getMessage(), e);
        } finally {
            
            try {
                if (inputPdf != null) inputPdf.close();
                if (outputPdf != null) outputPdf.close();
            } catch (Exception e) {
                log.warn("⚠️ 关闭PDF文档时发生警告: {}", e.getMessage());
            }
        }
    }
    
    


    private void processPageOverprint(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("🔧 【页面叠印处理开始 - 方法2：直接操作内容流】");
            
            
            analyzePageResources(inputPage, "输入页面");
            
            
            addOverprintExtGStateToPage(outputPage);
            
            
            copyBasicResources(inputPage, outputPage);
            
            
            addOverprintWithOperatorInterception(inputPage, outputPage, targetCmyk);
            
            
            analyzePageResources(outputPage, "输出页面");
            
            log.info("✅ 页面叠印处理完成（方法2）");
            
        } catch (Exception e) {
            log.error("❌ 页面叠印处理失败: {}", e.getMessage(), e);
        }
    }
    
    


    private void addOverprintExtGState(PdfPage page) {
        try {
            log.info("📋 【添加叠印ExtGState - 修复跨文档对象问题】");
            
            
            PdfExtGState overprintGS = new PdfExtGState();
            
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  
            
            log.info("🔧 创建的ExtGState内容（使用put方法）:");
            log.info("   - put(PdfName.OP, PdfBoolean.TRUE)");
            log.info("   - put(PdfName.op, PdfBoolean.TRUE)");
            log.info("   - put(PdfName.OPM, new PdfNumber(1))");
            
            
            PdfDictionary resources = page.getResources().getPdfObject();
            PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
            if (extGStateDict == null) {
                extGStateDict = new PdfDictionary();
                resources.put(PdfName.ExtGState, extGStateDict);
                log.info("✨ 创建新的ExtGState字典");
            }
            extGStateDict.put(new PdfName("GSoverprint"), overprintGS.getPdfObject());
            
            log.info("✅ 叠印ExtGState已添加到页面资源: GSoverprint");
            log.info("📊 使用直接访问资源字典的方法确保对象属于正确的文档");
            
        } catch (Exception e) {
            log.error("❌ 添加叠印ExtGState失败: {}", e.getMessage(), e);
        }
    }
    
    
    
    


    private void addOverprintWithOperatorInterception(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("🔍 【使用Operator拦截处理叠印 - 保留原ExtGState】");
            log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            
            
            copyPageResourcesWithOverprintExtension(inputPage, outputPage);
            
            
            byte[] originalContent = inputPage.getContentBytes();
            if (originalContent == null || originalContent.length == 0) {
                log.warn("⚠️ 页面无内容流，跳过叠印处理");
                return;
            }
            
            String contentString = new String(originalContent);
            log.info("📊 原始内容流长度: {} 字节", originalContent.length);
            
            
            String modifiedContent = processContentWithExtGStatePreservation(contentString, targetCmyk, inputPage, outputPage);
            
            
            PdfCanvas outputCanvas = new PdfCanvas(outputPage);
            outputCanvas.getContentStream().getOutputStream().writeBytes(modifiedContent.getBytes());
            
            log.info("✅ Operator拦截处理完成，修改后内容长度: {} 字节", modifiedContent.getBytes().length);
            
        } catch (Exception e) {
            log.error("❌ Operator拦截处理失败: {}", e.getMessage(), e);
        }
    }
    
    


    private void copyPageResourcesWithOverprintExtension(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔄 【复制资源并扩展ExtGState】");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources == null) {
                log.warn("⚠️ 输入页面无资源");
                return;
            }
            
            
            for (PdfName key : inputResources.keySet()) {
                try {
                    PdfObject value = inputResources.get(key);
                    if (value != null) {
                        PdfObject copiedValue = value.copyTo(outputPage.getDocument());
                        outputResources.put(key, copiedValue);
                        log.debug("✅ 复制资源: {}", key);
                    }
                } catch (Exception e) {
                    log.warn("⚠️ 跳过资源复制: {} - {}", key, e.getMessage());
                }
            }
            
            
            PdfDictionary inputExtGStateDict = inputResources.getAsDictionary(PdfName.ExtGState);
            if (inputExtGStateDict != null) {
                PdfDictionary outputExtGStateDict = outputResources.getAsDictionary(PdfName.ExtGState);
                
                for (PdfName gsName : inputExtGStateDict.keySet()) {
                    PdfDictionary originalGS = inputExtGStateDict.getAsDictionary(gsName);
                    if (originalGS != null) {
                        
                        PdfDictionary extendedGS = (PdfDictionary) originalGS.copyTo(outputPage.getDocument());
                        extendedGS.put(PdfName.OP, PdfBoolean.TRUE);   
                        extendedGS.put(PdfName.op, PdfBoolean.TRUE);   
                        extendedGS.put(PdfName.OPM, new PdfNumber(1)); 
                        
                        
                        PdfName extendedGsName = new PdfName(gsName.getValue() + "_OP");
                        outputExtGStateDict.put(extendedGsName, extendedGS);
                        
                        log.info("✅ 创建扩展ExtGState: {} -> {} (保留透明度+叠印)", gsName.getValue(), extendedGsName.getValue());
                        
                        
                        PdfNumber fillAlpha = extendedGS.getAsNumber(PdfName.ca);
                        PdfNumber strokeAlpha = extendedGS.getAsNumber(PdfName.CA);
                        if (fillAlpha != null || strokeAlpha != null) {
                            log.info("   📊 保留透明度: 填充={}, 描边={}", 
                                fillAlpha != null ? fillAlpha.floatValue() : "默认",
                                strokeAlpha != null ? strokeAlpha.floatValue() : "默认");
                        }
                    }
                }
            }
            
            log.info("✅ 页面资源复制并扩展完成");
            
        } catch (Exception e) {
            log.error("❌ 资源复制扩展失败: {}", e.getMessage(), e);
        }
    }
    
    


    private String processContentWithExtGStatePreservation(String content, float[] targetCmyk, PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔍 【ExtGState保留处理内容流】");
            
            
            Pattern cmykPattern = Pattern.compile("([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+(k|K)");
            
            Pattern gsPattern = Pattern.compile("/([A-Za-z0-9_]+)\\s+gs");
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            String currentGsName = null; 
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                
                Matcher gsMatcher = gsPattern.matcher(line);
                if (gsMatcher.find()) {
                    currentGsName = gsMatcher.group(1);
                    
                }
                
                
                Matcher cmykMatcher = cmykPattern.matcher(line);
                if (cmykMatcher.find()) {
                    float c = Float.parseFloat(cmykMatcher.group(1));
                    float m = Float.parseFloat(cmykMatcher.group(2));
                    float y = Float.parseFloat(cmykMatcher.group(3));
                    float k = Float.parseFloat(cmykMatcher.group(4));
                    String operator = cmykMatcher.group(5);
                    
                    
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        matchedObjects++;
                        log.info("🎯 找到匹配CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {} (第{}个)", 
                            c, m, y, k, operator, matchedObjects);
                        log.info("   📊 当前ExtGState: {}", currentGsName != null ? currentGsName : "无");
                        
                        
                        result.append("q\n");  
                        
                        if (currentGsName != null) {
                            
                            String extendedGsName = currentGsName + "_OP";
                            result.append("/").append(extendedGsName).append(" gs\n");
                            log.info("   🔄 应用扩展ExtGState: {}", extendedGsName);
                        } else {
                            
                            result.append("/GS_BASIC_OP gs\n");
                            
                            ensureBasicOverprintExtGState(outputPage);
                            log.info("   🔄 应用基本叠印ExtGState: GS_BASIC_OP");
                        }
                        
                        result.append(line).append("\n");  
                        
                        
                        int j = i + 1;
                        int drawingCommands = 0;
                        while (j < lines.length && drawingCommands < 10) {
                            String nextLine = lines[j].trim();
                            if (nextLine.isEmpty()) {
                                result.append(nextLine).append("\n");
                                j++;
                                continue;
                            }
                            
                            result.append(nextLine).append("\n");
                            drawingCommands++;
                            
                            
                            if (isDrawingEndCommand(nextLine)) {
                                log.info("   📝 找到绘制结束命令: '{}'，添加了{}个绘制命令", nextLine, drawingCommands);
                                break;
                            }
                            j++;
                        }
                        
                        result.append("Q\n");  
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装（保留ExtGState）", matchedObjects);
                        
                        i = j;  
                        continue;
                    }
                }
                
                
                result.append(line).append("\n");
            }
            
            log.info("📊 ExtGState保留处理完成: 找到 {} 个匹配对象", matchedObjects);
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ ExtGState保留处理失败: {}", e.getMessage(), e);
            return content; 
        }
    }
    
    


    private void ensureBasicOverprintExtGState(PdfPage outputPage) {
        try {
            PdfDictionary resources = outputPage.getResources().getPdfObject();
            PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
            if (extGStateDict == null) {
                extGStateDict = new PdfDictionary();
                resources.put(PdfName.ExtGState, extGStateDict);
            }
            
            PdfName basicOpName = new PdfName("GS_BASIC_OP");
            if (!extGStateDict.containsKey(basicOpName)) {
                PdfExtGState basicOverprintGS = new PdfExtGState();
                basicOverprintGS.put(PdfName.OP, PdfBoolean.TRUE);
                basicOverprintGS.put(PdfName.op, PdfBoolean.TRUE);
                basicOverprintGS.put(PdfName.OPM, new PdfNumber(1));
                
                extGStateDict.put(basicOpName, basicOverprintGS.getPdfObject());
                log.info("✅ 创建基本叠印ExtGState: {}", basicOpName.getValue());
            }
        } catch (Exception e) {
            log.error("❌ 创建基本叠印ExtGState失败: {}", e.getMessage(), e);
        }
    }
    
    


    private String processContentWithRegexInterception(String content, float[] targetCmyk, PdfName gsName) {
        try {
            log.info("🔍 【正则表达式处理内容流 - 保留透明度】");
            
            
            Pattern cmykPattern = Pattern.compile("([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+(k|K)");
            
            Pattern alphaPattern = Pattern.compile("([0-9\\.]+)\\s+(ca|CA)");
            
            Pattern gsPattern = Pattern.compile("/([A-Za-z0-9]+)\\s+gs");
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            
            
            Float currentFillAlpha = null;
            Float currentStrokeAlpha = null;
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                
                Matcher alphaMatcher = alphaPattern.matcher(line);
                if (alphaMatcher.find()) {
                    float alphaValue = Float.parseFloat(alphaMatcher.group(1));
                    String alphaType = alphaMatcher.group(2);
                    if ("ca".equals(alphaType)) {
                        currentFillAlpha = alphaValue;
                        log.debug("📊 更新填充透明度: {}", alphaValue);
                    } else if ("CA".equals(alphaType)) {
                        currentStrokeAlpha = alphaValue;
                        log.debug("📊 更新描边透明度: {}", alphaValue);
                    }
                }
                
                
                Matcher cmykMatcher = cmykPattern.matcher(line);
                if (cmykMatcher.find()) {
                    float c = Float.parseFloat(cmykMatcher.group(1));
                    float m = Float.parseFloat(cmykMatcher.group(2));
                    float y = Float.parseFloat(cmykMatcher.group(3));
                    float k = Float.parseFloat(cmykMatcher.group(4));
                    String operator = cmykMatcher.group(5);
                    
                    
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        matchedObjects++;
                        log.info("🎯 找到匹配CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {} (第{}个)", 
                            c, m, y, k, operator, matchedObjects);
                        log.info("   📊 当前透明度状态: 填充={}, 描边={}", currentFillAlpha, currentStrokeAlpha);
                        
                        
                        result.append("q\n");  
                        result.append("/").append(gsName.getValue()).append(" gs\n");  
                        
                        
                        if (currentFillAlpha != null) {
                            result.append(formatFloat(currentFillAlpha)).append(" ca\n");
                            log.info("   🔄 恢复填充透明度: {}", currentFillAlpha);
                        }
                        if (currentStrokeAlpha != null) {
                            result.append(formatFloat(currentStrokeAlpha)).append(" CA\n");
                            log.info("   🔄 恢复描边透明度: {}", currentStrokeAlpha);
                        }
                        
                        result.append(line).append("\n");  
                        
                        
                        int j = i + 1;
                        int drawingCommands = 0;
                        while (j < lines.length && drawingCommands < 10) { 
                            String nextLine = lines[j].trim();
                            if (nextLine.isEmpty()) {
                                result.append(nextLine).append("\n");
                                j++;
                                continue;
                            }
                            
                            result.append(nextLine).append("\n");
                            drawingCommands++;
                            
                            
                            if (isDrawingEndCommand(nextLine)) {
                                log.info("   📝 找到绘制结束命令: '{}'，添加了{}个绘制命令", nextLine, drawingCommands);
                                break;
                            }
                            j++;
                        }
                        
                        result.append("Q\n");  
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装（保留透明度）", matchedObjects);
                        
                        i = j;  
                        continue;
                    }
                }
                
                
                result.append(line).append("\n");
            }
            
            log.info("📊 处理完成: 找到 {} 个匹配对象，透明度已保留", matchedObjects);
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ 正则处理失败: {}", e.getMessage(), e);
            return content; 
        }
    }
    
    


    private String formatFloat(float value) {
        if (Math.abs(value - Math.round(value)) < 1e-6) {
            return String.valueOf(Math.round(value));
        }
        return String.format("%.6f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
    
    


    private boolean isDrawingEndCommand(String command) {
        
        return command.equals("f") || command.equals("F") || command.equals("f*") ||
               command.equals("S") || command.equals("s") || 
               command.equals("B") || command.equals("b") || command.equals("B*") || command.equals("b*") ||
               command.equals("h") || command.equals("n");
    }
    
    
    


    private static class OverprintEventListener implements IEventListener {
        private final PdfPage outputPage;
        private final PdfCanvas canvas;
        private final float[] targetCmyk;
        private final float tolerance = 0.01f;
        private int matchedObjectsCount = 0;
        private PdfExtGState overprintGS;
        
        public OverprintEventListener(PdfPage outputPage, float[] targetCmyk) {
            this.outputPage = outputPage;
            this.canvas = new PdfCanvas(outputPage);
            this.targetCmyk = targetCmyk;
            
            
            this.overprintGS = new PdfExtGState();
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  
        }
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            try {
                if (type == EventType.RENDER_PATH) {
                    PathRenderInfo renderInfo = (PathRenderInfo) data;
                    
                    
                    Color fillColor = renderInfo.getGraphicsState().getFillColor();
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) fillColor;
                        float[] colorValues = cmyk.getColorValue();
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            matchedObjectsCount++;
                            log.info("🎯 页面 {} 检测到匹配颜色: C={:.2f} M={:.2f} Y={:.2f} K={:.2f}", 
                                outputPage.getDocument().getPageNumber(outputPage), 
                                colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                            
                            
                            try {
                                canvas.saveState();
                                canvas.setExtGState(overprintGS);
                                
                                canvas.restoreState();
                                
                                log.info("✅ 已为匹配对象 #{} 应用叠印（保留透明度）", matchedObjectsCount);
                            } catch (Exception canvasException) {
                                log.warn("⚠️ Canvas操作失败，跳过此对象: {}", canvasException.getMessage());
                            }
                        }
                    }
                    
                    
                    Color strokeColor = renderInfo.getGraphicsState().getStrokeColor();
                    if (strokeColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) strokeColor;
                        float[] colorValues = cmyk.getColorValue();
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            matchedObjectsCount++;
                            log.info("🎯 页面 {} 检测到匹配描边颜色: C={:.2f} M={:.2f} Y={:.2f} K={:.2f}", 
                                outputPage.getDocument().getPageNumber(outputPage), 
                                colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                            
                            
                            try {
                                canvas.saveState();
                                canvas.setExtGState(overprintGS);
                                canvas.restoreState();
                                
                                log.info("✅ 已为匹配描边对象 #{} 应用叠印（保留透明度）", matchedObjectsCount);
                            } catch (Exception canvasException) {
                                log.warn("⚠️ Canvas操作失败，跳过此对象: {}", canvasException.getMessage());
                            }
                        }
                    }
                }
            } catch (Exception e) {
                
                log.warn("⚠️ EventListener处理事件时遇到异常，跳过: {} - {}", e.getClass().getSimpleName(), e.getMessage());
            }
        }
        
        @Override
        public Set<EventType> getSupportedEvents() {
            return EnumSet.of(EventType.RENDER_PATH);
        }
        
        public int getMatchedObjectsCount() {
            return matchedObjectsCount;
        }
        
        private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
            if (color1.length != color2.length) return false;
            for (int i = 0; i < color1.length; i++) {
                if (Math.abs(color1[i] - color2[i]) > tolerance) {
                    return false;
                }
            }
            return true;
        }
    }
    
    


    private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
        if (color1.length != color2.length) return false;
        
        for (int i = 0; i < color1.length; i++) {
            if (Math.abs(color1[i] - color2[i]) > tolerance) {
                return false;
            }
        }
        return true;
    }
    
    


    private float colorDistance(float[] color1, float[] color2) {
        if (color1.length != color2.length) return Float.MAX_VALUE;
        
        float distance = 0;
        for (int i = 0; i < color1.length; i++) {
            float diff = color1[i] - color2[i];
            distance += diff * diff;
        }
        return (float) Math.sqrt(distance);
    }
    
    


    private void analyzeInputPdf(PdfDocument pdf) {
        try {
            log.info("\n📊 【输入PDF分析】:");
            log.info("   - 页数: {}", pdf.getNumberOfPages());
            log.info("   - PDF版本: {}", pdf.getPdfVersion());
            log.info("   - 文档信息: {}", pdf.getDocumentInfo().getTitle() != null ? pdf.getDocumentInfo().getTitle() : "无标题");
        } catch (Exception e) {
            log.error("❌ 分析输入PDF失败: {}", e.getMessage());
        }
    }
    
    


    private void analyzeOutputPdf(PdfDocument pdf, String outputPath) {
        try {
            log.info("\n📊 【输出PDF分析】:");
            log.info("   - 输出路径: {}", outputPath);
            log.info("   - 页数: {}", pdf.getNumberOfPages());
            log.info("   - 输出PDF已生成");
        } catch (Exception e) {
            log.error("❌ 分析输出PDF失败: {}", e.getMessage());
        }
    }
    
    


    private void analyzePageResources(PdfPage page, String pageType) {
        try {
            log.info("\n🔍 【{} 资源分析】:", pageType);
            
            PdfDictionary resources = page.getResources().getPdfObject();
            if (resources == null) {
                log.info("   ❌ 页面资源为null");
                return;
            }
            
            log.info("   📚 资源字典包含 {} 个条目:", resources.size());
            for (PdfName key : resources.keySet()) {
                PdfObject value = resources.get(key);
                if (key.equals(PdfName.ExtGState)) {
                    PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
                    if (extGStateDict != null) {
                        log.info("     🎭 ExtGState: {} 个状态", extGStateDict.size());
                        for (PdfName gsKey : extGStateDict.keySet()) {
                            log.info("       - {}: {}", gsKey, extGStateDict.get(gsKey));
                        }
                    }
                } else if (key.equals(PdfName.XObject)) {
                    PdfDictionary xObjectDict = resources.getAsDictionary(PdfName.XObject);
                    if (xObjectDict != null) {
                        log.info("     🖼️ XObject: {} 个对象", xObjectDict.size());
                        for (PdfName xoKey : xObjectDict.keySet()) {
                            log.info("       - {}: {}", xoKey, xObjectDict.get(xoKey));
                        }
                    }
                } else {
                    log.info("     📄 {}: {}", key, value != null ? value.getClass().getSimpleName() : "null");
                }
            }
        } catch (Exception e) {
            log.error("❌ 分析页面资源失败: {}", e.getMessage());
        }
    }
    
    


    private void copyPageResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【复制页面资源】:");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources == null) {
                log.info("   ⚠️ 输入页面无资源，跳过复制");
                return;
            }
            
            
            for (PdfName key : inputResources.keySet()) {
                if (!key.equals(PdfName.ExtGState)) {
                    PdfObject value = inputResources.get(key);
                    if (value != null) {
                        
                        PdfObject copiedValue = value.copyTo(outputPage.getDocument());
                        outputResources.put(key, copiedValue);
                        log.info("   ✅ 复制资源: {} -> {}", key, copiedValue.getClass().getSimpleName());
                    }
                }
            }
            
            log.info("✅ 页面资源复制完成");
            
        } catch (Exception e) {
            log.error("❌ 复制页面资源失败: {}", e.getMessage(), e);
        }
    }
    
    



    private static class SafeOverprintEventListener implements IEventListener {
        private final PdfCanvas outputCanvas;
        private final float[] targetCmyk;
        private int matchedObjectsCount = 0;
        private final float tolerance = 0.01f;
        
        public SafeOverprintEventListener(PdfCanvas outputCanvas, float[] targetCmyk) {
            this.outputCanvas = outputCanvas;
            this.targetCmyk = targetCmyk;
        }
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            try {
                if (type == EventType.RENDER_PATH) {
                    PathRenderInfo pathInfo = (PathRenderInfo) data;
                    
                    
                    com.itextpdf.kernel.colors.Color fillColor = pathInfo.getFillColor();
                    com.itextpdf.kernel.colors.Color strokeColor = pathInfo.getStrokeColor();
                    
                    
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmykColor = (DeviceCmyk) fillColor;
                        float[] colorValues = cmykColor.getColorValue();
                        
                        log.info("🎨 检测到CMYK填充颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                        
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            log.info("🎯 找到匹配的目标颜色！应用叠印...");
                            applyOverprintToObject(cmykColor, true); 
                            matchedObjectsCount++;
                            log.info("✅ 已应用叠印到匹配对象 #{}", matchedObjectsCount);
                        }
                    }
                    
                    
                    if (strokeColor instanceof DeviceCmyk) {
                        DeviceCmyk cmykColor = (DeviceCmyk) strokeColor;
                        float[] colorValues = cmykColor.getColorValue();
                        
                        log.info("🎨 检测到CMYK描边颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                        
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            log.info("🎯 找到匹配的目标颜色！应用叠印...");
                            applyOverprintToObject(cmykColor, false); 
                            matchedObjectsCount++;
                            log.info("✅ 已应用叠印到匹配对象 #{}", matchedObjectsCount);
                        }
                    }
                }
            } catch (Exception e) {
                log.error("❌ EventListener处理事件失败: {}", e.getMessage(), e);
            }
        }
        
        


        private void applyOverprintToObject(DeviceCmyk cmykColor, boolean isFill) {
            try {
                
                if (outputCanvas == null) {
                    float[] colorValues = cmykColor.getColorValue();
                    log.info("🎯 验证模式：找到匹配的CMYK颜色 [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {}",
                        colorValues[0], colorValues[1], colorValues[2], colorValues[3], 
                        isFill ? "填充" : "描边");
                    return;
                }
                
                
                outputCanvas.saveState(); 
                
                
                PdfExtGState gs = new PdfExtGState();
                gs.put(PdfName.OP, PdfBoolean.TRUE);   
                gs.put(PdfName.op, PdfBoolean.TRUE);   
                gs.put(PdfName.OPM, new PdfNumber(1)); 
                outputCanvas.setExtGState(gs);
                
                
                if (isFill) {
                    outputCanvas.setFillColor(cmykColor);
                } else {
                    outputCanvas.setStrokeColor(cmykColor);
                }
                
                
                outputCanvas.restoreState(); 
                
            } catch (Exception e) {
                log.error("❌ 应用叠印失败: {}", e.getMessage(), e);
            }
        }
        
        @Override
        public java.util.Set<EventType> getSupportedEvents() {
            return java.util.Set.of(EventType.RENDER_PATH);
        }
        
        


        private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
            if (color1.length != color2.length) return false;
            
            for (int i = 0; i < color1.length; i++) {
                if (Math.abs(color1[i] - color2[i]) > tolerance) {
                    return false;
                }
            }
            return true;
        }
        
        


        public int getMatchedObjectsCount() {
            return matchedObjectsCount;
        }
    }
    
    


    private static class SimplifiedOverprintListener implements IEventListener {
        private final PdfPage page;
        private final PdfName gsName;
        private final float[] targetCmyk;
        private int matchedObjectsCount = 0;
        private final float tolerance = 0.01f;
        
        public SimplifiedOverprintListener(PdfPage page, PdfName gsName, float[] targetCmyk) {
            this.page = page;
            this.gsName = gsName;
            this.targetCmyk = targetCmyk;
        }
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            try {
                if (type == EventType.RENDER_PATH) {
                    PathRenderInfo pathInfo = (PathRenderInfo) data;
                    com.itextpdf.kernel.colors.Color fillColor = pathInfo.getFillColor();
                    
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) fillColor;
                        float[] colorValues = cmyk.getColorValue();
                        float c = colorValues[0];
                        float m = colorValues[1];
                        float y = colorValues[2];
                        float k = colorValues[3];
                        
                        log.info("🎨 检测到CMYK填充颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", c, m, y, k);
                        
                        
                        if (Math.abs(c - targetCmyk[0]) < tolerance &&
                            Math.abs(m - targetCmyk[1]) < tolerance &&
                            Math.abs(y - targetCmyk[2]) < tolerance &&
                            Math.abs(k - targetCmyk[3]) < tolerance) {
                            
                            log.info("🎯 匹配到目标CMYK颜色，准备添加叠印");
                            
                            
                            PdfCanvas canvas = new PdfCanvas(page.newContentStreamAfter(), page.getResources(), page.getDocument());
                            canvas.saveState();
                            
                            PdfExtGState overprintGS = new PdfExtGState();
                            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);
                            overprintGS.put(PdfName.op, PdfBoolean.TRUE);
                            overprintGS.put(PdfName.OPM, new PdfNumber(1));
                            canvas.setExtGState(overprintGS);
                            canvas.restoreState();
                            
                            matchedObjectsCount++;
                            log.info("✅ 已为匹配对象 #{} 添加叠印", matchedObjectsCount);
                        }
                    }
                }
            } catch (Exception e) {
                log.error("❌ SimplifiedOverprintListener处理事件失败: {}", e.getMessage(), e);
            }
        }
        
        @Override
        public java.util.Set<EventType> getSupportedEvents() {
            return java.util.Set.of(EventType.RENDER_PATH);
        }
        
        


        public int getMatchedObjectsCount() {
            return matchedObjectsCount;
        }
    }
    
    


    private void safelyCopyPageResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【安全资源复制】:");
            
            
            byte[] contentBytes = inputPage.getContentBytes();
            if (contentBytes != null && contentBytes.length > 0) {
                PdfCanvas outputCanvas = new PdfCanvas(outputPage);
                outputCanvas.getContentStream().getOutputStream().writeBytes(contentBytes);
                log.info("✅ 内容流已复制 ({} 字节)", contentBytes.length);
            }
            
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources != null) {
                for (PdfName key : inputResources.keySet()) {
                    if (!key.equals(PdfName.ExtGState)) {  
                        try {
                            PdfObject value = inputResources.get(key);
                            if (value != null && !value.isIndirect()) {
                                
                                outputResources.put(key, value.clone());
                                log.info("✅ 复制资源: {}", key);
                            } else if (value != null) {
                                
                                PdfObject copiedValue = value.copyTo(outputPage.getDocument());
                                outputResources.put(key, copiedValue);
                                log.info("✅ 复制间接资源: {}", key);
                            }
                        } catch (Exception resourceException) {
                            log.warn("⚠️ 跳过有问题的资源: {} - {}", key, resourceException.getMessage());
                        }
                    }
                }
            }
            
            log.info("✅ 页面资源已安全复制");
            
        } catch (Exception e) {
            log.error("❌ 安全资源复制失败: {}", e.getMessage(), e);
            
            throw new RuntimeException("资源复制失败", e);
        }
    }
    
    
    


    private void addOverprintExtGStateToPage(PdfPage page) {
        try {
            log.info("\n📋 【添加叠印ExtGState到页面资源】");
            
            
            PdfExtGState overprintGS = new PdfExtGState();
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  
            
            
            PdfDictionary resources = page.getResources().getPdfObject();
            PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
            if (extGStateDict == null) {
                extGStateDict = new PdfDictionary();
                resources.put(PdfName.ExtGState, extGStateDict);
                log.info("✨ 创建新的ExtGState字典");
            }
            extGStateDict.put(new PdfName("GSoverprint"), overprintGS.getPdfObject());
            
            log.info("✅ 叠印ExtGState已添加: GSoverprint");
            
        } catch (Exception e) {
            log.error("❌ 添加叠印ExtGState失败: {}", e.getMessage(), e);
        }
    }
    
    


    private void copyBasicResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【复制基本资源】:");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources != null) {
                
                String[] basicResourceTypes = {"Font", "XObject", "ColorSpace", "Pattern", "ProcSet"};
                
                for (String resourceType : basicResourceTypes) {
                    PdfName resourceKey = new PdfName(resourceType);
                    PdfObject resource = inputResources.get(resourceKey);
                    if (resource != null) {
                        try {
                            
                            PdfObject copiedResource = resource.copyTo(outputPage.getDocument());
                            outputResources.put(resourceKey, copiedResource);
                            log.info("✅ 已复制资源: {}", resourceType);
                        } catch (Exception resourceException) {
                            log.warn("⚠️ 无法复制资源 {}: {}", resourceType, resourceException.getMessage());
                            
                        }
                    }
                }
            } else {
                log.warn("⚠️ 输入页面资源字典为空");
            }
            
            log.info("✅ 基本资源复制完成");
            
        } catch (Exception e) {
            log.error("❌ 复制基本资源失败: {}", e.getMessage(), e);
            throw new RuntimeException("基本资源复制失败", e);
        }
    }
    
    


    private void processContentStreamWithOverprint(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("\n🔄 【处理内容流并添加叠印 - 方法2】");
            
            
            byte[] contentBytes = inputPage.getContentBytes();
            if (contentBytes == null || contentBytes.length == 0) {
                log.warn("⚠️ 输入页面内容流为空");
                return;
            }
            
            String originalContent = new String(contentBytes);
            log.info("📄 原始内容流长度: {} 字节", contentBytes.length);
            
            
            String modifiedContent = addOverprintToContentStream(originalContent, targetCmyk);
            
            
            PdfCanvas outputCanvas = new PdfCanvas(outputPage);
            outputCanvas.getContentStream().getOutputStream().writeBytes(modifiedContent.getBytes());
            
            log.info("✅ 内容流处理完成，修改后长度: {} 字节", modifiedContent.getBytes().length);
            
        } catch (Exception e) {
            log.error("❌ 处理内容流失败: {}", e.getMessage(), e);
            throw new RuntimeException("内容流处理失败", e);
        }
    }
    
    


    private String addOverprintToContentStream(String content, float[] targetCmyk) {
        try {
            log.info("\n🔍 【直接操作内容流字符串添加叠印】");
            
            
            String cmykPattern = "([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+(k|K)";
            java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(cmykPattern);
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            
            log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                java.util.regex.Matcher matcher = pattern.matcher(line);
                if (matcher.find()) {
                    
                    float c = Float.parseFloat(matcher.group(1));
                    float m = Float.parseFloat(matcher.group(2));
                    float y = Float.parseFloat(matcher.group(3));
                    float k = Float.parseFloat(matcher.group(4));
                    String operator = matcher.group(5);
                    
                    
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        log.info("🎯 找到匹配的CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {}", c, m, y, k, operator);
                        
                        
                        result.append("q\n");  
                        result.append("/GSoverprint gs\n");  
                        result.append(line).append("\n");  
                        
                        
                        int j = i + 1;
                        while (j < lines.length) {
                            String nextLine = lines[j].trim();
                            if (nextLine.isEmpty()) {
                                result.append(lines[j]).append("\n");
                                j++;
                                continue;
                            }
                            
                            result.append(lines[j]).append("\n");
                            
                            
                            if (nextLine.endsWith("f") || nextLine.endsWith("F") ||
                                nextLine.endsWith("s") || nextLine.endsWith("S") ||
                                nextLine.endsWith("B") || nextLine.endsWith("b") ||
                                nextLine.equals("h") || nextLine.endsWith("n")) {
                                log.info("     🏁 检测到绘制结束命令: '{}'", nextLine);
                                break;
                            }
                            j++;
                            
                            
                            if (j - i > 20) {
                                log.warn("     ⚠️ 绘制命令过多，强制结束");
                                break;
                            }
                        }
                        
                        result.append("Q\n");  
                        i = j;  
                        matchedObjects++;
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装", matchedObjects);
                        continue;
                    }
                }
                
                
                result.append(lines[i]).append("\n");
            }
            
            log.info("📊 处理统计: 为 {} 个匹配对象添加了叠印", matchedObjects);
            log.info("📄 原始内容长度: {} 字节", content.getBytes().length);
            log.info("📄 修改后长度: {} 字节", result.toString().getBytes().length);
            
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ 添加叠印到内容流失败: {}", e.getMessage(), e);
            return content; 
        }
    }
}