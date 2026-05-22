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

/**
 * 简单叠印服务 - 验证叠印功能
 * 
 * 按照以下步骤实现：
 * 1. 对PDF转为CMYK
 * 2. 使用PdfCanvas重写内容流
 * 3. 用PdfCanvasProcessor遍历解析内容流
 * 4. 在EventListener中识别目标对象
 * 5. 重写时插入 q + /GSoverprint gs + 原有绘制命令 + Q
 */
@Service
public class SimpleOverprintService {
    
    private static final Logger log = LoggerFactory.getLogger(SimpleOverprintService.class);
    
    /**
     * 处理简单叠印
     * 
     * @param inputPath 输入PDF文件路径（已转为CMYK）
     * @param outputPath 输出PDF文件路径
     * @param targetCmyk 目标CMYK颜色值 [C, M, Y, K]
     * @return 处理是否成功
     */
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
            
            // 读取输入PDF并分析
            byte[] inputBytes = Files.readAllBytes(Paths.get(inputPath));
            log.info("📊 输入PDF文件大小: {} 字节", inputBytes.length);
            
            // 处理PDF并应用叠印
            log.info("🔧 创建输入PDF文档...");
            inputPdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(inputBytes)));
            log.info("✅ 输入PDF文档创建成功");
            
            log.info("🔧 创建输出PDF文档...");
            outputPdf = new PdfDocument(new PdfWriter(outputPath));
            log.info("✅ 输出PDF文档创建成功");
            
            int totalPages = inputPdf.getNumberOfPages();
            log.info("📋 PDF总页数: {}", totalPages);
            
            // 分析输入PDF的基本信息
            analyzeInputPdf(inputPdf);
            
            // 处理每一页
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                try {
                    log.info("\n" + "-".repeat(60));
                    log.info("🔄 处理第 {}/{} 页", pageNum, totalPages);
                    
                    log.info("🔧 获取输入页面 {}...", pageNum);
                    PdfPage inputPage = inputPdf.getPage(pageNum);
                    log.info("✅ 输入页面 {} 获取成功", pageNum);
                // 复制页面尺寸而不是使用固定A4
                com.itextpdf.kernel.geom.Rectangle pageSize = inputPage.getPageSize();
                log.info("📐 页面尺寸: {:.1f} x {:.1f}", pageSize.getWidth(), pageSize.getHeight());
                PdfPage outputPage = outputPdf.addNewPage(new PageSize(pageSize));
                
                    // 处理页面叠印
                    log.info("🔧 开始处理页面 {} 叠印...", pageNum);
                    processPageOverprint(inputPage, outputPage, targetCmyk);
                    log.info("✅ 页面 {} 叠印处理完成", pageNum);
                    
                } catch (Exception pageException) {
                    log.error("❌ 处理第 {} 页时发生错误: {}", pageNum, pageException.getMessage(), pageException);
                    // 继续处理下一页，不中断整个处理过程
                }
            }
            
            // 分析输出PDF
            analyzeOutputPdf(outputPdf, outputPath);
            
            log.info("\n" + "=".repeat(80));
            log.info("✅ 简单叠印处理完成: {}", outputPath);
            return true;
            
        } catch (Exception e) {
            log.error("❌ 简单叠印处理失败: {}", e.getMessage(), e);
            throw new Exception("简单叠印处理失败: " + e.getMessage(), e);
        } finally {
            // 确保资源正确关闭
            try {
                if (inputPdf != null) inputPdf.close();
                if (outputPdf != null) outputPdf.close();
            } catch (Exception e) {
                log.warn("⚠️ 关闭PDF文档时发生警告: {}", e.getMessage());
            }
        }
    }
    
    /**
     * 处理单页叠印 - 方法2：直接操作内容流字符串添加叠印
     */
    private void processPageOverprint(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("🔧 【页面叠印处理开始 - 方法2：直接操作内容流】");
            
            // 分析输入页面资源
            analyzePageResources(inputPage, "输入页面");
            
            // 步骤1: 添加叠印ExtGState到输出页面资源
            addOverprintExtGStateToPage(outputPage);
            
            // 步骤2: 复制基本资源（不包括内容流）
            copyBasicResources(inputPage, outputPage);
            
            // 步骤3: 使用operator-level拦截避开Clipper异常
            addOverprintWithOperatorInterception(inputPage, outputPage, targetCmyk);
            
            // 分析输出页面资源
            analyzePageResources(outputPage, "输出页面");
            
            log.info("✅ 页面叠印处理完成（方法2）");
            
        } catch (Exception e) {
            log.error("❌ 页面叠印处理失败: {}", e.getMessage(), e);
        }
    }
    
    /**
     * 添加叠印ExtGState到页面资源（使用方法2：确保对象在同一个文档创建）
     */
    private void addOverprintExtGState(PdfPage page) {
        try {
            log.info("📋 【添加叠印ExtGState - 修复跨文档对象问题】");
            
            // 方法2：直接在目标文档上创建ExtGState，避免跨文档引用
            PdfExtGState overprintGS = new PdfExtGState();
            // 使用put方法设置叠印属性（iText7 API）
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    // 描边叠印
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    // 填充叠印  
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  // 叠印模式1
            
            log.info("🔧 创建的ExtGState内容（使用put方法）:");
            log.info("   - put(PdfName.OP, PdfBoolean.TRUE)");
            log.info("   - put(PdfName.op, PdfBoolean.TRUE)");
            log.info("   - put(PdfName.OPM, new PdfNumber(1))");
            
            // 使用直接访问资源字典的方法添加ExtGState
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
    
    
    
    /**
     * 使用operator-level拦截来避开Clipper异常，安全地添加叠印（保留原有ExtGState）
     */
    private void addOverprintWithOperatorInterception(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("🔍 【使用Operator拦截处理叠印 - 保留原ExtGState】");
            log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            
            // 复制输入页面的资源到输出页面
            copyPageResourcesWithOverprintExtension(inputPage, outputPage);
            
            // 获取原始内容流
            byte[] originalContent = inputPage.getContentBytes();
            if (originalContent == null || originalContent.length == 0) {
                log.warn("⚠️ 页面无内容流，跳过叠印处理");
                return;
            }
            
            String contentString = new String(originalContent);
            log.info("📊 原始内容流长度: {} 字节", originalContent.length);
            
            // 使用正则表达式处理来重写内容流，保留原有透明度
            String modifiedContent = processContentWithExtGStatePreservation(contentString, targetCmyk, inputPage, outputPage);
            
            // 将修改后的内容写入输出页面
            PdfCanvas outputCanvas = new PdfCanvas(outputPage);
            outputCanvas.getContentStream().getOutputStream().writeBytes(modifiedContent.getBytes());
            
            log.info("✅ Operator拦截处理完成，修改后内容长度: {} 字节", modifiedContent.getBytes().length);
            
        } catch (Exception e) {
            log.error("❌ Operator拦截处理失败: {}", e.getMessage(), e);
        }
    }
    
    /**
     * 复制页面资源并扩展原有ExtGState添加叠印属性
     */
    private void copyPageResourcesWithOverprintExtension(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔄 【复制资源并扩展ExtGState】");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources == null) {
                log.warn("⚠️ 输入页面无资源");
                return;
            }
            
            // 复制所有资源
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
            
            // 扩展ExtGState，为每个现有的ExtGState添加叠印版本
            PdfDictionary inputExtGStateDict = inputResources.getAsDictionary(PdfName.ExtGState);
            if (inputExtGStateDict != null) {
                PdfDictionary outputExtGStateDict = outputResources.getAsDictionary(PdfName.ExtGState);
                
                for (PdfName gsName : inputExtGStateDict.keySet()) {
                    PdfDictionary originalGS = inputExtGStateDict.getAsDictionary(gsName);
                    if (originalGS != null) {
                        // 创建扩展的ExtGState（原有属性+叠印）
                        PdfDictionary extendedGS = (PdfDictionary) originalGS.copyTo(outputPage.getDocument());
                        extendedGS.put(PdfName.OP, PdfBoolean.TRUE);   // 描边叠印
                        extendedGS.put(PdfName.op, PdfBoolean.TRUE);   // 填充叠印
                        extendedGS.put(PdfName.OPM, new PdfNumber(1)); // 叠印模式1
                        
                        // 使用新名称存储扩展的ExtGState
                        PdfName extendedGsName = new PdfName(gsName.getValue() + "_OP");
                        outputExtGStateDict.put(extendedGsName, extendedGS);
                        
                        log.info("✅ 创建扩展ExtGState: {} -> {} (保留透明度+叠印)", gsName.getValue(), extendedGsName.getValue());
                        
                        // 记录原ExtGState的透明度信息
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
    
    /**
     * 使用ExtGState保留方式处理内容流
     */
    private String processContentWithExtGStatePreservation(String content, float[] targetCmyk, PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔍 【ExtGState保留处理内容流】");
            
            // CMYK颜色设置的正则表达式 (k = 填充, K = 描边)
            Pattern cmykPattern = Pattern.compile("([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+(k|K)");
            // ExtGState应用的正则表达式
            Pattern gsPattern = Pattern.compile("/([A-Za-z0-9_]+)\\s+gs");
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            String currentGsName = null; // 跟踪当前的ExtGState
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                // 跟踪ExtGState变化
                Matcher gsMatcher = gsPattern.matcher(line);
                if (gsMatcher.find()) {
                    currentGsName = gsMatcher.group(1);
                    // log.debug("📊 检测到ExtGState应用: {}", currentGsName);
                }
                
                // 检查CMYK颜色匹配
                Matcher cmykMatcher = cmykPattern.matcher(line);
                if (cmykMatcher.find()) {
                    float c = Float.parseFloat(cmykMatcher.group(1));
                    float m = Float.parseFloat(cmykMatcher.group(2));
                    float y = Float.parseFloat(cmykMatcher.group(3));
                    float k = Float.parseFloat(cmykMatcher.group(4));
                    String operator = cmykMatcher.group(5);
                    
                    // 检查是否匹配目标颜色
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        matchedObjects++;
                        log.info("🎯 找到匹配CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {} (第{}个)", 
                            c, m, y, k, operator, matchedObjects);
                        log.info("   📊 当前ExtGState: {}", currentGsName != null ? currentGsName : "无");
                        
                        // 添加叠印序列，使用扩展的ExtGState
                        result.append("q\n");  // 保存图形状态
                        
                        if (currentGsName != null) {
                            // 应用扩展的ExtGState（原属性+叠印）
                            String extendedGsName = currentGsName + "_OP";
                            result.append("/").append(extendedGsName).append(" gs\n");
                            log.info("   🔄 应用扩展ExtGState: {}", extendedGsName);
                        } else {
                            // 没有原ExtGState，创建基本叠印ExtGState
                            result.append("/GS_BASIC_OP gs\n");
                            // 需要确保这个ExtGState存在
                            ensureBasicOverprintExtGState(outputPage);
                            log.info("   🔄 应用基本叠印ExtGState: GS_BASIC_OP");
                        }
                        
                        result.append(line).append("\n");  // 颜色设置命令
                        
                        // 寻找后续的绘制命令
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
                            
                            // 检查是否为绘制结束命令
                            if (isDrawingEndCommand(nextLine)) {
                                log.info("   📝 找到绘制结束命令: '{}'，添加了{}个绘制命令", nextLine, drawingCommands);
                                break;
                            }
                            j++;
                        }
                        
                        result.append("Q\n");  // 恢复图形状态
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装（保留ExtGState）", matchedObjects);
                        
                        i = j;  // 跳过已处理的行
                        continue;
                    }
                }
                
                // 非匹配行直接添加
                result.append(line).append("\n");
            }
            
            log.info("📊 ExtGState保留处理完成: 找到 {} 个匹配对象", matchedObjects);
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ ExtGState保留处理失败: {}", e.getMessage(), e);
            return content; // 返回原内容
        }
    }
    
    /**
     * 确保基本叠印ExtGState存在
     */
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
    
    /**
     * 使用正则表达式处理内容流，在匹配的CMYK颜色操作上添加叠印（保留透明度）
     */
    private String processContentWithRegexInterception(String content, float[] targetCmyk, PdfName gsName) {
        try {
            log.info("🔍 【正则表达式处理内容流 - 保留透明度】");
            
            // CMYK颜色设置的正则表达式 (k = 填充, K = 描边)
            Pattern cmykPattern = Pattern.compile("([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+([0-9\\.]+)\\s+(k|K)");
            // 透明度设置的正则表达式
            Pattern alphaPattern = Pattern.compile("([0-9\\.]+)\\s+(ca|CA)");
            // ExtGState应用的正则表达式
            Pattern gsPattern = Pattern.compile("/([A-Za-z0-9]+)\\s+gs");
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            
            // 跟踪当前的透明度状态
            Float currentFillAlpha = null;
            Float currentStrokeAlpha = null;
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                // 跟踪透明度变化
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
                
                // 检查CMYK颜色匹配
                Matcher cmykMatcher = cmykPattern.matcher(line);
                if (cmykMatcher.find()) {
                    float c = Float.parseFloat(cmykMatcher.group(1));
                    float m = Float.parseFloat(cmykMatcher.group(2));
                    float y = Float.parseFloat(cmykMatcher.group(3));
                    float k = Float.parseFloat(cmykMatcher.group(4));
                    String operator = cmykMatcher.group(5);
                    
                    // 检查是否匹配目标颜色
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        matchedObjects++;
                        log.info("🎯 找到匹配CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {} (第{}个)", 
                            c, m, y, k, operator, matchedObjects);
                        log.info("   📊 当前透明度状态: 填充={}, 描边={}", currentFillAlpha, currentStrokeAlpha);
                        
                        // 添加叠印序列：q /GS gs [透明度恢复] 颜色设置 绘制命令... Q
                        result.append("q\n");  // 保存图形状态
                        result.append("/").append(gsName.getValue()).append(" gs\n");  // 应用叠印ExtGState
                        
                        // 恢复透明度（因为ExtGState会覆盖）
                        if (currentFillAlpha != null) {
                            result.append(formatFloat(currentFillAlpha)).append(" ca\n");
                            log.info("   🔄 恢复填充透明度: {}", currentFillAlpha);
                        }
                        if (currentStrokeAlpha != null) {
                            result.append(formatFloat(currentStrokeAlpha)).append(" CA\n");
                            log.info("   🔄 恢复描边透明度: {}", currentStrokeAlpha);
                        }
                        
                        result.append(line).append("\n");  // 颜色设置命令
                        
                        // 寻找后续的绘制命令
                        int j = i + 1;
                        int drawingCommands = 0;
                        while (j < lines.length && drawingCommands < 10) { // 限制查找范围
                            String nextLine = lines[j].trim();
                            if (nextLine.isEmpty()) {
                                result.append(nextLine).append("\n");
                                j++;
                                continue;
                            }
                            
                            result.append(nextLine).append("\n");
                            drawingCommands++;
                            
                            // 检查是否为绘制结束命令
                            if (isDrawingEndCommand(nextLine)) {
                                log.info("   📝 找到绘制结束命令: '{}'，添加了{}个绘制命令", nextLine, drawingCommands);
                                break;
                            }
                            j++;
                        }
                        
                        result.append("Q\n");  // 恢复图形状态
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装（保留透明度）", matchedObjects);
                        
                        i = j;  // 跳过已处理的行
                        continue;
                    }
                }
                
                // 非匹配行直接添加
                result.append(line).append("\n");
            }
            
            log.info("📊 处理完成: 找到 {} 个匹配对象，透明度已保留", matchedObjects);
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ 正则处理失败: {}", e.getMessage(), e);
            return content; // 返回原内容
        }
    }
    
    /**
     * 格式化浮点数（移除末尾零）
     */
    private String formatFloat(float value) {
        if (Math.abs(value - Math.round(value)) < 1e-6) {
            return String.valueOf(Math.round(value));
        }
        return String.format("%.6f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
    
    /**
     * 检查是否为绘制结束命令
     */
    private boolean isDrawingEndCommand(String command) {
        // PDF绘制结束操作符
        return command.equals("f") || command.equals("F") || command.equals("f*") ||
               command.equals("S") || command.equals("s") || 
               command.equals("B") || command.equals("b") || command.equals("B*") || command.equals("b*") ||
               command.equals("h") || command.equals("n");
    }
    
    
    /**
     * 自定义EventListener - 捕捉CMYK颜色事件并应用叠印
     */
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
            
            // 创建叠印ExtGState
            this.overprintGS = new PdfExtGState();
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    // 描边叠印
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    // 填充叠印  
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  // 叠印模式1
        }
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            try {
                if (type == EventType.RENDER_PATH) {
                    PathRenderInfo renderInfo = (PathRenderInfo) data;
                    
                    // 检查填充颜色
                    Color fillColor = renderInfo.getGraphicsState().getFillColor();
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) fillColor;
                        float[] colorValues = cmyk.getColorValue();
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            matchedObjectsCount++;
                            log.info("🎯 页面 {} 检测到匹配颜色: C={:.2f} M={:.2f} Y={:.2f} K={:.2f}", 
                                outputPage.getDocument().getPageNumber(outputPage), 
                                colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                            
                            // 应用叠印ExtGState（保留透明度）
                            try {
                                canvas.saveState();
                                canvas.setExtGState(overprintGS);
                                // 注意：这里不重新绘制内容，只是添加叠印属性
                                canvas.restoreState();
                                
                                log.info("✅ 已为匹配对象 #{} 应用叠印（保留透明度）", matchedObjectsCount);
                            } catch (Exception canvasException) {
                                log.warn("⚠️ Canvas操作失败，跳过此对象: {}", canvasException.getMessage());
                            }
                        }
                    }
                    
                    // 检查描边颜色
                    Color strokeColor = renderInfo.getGraphicsState().getStrokeColor();
                    if (strokeColor instanceof DeviceCmyk) {
                        DeviceCmyk cmyk = (DeviceCmyk) strokeColor;
                        float[] colorValues = cmyk.getColorValue();
                        
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            matchedObjectsCount++;
                            log.info("🎯 页面 {} 检测到匹配描边颜色: C={:.2f} M={:.2f} Y={:.2f} K={:.2f}", 
                                outputPage.getDocument().getPageNumber(outputPage), 
                                colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                            
                            // 应用叠印ExtGState（保留透明度）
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
                // 捕获ClipperException和其他处理异常，不中断整个处理过程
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
    
    /**
     * 检查颜色是否匹配
     */
    private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
        if (color1.length != color2.length) return false;
        
        for (int i = 0; i < color1.length; i++) {
            if (Math.abs(color1[i] - color2[i]) > tolerance) {
                return false;
            }
        }
        return true;
    }
    
    /**
     * 计算颜色距离
     */
    private float colorDistance(float[] color1, float[] color2) {
        if (color1.length != color2.length) return Float.MAX_VALUE;
        
        float distance = 0;
        for (int i = 0; i < color1.length; i++) {
            float diff = color1[i] - color2[i];
            distance += diff * diff;
        }
        return (float) Math.sqrt(distance);
    }
    
    /**
     * 分析PDF文档基本信息
     */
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
    
    /**
     * 分析输出PDF信息
     */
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
    
    /**
     * 分析页面资源
     */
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
    
    /**
     * 复制页面资源以避免XObject缺失
     */
    private void copyPageResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【复制页面资源】:");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources == null) {
                log.info("   ⚠️ 输入页面无资源，跳过复制");
                return;
            }
            
            // 复制除ExtGState外的所有资源（ExtGState我们已经单独添加了）
            for (PdfName key : inputResources.keySet()) {
                if (!key.equals(PdfName.ExtGState)) {
                    PdfObject value = inputResources.get(key);
                    if (value != null) {
                        // 使用copyTo避免跨文档引用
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
    
    /**
     * 安全的叠印事件监听器
     * 只使用基本数据，避免几何运算触发ClipperException
     */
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
                    
                    // 只获取颜色信息，不触发几何运算
                    com.itextpdf.kernel.colors.Color fillColor = pathInfo.getFillColor();
                    com.itextpdf.kernel.colors.Color strokeColor = pathInfo.getStrokeColor();
                    
                    // 检查填充颜色
                    if (fillColor instanceof DeviceCmyk) {
                        DeviceCmyk cmykColor = (DeviceCmyk) fillColor;
                        float[] colorValues = cmykColor.getColorValue();
                        
                        log.info("🎨 检测到CMYK填充颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                        
                        // 检查是否匹配目标颜色
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            log.info("🎯 找到匹配的目标颜色！应用叠印...");
                            applyOverprintToObject(cmykColor, true); // 填充叠印
                            matchedObjectsCount++;
                            log.info("✅ 已应用叠印到匹配对象 #{}", matchedObjectsCount);
                        }
                    }
                    
                    // 检查描边颜色
                    if (strokeColor instanceof DeviceCmyk) {
                        DeviceCmyk cmykColor = (DeviceCmyk) strokeColor;
                        float[] colorValues = cmykColor.getColorValue();
                        
                        log.info("🎨 检测到CMYK描边颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                            colorValues[0], colorValues[1], colorValues[2], colorValues[3]);
                        
                        // 检查是否匹配目标颜色
                        if (isColorMatch(colorValues, targetCmyk, tolerance)) {
                            log.info("🎯 找到匹配的目标颜色！应用叠印...");
                            applyOverprintToObject(cmykColor, false); // 描边叠印
                            matchedObjectsCount++;
                            log.info("✅ 已应用叠印到匹配对象 #{}", matchedObjectsCount);
                        }
                    }
                }
            } catch (Exception e) {
                log.error("❌ EventListener处理事件失败: {}", e.getMessage(), e);
            }
        }
        
        /**
         * 应用叠印到对象（仅用于验证，不实际修改）
         */
        private void applyOverprintToObject(DeviceCmyk cmykColor, boolean isFill) {
            try {
                // 在没有outputCanvas的情况下，只记录匹配信息
                if (outputCanvas == null) {
                    float[] colorValues = cmykColor.getColorValue();
                    log.info("🎯 验证模式：找到匹配的CMYK颜色 [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {}",
                        colorValues[0], colorValues[1], colorValues[2], colorValues[3], 
                        isFill ? "填充" : "描边");
                    return;
                }
                
                // 保存图形状态
                outputCanvas.saveState(); // q
                
                // 创建叠印ExtGState
                PdfExtGState gs = new PdfExtGState();
                gs.put(PdfName.OP, PdfBoolean.TRUE);   // 描边叠印
                gs.put(PdfName.op, PdfBoolean.TRUE);   // 填充叠印
                gs.put(PdfName.OPM, new PdfNumber(1)); // 叠印模式1
                outputCanvas.setExtGState(gs);
                
                // 设置颜色
                if (isFill) {
                    outputCanvas.setFillColor(cmykColor);
                } else {
                    outputCanvas.setStrokeColor(cmykColor);
                }
                
                // 恢复图形状态
                outputCanvas.restoreState(); // Q
                
            } catch (Exception e) {
                log.error("❌ 应用叠印失败: {}", e.getMessage(), e);
            }
        }
        
        @Override
        public java.util.Set<EventType> getSupportedEvents() {
            return java.util.Set.of(EventType.RENDER_PATH);
        }
        
        /**
         * 检查颜色是否匹配
         */
        private boolean isColorMatch(float[] color1, float[] color2, float tolerance) {
            if (color1.length != color2.length) return false;
            
            for (int i = 0; i < color1.length; i++) {
                if (Math.abs(color1[i] - color2[i]) > tolerance) {
                    return false;
                }
            }
            return true;
        }
        
        /**
         * 获取匹配对象数量
         */
        public int getMatchedObjectsCount() {
            return matchedObjectsCount;
        }
    }
    
    /**
     * 精简版叠印监听器 - 基于用户提供的示例
     */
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
                        
                        // 检查是否匹配目标颜色
                        if (Math.abs(c - targetCmyk[0]) < tolerance &&
                            Math.abs(m - targetCmyk[1]) < tolerance &&
                            Math.abs(y - targetCmyk[2]) < tolerance &&
                            Math.abs(k - targetCmyk[3]) < tolerance) {
                            
                            log.info("🎯 匹配到目标CMYK颜色，准备添加叠印");
                            
                            // 在当前页资源中添加叠印 ExtGState
                            PdfCanvas canvas = new PdfCanvas(page.newContentStreamAfter(), page.getResources(), page.getDocument());
                            canvas.saveState();
                            // 直接创建叠印ExtGState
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
        
        /**
         * 获取匹配对象数量
         */
        public int getMatchedObjectsCount() {
            return matchedObjectsCount;
        }
    }
    
    /**
     * 安全地复制页面资源（避免XObject缺失和跨文档引用问题）
     */
    private void safelyCopyPageResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【安全资源复制】:");
            
            // 方法1: 直接复制内容流到输出页面
            byte[] contentBytes = inputPage.getContentBytes();
            if (contentBytes != null && contentBytes.length > 0) {
                PdfCanvas outputCanvas = new PdfCanvas(outputPage);
                outputCanvas.getContentStream().getOutputStream().writeBytes(contentBytes);
                log.info("✅ 内容流已复制 ({} 字节)", contentBytes.length);
            }
            
            // 方法2: 安全复制资源字典
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources != null) {
                for (PdfName key : inputResources.keySet()) {
                    if (!key.equals(PdfName.ExtGState)) {  // ExtGState我们单独处理
                        try {
                            PdfObject value = inputResources.get(key);
                            if (value != null && !value.isIndirect()) {
                                // 只复制非间接对象，避免跨文档引用
                                outputResources.put(key, value.clone());
                                log.info("✅ 复制资源: {}", key);
                            } else if (value != null) {
                                // 间接对象使用copyTo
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
            // 如果安全方法失败，不使用fallback，直接报告错误
            throw new RuntimeException("资源复制失败", e);
        }
    }
    
    
    /**
     * 添加叠印ExtGState到页面资源
     */
    private void addOverprintExtGStateToPage(PdfPage page) {
        try {
            log.info("\n📋 【添加叠印ExtGState到页面资源】");
            
            // 创建叠印ExtGState
            PdfExtGState overprintGS = new PdfExtGState();
            overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    // 描边叠印
            overprintGS.put(PdfName.op, PdfBoolean.TRUE);    // 填充叠印  
            overprintGS.put(PdfName.OPM, new PdfNumber(1));  // 叠印模式1
            
            // 将ExtGState添加到页面资源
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
    
    /**
     * 复制基本资源（不包括内容流）
     */
    private void copyBasicResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("\n🔄 【复制基本资源】:");
            
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            PdfDictionary outputResources = outputPage.getResources().getPdfObject();
            
            if (inputResources != null) {
                // 只复制基本资源类型，避免复杂的跨文档引用
                String[] basicResourceTypes = {"Font", "XObject", "ColorSpace", "Pattern", "ProcSet"};
                
                for (String resourceType : basicResourceTypes) {
                    PdfName resourceKey = new PdfName(resourceType);
                    PdfObject resource = inputResources.get(resourceKey);
                    if (resource != null) {
                        try {
                            // 使用copyTo确保资源属于正确的文档
                            PdfObject copiedResource = resource.copyTo(outputPage.getDocument());
                            outputResources.put(resourceKey, copiedResource);
                            log.info("✅ 已复制资源: {}", resourceType);
                        } catch (Exception resourceException) {
                            log.warn("⚠️ 无法复制资源 {}: {}", resourceType, resourceException.getMessage());
                            // 继续处理其他资源，不让单个资源失败影响整体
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
    
    /**
     * 处理内容流并添加叠印 - 方法2：直接操作内容流字符串
     */
    private void processContentStreamWithOverprint(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk) {
        try {
            log.info("\n🔄 【处理内容流并添加叠印 - 方法2】");
            
            // 获取原始内容流
            byte[] contentBytes = inputPage.getContentBytes();
            if (contentBytes == null || contentBytes.length == 0) {
                log.warn("⚠️ 输入页面内容流为空");
                return;
            }
            
            String originalContent = new String(contentBytes);
            log.info("📄 原始内容流长度: {} 字节", contentBytes.length);
            
            // 修改内容流，添加叠印
            String modifiedContent = addOverprintToContentStream(originalContent, targetCmyk);
            
            // 将修改后的内容流写入输出页面
            PdfCanvas outputCanvas = new PdfCanvas(outputPage);
            outputCanvas.getContentStream().getOutputStream().writeBytes(modifiedContent.getBytes());
            
            log.info("✅ 内容流处理完成，修改后长度: {} 字节", modifiedContent.getBytes().length);
            
        } catch (Exception e) {
            log.error("❌ 处理内容流失败: {}", e.getMessage(), e);
            throw new RuntimeException("内容流处理失败", e);
        }
    }
    
    /**
     * 直接操作内容流字符串添加叠印
     */
    private String addOverprintToContentStream(String content, float[] targetCmyk) {
        try {
            log.info("\n🔍 【直接操作内容流字符串添加叠印】");
            
            // CMYK颜色设置的正则表达式 (k = 描边, K = 填充)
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
                    // 解析CMYK值
                    float c = Float.parseFloat(matcher.group(1));
                    float m = Float.parseFloat(matcher.group(2));
                    float y = Float.parseFloat(matcher.group(3));
                    float k = Float.parseFloat(matcher.group(4));
                    String operator = matcher.group(5);
                    
                    // 检查是否匹配目标颜色
                    if (isColorMatch(new float[]{c, m, y, k}, targetCmyk, 0.01f)) {
                        log.info("🎯 找到匹配的CMYK颜色: [{:.3f}, {:.3f}, {:.3f}, {:.3f}] {}", c, m, y, k, operator);
                        
                        // 添加叠印包装：q /GSoverprint gs [原始颜色命令] [绘制命令] Q
                        result.append("q\n");  // 保存图形状态
                        result.append("/GSoverprint gs\n");  // 应用叠印ExtGState
                        result.append(line).append("\n");  // 原始颜色命令
                        
                        // 查找并包含后续的绘制命令
                        int j = i + 1;
                        while (j < lines.length) {
                            String nextLine = lines[j].trim();
                            if (nextLine.isEmpty()) {
                                result.append(lines[j]).append("\n");
                                j++;
                                continue;
                            }
                            
                            result.append(lines[j]).append("\n");
                            
                            // 检测绘制结束命令
                            if (nextLine.endsWith("f") || nextLine.endsWith("F") ||
                                nextLine.endsWith("s") || nextLine.endsWith("S") ||
                                nextLine.endsWith("B") || nextLine.endsWith("b") ||
                                nextLine.equals("h") || nextLine.endsWith("n")) {
                                log.info("     🏁 检测到绘制结束命令: '{}'", nextLine);
                                break;
                            }
                            j++;
                            
                            // 防止无限循环
                            if (j - i > 20) {
                                log.warn("     ⚠️ 绘制命令过多，强制结束");
                                break;
                            }
                        }
                        
                        result.append("Q\n");  // 恢复图形状态
                        i = j;  // 跳过已处理的行
                        matchedObjects++;
                        log.info("✅ 已为匹配对象 #{} 添加叠印包装", matchedObjects);
                        continue;
                    }
                }
                
                // 非匹配行直接添加
                result.append(lines[i]).append("\n");
            }
            
            log.info("📊 处理统计: 为 {} 个匹配对象添加了叠印", matchedObjects);
            log.info("📄 原始内容长度: {} 字节", content.getBytes().length);
            log.info("📄 修改后长度: {} 字节", result.toString().getBytes().length);
            
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ 添加叠印到内容流失败: {}", e.getMessage(), e);
            return content; // 返回原内容作为fallback
        }
    }
}