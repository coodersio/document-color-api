package com.example.pdfcmyk.service;

import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.extgstate.PdfExtGState;
import com.itextpdf.kernel.geom.PageSize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;





@Service
public class SpotColorOverprintService {
    
    private static final Logger log = LoggerFactory.getLogger(SpotColorOverprintService.class);
    
    








    public boolean processSpotColorOverprint(String inputPath, String outputPath, float[] targetCmyk, String spotColorName) throws Exception {
        PdfDocument inputPdf = null;
        PdfDocument outputPdf = null;
        
        try {
            log.info("\n" + "=".repeat(80));
            log.info("🎨 【开始专色叠印处理 - 专用方法】");
            log.info("📄 输入文件: {}", inputPath);
            log.info("📄 输出文件: {}", outputPath);
            log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
                targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
            log.info("🌈 专色名称: {}", spotColorName);
            
            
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
                    
                    
                    log.info("🔧 开始处理页面 {} 专色叠印...", pageNum);
                    processPageSpotColorOverprint(inputPage, outputPage, targetCmyk, spotColorName);
                    log.info("✅ 页面 {} 专色叠印处理完成", pageNum);
                    
                } catch (Exception pageException) {
                    log.error("❌ 处理第 {} 页时发生错误: {}", pageNum, pageException.getMessage(), pageException);
                    
                }
            }
            
            log.info("\n📊 【输出PDF分析】:");
            log.info("   - 输出路径: {}", outputPath);
            log.info("   - 页数: {}", outputPdf.getNumberOfPages());
            log.info("   - 输出PDF已生成");
            
            log.info("\n" + "=".repeat(80));
            log.info("✅ 专色叠印处理完成: {}", outputPath);
            return true;
            
        } finally {
            if (outputPdf != null) {
                try {
                    outputPdf.close();
                    log.debug("🔐 输出PDF文档已关闭");
                } catch (Exception e) {
                    log.warn("⚠️ 关闭输出PDF时出错: {}", e.getMessage());
                }
            }
            if (inputPdf != null) {
                try {
                    inputPdf.close();
                    log.debug("🔐 输入PDF文档已关闭");
                } catch (Exception e) {
                    log.warn("⚠️ 关闭输入PDF时出错: {}", e.getMessage());
                }
            }
        }
    }
    
    







    private void processPageSpotColorOverprint(PdfPage inputPage, PdfPage outputPage, float[] targetCmyk, String spotColorName) throws Exception {
        log.info("🔧 【页面专色叠印处理开始】");
        
        
        analyzePageResources(inputPage, "输入页面");
        
        
        log.info("\n📋 【添加叠印ExtGState到页面资源】");
        PdfExtGState overprintGS = new PdfExtGState();
        overprintGS.put(PdfName.OP, PdfBoolean.TRUE);    
        overprintGS.put(PdfName.op, PdfBoolean.TRUE);    
        overprintGS.put(PdfName.OPM, new PdfNumber(1));  
        
        log.info("✨ 创建新的ExtGState字典");
        
        
        PdfDictionary resources = outputPage.getResources().getPdfObject();
        PdfDictionary extGStateDict = resources.getAsDictionary(PdfName.ExtGState);
        if (extGStateDict == null) {
            extGStateDict = new PdfDictionary();
            resources.put(PdfName.ExtGState, extGStateDict);
            log.info("✨ 创建新的ExtGState字典");
        }
        extGStateDict.put(new PdfName("GSoverprint"), overprintGS.getPdfObject());
        log.info("✅ 叠印ExtGState已添加: GSoverprint");
        
        
        log.info("\n🔄 【复制资源并扩展ExtGState - 专色叠印】:");
        copyPageResourcesWithOverprintExtension(inputPage, outputPage);
        log.info("✅ 基本资源复制并扩展完成");
        
        
        log.info("\n🔄 【处理内容流并添加专色叠印 - 保留透明度】");
        
        
        byte[] originalContent = inputPage.getContentBytes();
        String contentString = new String(originalContent);
        log.info("📄 原始内容流长度: {} 字节", originalContent.length);
        
        
        String modifiedContent = addOverprintToSpotColorContentWithExtGStatePreservation(contentString, targetCmyk, spotColorName, inputPage, outputPage);
        log.info("✅ 内容流处理完成（透明度已保留），修改后长度: {} 字节", modifiedContent.getBytes().length);
        
        
        PdfStream contentStream = new PdfStream(modifiedContent.getBytes());
        outputPage.put(PdfName.Contents, contentStream);
        
        
        analyzePageResources(outputPage, "输出页面");
        
        log.info("✅ 页面专色叠印处理完成");
    }
    
    


    private void copyPageResourcesWithOverprintExtension(PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔄 【复制资源并扩展ExtGState - 专色】");
            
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
                        
                        log.info("✅ 创建扩展ExtGState: {} -> {} (专色叠印+保留透明度)", gsName.getValue(), extendedGsName.getValue());
                        
                        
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
            
            log.info("✅ 专色页面资源复制并扩展完成");
            
        } catch (Exception e) {
            log.error("❌ 专色资源复制扩展失败: {}", e.getMessage(), e);
        }
    }
    
    


    private String addOverprintToSpotColorContentWithExtGStatePreservation(String content, float[] targetCmyk, String spotColorName, PdfPage inputPage, PdfPage outputPage) {
        try {
            log.info("🔍 【专色ExtGState保留处理内容流】");

            
            String encodedSpotColorName = encodePdfName(spotColorName);
            log.info("📋 专色名称编码: '{}' -> '{}'", spotColorName, encodedSpotColorName);

            
            java.util.regex.Pattern spotPatternCs = java.util.regex.Pattern.compile("/(" + java.util.regex.Pattern.quote(encodedSpotColorName) + ")\\s+(cs|CS)");
            java.util.regex.Pattern spotPatternScn = java.util.regex.Pattern.compile("([0-9\\.]+)\\s+(scn|SCN)");
            
            java.util.regex.Pattern gsPattern = java.util.regex.Pattern.compile("/([A-Za-z0-9_]+)\\s+gs");
            
            StringBuilder result = new StringBuilder();
            String[] lines = content.split("\n");
            int matchedObjects = 0;
            String currentGsName = null; 
            boolean inSpotColorSequence = false;
            String currentSpotColorName = null;
            
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                
                java.util.regex.Matcher gsMatcher = gsPattern.matcher(line);
                if (gsMatcher.find()) {
                    currentGsName = gsMatcher.group(1);
                    
                }
                
                
                java.util.regex.Matcher csMatcher = spotPatternCs.matcher(line);
                if (csMatcher.find()) {
                    currentSpotColorName = csMatcher.group(1);
                    String spaceOperator = csMatcher.group(2);
                    inSpotColorSequence = true;
                    
                    log.debug("🌈 发现专色空间设置: /{} {}", currentSpotColorName, spaceOperator);
                    result.append(line).append("\n");
                    continue;
                }
                
                
                java.util.regex.Matcher scnMatcher = spotPatternScn.matcher(line);
                if (scnMatcher.find() && inSpotColorSequence && currentSpotColorName != null) {
                    String density = scnMatcher.group(1);
                    String colorOperator = scnMatcher.group(2);

                    
                    if (currentSpotColorName.equals(encodedSpotColorName)) {
                        matchedObjects++;
                        log.info("🎯 找到匹配专色颜色: {} {} (专色: {}, 第{}个)",
                            density, colorOperator, currentSpotColorName, matchedObjects);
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
                        log.info("✅ 已为匹配专色对象 #{} 添加叠印包装（保留ExtGState）", matchedObjects);
                        
                        i = j;  
                        inSpotColorSequence = false;
                        continue;
                    }
                    
                    
                    inSpotColorSequence = false;
                }
                
                
                result.append(line).append("\n");
            }
            
            log.info("📊 专色ExtGState保留处理完成: 找到 {} 个匹配对象", matchedObjects);
            return result.toString();
            
        } catch (Exception e) {
            log.error("❌ 专色ExtGState保留处理失败: {}", e.getMessage(), e);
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
    
    


    private boolean isDrawingEndCommand(String command) {
        
        return command.equals("f") || command.equals("F") || command.equals("f*") ||
               command.equals("S") || command.equals("s") || 
               command.equals("B") || command.equals("b") || command.equals("B*") || command.equals("b*") ||
               command.equals("h") || command.equals("n");
    }
    
    







    private String addOverprintToSpotColorContent(String content, float[] targetCmyk, String spotColorName) {
        log.info("\n🔍 【专色叠印内容流处理】");

        
        String encodedSpotColorName = encodePdfName(spotColorName);
        log.info("📋 专色名称编码: '{}' -> '{}'", spotColorName, encodedSpotColorName);

        
        
        
        String spotPatternOneLine = "/(" + java.util.regex.Pattern.quote(encodedSpotColorName) + ")\\s+(cs|CS)\\s+([0-9\\.]+)\\s+(scn|SCN)";
        String spotPatternCs = "/(" + java.util.regex.Pattern.quote(encodedSpotColorName) + ")\\s+(cs|CS)";
        String spotPatternScn = "([0-9\\.]+)\\s+(scn|SCN)";
        
        java.util.regex.Pattern spotPatternOneLineCompiled = java.util.regex.Pattern.compile(spotPatternOneLine);
        java.util.regex.Pattern spotPatternCsCompiled = java.util.regex.Pattern.compile(spotPatternCs);
        java.util.regex.Pattern spotPatternScnCompiled = java.util.regex.Pattern.compile(spotPatternScn);
        
        StringBuilder result = new StringBuilder();
        String[] lines = content.split("\n");
        int totalLines = lines.length;
        int spotColorCount = 0;
        int matchedObjects = 0;
        
        log.info("📊 内容流总行数: {}", totalLines);
        log.info("🎯 目标CMYK: [{:.3f}, {:.3f}, {:.3f}, {:.3f}]", 
            targetCmyk[0], targetCmyk[1], targetCmyk[2], targetCmyk[3]);
        log.info("🌈 目标专色: {}", spotColorName);
        
        boolean inSpotColorSequence = false;
        String currentSpotColorName = null;
        
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            boolean foundMatch = false;
            
            
            java.util.regex.Matcher csMatcher = spotPatternCsCompiled.matcher(line);
            if (csMatcher.find()) {
                currentSpotColorName = csMatcher.group(1);
                String spaceOperator = csMatcher.group(2);  
                inSpotColorSequence = true;
                
                log.info("🌈 发现专色空间设置 (行{}): /{} {} - 完整行: '{}'", 
                    i+1, currentSpotColorName, spaceOperator, line);
                
                
                result.append(line).append("\n");
                continue;
            }
            
            
            java.util.regex.Matcher scnMatcher = spotPatternScnCompiled.matcher(line);
            if (scnMatcher.find() && inSpotColorSequence && currentSpotColorName != null) {
                spotColorCount++;
                String density = scnMatcher.group(1);
                String colorOperator = scnMatcher.group(2);  
                
                log.info("🌈 第{}个专色颜色设置 (行{}): {} {} (专色: {}) - 完整行: '{}'",
                    spotColorCount, i+1, density, colorOperator, currentSpotColorName, line);

                
                if (currentSpotColorName.equals(encodedSpotColorName)) {
                    foundMatch = true;
                    log.info("🎯 ✅ 找到匹配的专色目标颜色！为此对象添加叠印...");
                }
                
                
                inSpotColorSequence = false;
                currentSpotColorName = null;
            }
            
            
            java.util.regex.Matcher oneLineMatcher = spotPatternOneLineCompiled.matcher(line);
            if (oneLineMatcher.find()) {
                spotColorCount++;
                String colorName = oneLineMatcher.group(1);
                String spaceOperator = oneLineMatcher.group(2);  
                String density = oneLineMatcher.group(3);
                String colorOperator = oneLineMatcher.group(4);  
                
                log.info("🌈 第{}个专色颜色（一行）(行{}): /{} {} {} {} - 完整行: '{}'",
                    spotColorCount, i+1, colorName, spaceOperator, density, colorOperator, line);

                
                if (colorName.equals(encodedSpotColorName)) {
                    foundMatch = true;
                    log.info("🎯 ✅ 找到匹配的专色目标颜色！为此对象添加叠印...");
                }
            }
            
            if (foundMatch) {
                
                result.append("q\n");  
                result.append("/GSoverprint gs\n");  
                result.append(line).append("\n");  
                
                log.info("   🔧 已添加: q");
                log.info("   🔧 已添加: /GSoverprint gs");
                log.info("   🔧 已添加颜色命令: {}", line);
                
                
                int j = i + 1;
                int drawingCommandsAdded = 0;
                log.info("   🔍 寻找相关绘制命令...");
                
                while (j < lines.length) {
                    String nextLine = lines[j].trim();
                    result.append(nextLine).append("\n");
                    drawingCommandsAdded++;
                    
                    log.info("     📝 添加绘制命令 #{}: '{}'", drawingCommandsAdded, nextLine);
                    
                    
                    if (nextLine.endsWith("f") || nextLine.endsWith("F") || 
                        nextLine.endsWith("s") || nextLine.endsWith("S") ||
                        nextLine.endsWith("B") || nextLine.endsWith("b") ||
                        nextLine.equals("h") || nextLine.endsWith("n")) {
                        log.info("     🏁 检测到绘制结束命令: '{}'", nextLine);
                        break;
                    }
                    j++;
                    
                    
                    if (drawingCommandsAdded > 20) {
                        log.warn("     ⚠️ 绘制命令过多，强制结束");
                        break;
                    }
                }
                
                result.append("Q\n");  
                log.info("   🔧 已添加: Q (恢复图形状态)");
                log.info("   📊 本次添加了 {} 个绘制命令", drawingCommandsAdded);
                
                i = j;  
                matchedObjects++;
                log.info("✅ 已为匹配专色对象 #{} 添加叠印包装", matchedObjects);
                continue;
            }
            
            
            result.append(line).append("\n");
        }
        
        log.info("📊 处理统计: 发现{}个专色，为 {} 个匹配对象添加了叠印", 
            spotColorCount, matchedObjects);
        log.info("📄 原始内容长度: {} 字节", content.getBytes().length);
        log.info("📄 修改后长度: {} 字节", result.toString().getBytes().length);
        
        return result.toString();
    }
    
    


    private void copyPageResources(PdfPage inputPage, PdfPage outputPage) {
        try {
            PdfDictionary inputResources = inputPage.getResources().getPdfObject();
            if (inputResources == null) {
                log.warn("⚠️ 输入页面资源为null");
                return;
            }
            
            
            for (PdfName key : inputResources.keySet()) {
                if (!key.equals(PdfName.ExtGState)) {  
                    PdfObject value = inputResources.get(key);
                    if (value != null) {
                        
                        PdfObject copiedValue = value.copyTo(outputPage.getDocument());
                        outputPage.getResources().getPdfObject().put(key, copiedValue);
                        log.info("✅ 已复制资源: {}", key);
                    }
                }
            }
        } catch (Exception e) {
            log.error("❌ 复制页面资源失败: {}", e.getMessage(), e);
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
                } else if (key.equals(PdfName.ColorSpace)) {
                    PdfDictionary colorSpaceDict = resources.getAsDictionary(PdfName.ColorSpace);
                    if (colorSpaceDict != null) {
                        log.info("     🌈 ColorSpace: {} 个颜色空间", colorSpaceDict.size());
                        for (PdfName csKey : colorSpaceDict.keySet()) {
                            log.info("       - {}: {}", csKey, colorSpaceDict.get(csKey));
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

    









    private String encodePdfName(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }

        
        
        String encoded = name.replace(" ", "#20");

        log.debug("🔤 PDF Name编码: '{}' -> '{}'", name, encoded);
        return encoded;
    }
}