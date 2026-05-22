package com.example.pdfcmyk.service;

import com.itextpdf.kernel.pdf.*;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.colors.DeviceCmyk;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.PathRenderInfo;
import com.example.pdfcmyk.dto.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.TimeUnit;





@Service
public class ColorConversionService {
    
    private static final Logger log = LoggerFactory.getLogger(ColorConversionService.class);
    private static final int GHOSTSCRIPT_TIMEOUT_SECONDS = 180;
    private static final Path BASE_TEMP_DIR = initBaseTempDir();
    
    @Autowired
    private IccProfileManager iccProfileManager;
    
    


    private static final int COLOR_BLOCK_SIZE = 50;
    
    


    private static final int COLORS_PER_ROW = 10;
    
    


    private static final int PAGE_MARGIN = 20;
    
    





    public RgbaToCmykResponse convertRgbaToCmyk(RgbaToCmykRequest request) {
        long startTime = System.currentTimeMillis();
        RgbaToCmykResponse response = new RgbaToCmykResponse();
        Path workspace = null;

        try {
            log.info("开始RGBA到CMYK颜色转换，颜色数量: {}",
                    request != null && request.getRgbaColors() != null ? request.getRgbaColors().size() : 0);
            
            
            if (!validateRequest(request)) {
                response.setSuccess(false);
                response.setErrorMessage("请求参数验证失败");
                return response;
            }
            
            workspace = createRequestWorkspace("color-conversion-");
            String filePrefix = "color_conversion_" + UUID.randomUUID().toString().replace("-", "");
            int previewSize = resolveImageSize(request.getImageSize());
            
            
            String iccProfilePath = resolveIccProfile(request);
            log.info("使用ICC配置文件: {}", iccProfilePath != null ? iccProfilePath : "默认(无ICC)");
            
            
            List<RgbaToCmykResponse.ColorMapping> colorMappings = new ArrayList<>();
            
            for (int i = 0; i < request.getRgbaColors().size(); i++) {
                RgbaColor rgbaColor = request.getRgbaColors().get(i);
                log.info("处理第{}个颜色: {} RGBA({},{},{},{})", i+1, rgbaColor.getColorId(),
                        rgbaColor.getR(), rgbaColor.getG(), rgbaColor.getB(), rgbaColor.getA());
                
                
                String colorId = rgbaColor.getColorId() != null ? rgbaColor.getColorId() : ("color_" + i);
                String safeColorId = safeFileToken(colorId);
                String singleRgbaPdfPath = createSingleColorPdf(
                        rgbaColor,
                        workspace.resolve(filePrefix + "_" + safeColorId + "_rgba.pdf").toString()
                );
                log.debug("创建单色PDF: {} for colorId: {}", singleRgbaPdfPath, colorId);
                
                
                String singleCmykPdfPath = convertToCmykWithGhostscript(
                        singleRgbaPdfPath,
                        iccProfilePath,
                        workspace.resolve(filePrefix + "_" + safeColorId + "_cmyk.pdf").toString()
                );
                log.debug("转换单色CMYK PDF: {} for colorId: {}", singleCmykPdfPath, colorId);
                
                
                CmykColor extractedCmyk = extractSingleCmykColorImproved(singleCmykPdfPath, rgbaColor);
                
                
                RgbaToCmykResponse.ColorMapping mapping = new RgbaToCmykResponse.ColorMapping(
                    rgbaColor, extractedCmyk, rgbaColor.getColorId());
                colorMappings.add(mapping);
                
                log.info("✅ 单独处理完成 [{}]: RGBA({},{},{},{}) -> CMYK({:.2f},{:.2f},{:.2f},{:.2f})", 
                         colorId, rgbaColor.getR(), rgbaColor.getG(), 
                         rgbaColor.getB(), rgbaColor.getA(), 
                         extractedCmyk.getC(), extractedCmyk.getM(), 
                         extractedCmyk.getY(), extractedCmyk.getK());
                
                
                cleanupTempFiles(singleRgbaPdfPath, singleCmykPdfPath); 
                log.debug("🗑️ 已清理临时文件: RGB={}, CMYK={}", singleRgbaPdfPath, singleCmykPdfPath);
            }
            
            
            log.info("开始生成预览图步骤...");
            generatePreviewImages(
                    colorMappings,
                    workspace,
                    filePrefix,
                    previewSize,
                    request.getOutputIccProfile(),
                    request.getCustomIccFileId()
            );
            log.info("预览图生成步骤完成");
            
            
            response.setSuccess(true);
            response.setColorMappings(colorMappings);
            response.setUsedIccProfile(resolveDisplayIccProfile(request, iccProfilePath));
            response.setProcessedColors(colorMappings.size());
            response.setProcessingTimeMs(System.currentTimeMillis() - startTime);
            
            log.info("RGBA到CMYK转换完成，处理了{}个颜色，耗时{}ms", 
                    colorMappings.size(), response.getProcessingTimeMs());
            
            
            log.debug("🗑️ 所有单个临时文件已在处理过程中清理完成");
            
        } catch (Exception e) {
            log.error("RGBA到CMYK转换失败", e);
            response.setSuccess(false);
            response.setErrorMessage("转换失败: " + e.getMessage());
            response.setProcessingTimeMs(System.currentTimeMillis() - startTime);
        } finally {
            cleanupWorkspace(workspace);
        }
        
        return response;
    }
    
    


    private boolean validateRequest(RgbaToCmykRequest request) {
        if (request == null) {
            log.error("转换请求为空");
            return false;
        }
        
        if (request.getRgbaColors() == null || request.getRgbaColors().isEmpty()) {
            log.error("RGBA颜色数组为空");
            return false;
        }
        
        if (request.getRgbaColors().size() > 1000) {
            log.error("颜色数量过多: {}, 最大支持1000个", request.getRgbaColors().size());
            return false;
        }

        if (request.getImageSize() != null && (request.getImageSize() < 10 || request.getImageSize() > 500)) {
            log.error("预览图尺寸无效: {}", request.getImageSize());
            return false;
        }
        
        
        for (int i = 0; i < request.getRgbaColors().size(); i++) {
            RgbaColor color = request.getRgbaColors().get(i);
            if (color == null || !color.isValid()) {
                log.error("无效的RGBA颜色 at index {}: {}", i, color);
                return false;
            }
            
            
            if (color.getColorId() == null || color.getColorId().trim().isEmpty()) {
                color.setColorId("color_" + i);
            }
        }
        
        return true;
    }
    
    


    private String createSingleColorPdf(RgbaColor color, String fileName) throws Exception {
        String pdfPath = fileName;
        log.debug("创建单色PDF: {} for color {}", pdfPath, color.getColorId());
        
        
        PdfWriter writer = new PdfWriter(pdfPath);
        PdfDocument pdfDoc = new PdfDocument(writer);
        
        
        PdfPage page = pdfDoc.addNewPage(PageSize.A4);
        
        
        Rectangle pageRect = page.getPageSize();
        double pageWidth = pageRect.getWidth();
        double pageHeight = pageRect.getHeight();
        
        
        addColorRectangle(page, 0, 0, pageWidth, pageHeight, color);
        
        
        pdfDoc.close();
        
        log.debug("单色PDF创建成功: {} for color {} RGBA({},{},{},{})", 
                 pdfPath, color.getColorId(), color.getR(), color.getG(), color.getB(), color.getA());
        return pdfPath;
    }
    
    


    private String createColorBlocksPdf(List<RgbaColor> colors, String filename) throws Exception {
        String pdfPath = filename;
        
        
        PageSize a4 = PageSize.A4;
        double pageWidth = a4.getWidth(); 
        double pageHeight = a4.getHeight(); 
        
        log.info("创建PDF页面尺寸: {}x{}, 颜色数量: {}", pageWidth, pageHeight, colors.size());
        
        
        PdfWriter writer = new PdfWriter(pdfPath);
        PdfDocument pdfDoc = new PdfDocument(writer);
        PdfPage page = pdfDoc.addNewPage(a4);
        
        
        double blockSize = 50; 
        double margin = 10; 
        double startX = 50; 
        double startY = 700; 
        int blocksPerRow = 8; 
        
        for (int i = 0; i < colors.size(); i++) {
            RgbaColor color = colors.get(i);
            
            
            int row = i / blocksPerRow;
            int col = i % blocksPerRow;
            
            double x = startX + col * (blockSize + margin);
            double y = startY - row * (blockSize + margin);
            
            
            if (y < blockSize) {
                
                page = pdfDoc.addNewPage(a4);
                startY = 700;
                row = 0;
                y = startY - row * (blockSize + margin);
            }
            
            
            addColorRectangle(page, x, y, blockSize, blockSize, color);
        }
        
        
        pdfDoc.close();
        
        log.info("成功创建颜色块PDF: {} (包含{}个颜色块)", pdfPath, colors.size());
        return pdfPath;
    }
    
    


    private void addColorRectangle(PdfPage page, double x, double y, double width, double height, RgbaColor color) {
        try {
            PdfCanvas canvas = new PdfCanvas(page);
            
            
            float r = color.getR() / 255.0f;
            float g = color.getG() / 255.0f;
            float b = color.getB() / 255.0f;
            
            
            canvas.setFillColor(new DeviceRgb(r, g, b))
                  .rectangle(x, y, width, height)
                  .fill();
            
            log.debug("添加颜色块: ({},{}) RGB({},{},{}) Alpha:{} ID:{}", 
                     x, y, color.getR(), color.getG(), color.getB(), color.getA(), color.getColorId());
                     
        } catch (Exception e) {
            log.error("添加颜色矩形失败: {}", e.getMessage());
        }
    }
    
    


    private void addColorLabel(PdfPage page, double x, double y, String label, RgbaColor color) {
        try {
            
            log.debug("颜色标签: {} at ({},{})", label, x, y);
            
        } catch (Exception e) {
            log.debug("添加颜色标签失败: {}", e.getMessage());
        }
    }
    
    


    private String resolveIccProfile(RgbaToCmykRequest request) {
        if ((request.getOutputIccProfile() == null || request.getOutputIccProfile().isBlank())
                && (request.getCustomIccFileId() == null || request.getCustomIccFileId().isBlank())) {
            return null;
        }

        
        String profilePath = iccProfileManager.resolveIccProfilePath(
            request.getOutputIccProfile(), 
            request.getCustomIccFileId()
        );
        
        
        if (profilePath != null && iccProfileManager.validateIccProfile(profilePath)) {
            log.info("使用ICC配置文件: {}", profilePath);
            return profilePath;
        }
        
        
        log.warn("指定的ICC配置文件无效: {}, 使用默认设置", request.getOutputIccProfile());
        return null;
    }

    private String resolveDisplayIccProfile(RgbaToCmykRequest request, String resolvedPath) {
        if (resolvedPath == null) {
            return "默认";
        }
        if (request.getCustomIccFileId() != null && !request.getCustomIccFileId().isBlank()) {
            return "Custom ICC Profile (" + request.getCustomIccFileId() + ")";
        }
        if (request.getOutputIccProfile() != null && request.getOutputIccProfile().startsWith("custom:")) {
            return "Custom ICC Profile (" + request.getOutputIccProfile().substring("custom:".length()) + ")";
        }
        return iccProfileManager.getDisplayName(request.getOutputIccProfile());
    }
    
    


    private String convertToCmykWithGhostscript(String inputPdfPath, String iccProfilePath, String outputFilename) throws Exception {
        String outputPdfPath = outputFilename;
        
        
        File inputFile = new File(inputPdfPath);
        File outputFile = new File(outputPdfPath);
        String absoluteInputPath = inputFile.getAbsolutePath();
        String absoluteOutputPath = outputFile.getAbsolutePath();
        
        
        List<String> command = new ArrayList<>();
        command.add("gs");
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dSAFER");
        command.add("-dQUIET");
        command.add("-sDEVICE=pdfwrite");
        command.add("-dPDFSETTINGS=/prepress");
        command.add("-sProcessColorModel=DeviceCMYK");
        command.add("-sColorConversionStrategy=CMYK");
        
        
        if (iccProfilePath != null) {
            File iccFile = new File(iccProfilePath);
            if (iccFile.exists()) {
                String absoluteIccPath = iccFile.getAbsolutePath();
                command.add("-sOutputICCProfile=" + absoluteIccPath);
                log.info("使用CMYK ICC配置文件: {}", absoluteIccPath);
            } else {
                log.warn("ICC配置文件不存在: {}, 使用默认设置", iccProfilePath);
            }
        }
        
        command.add("-o");
        command.add(absoluteOutputPath);
        command.add(absoluteInputPath);
        
        log.debug("执行Ghostscript命令: {}", String.join(" ", command));
        log.debug("输入文件: {}, 输出文件: {}", absoluteInputPath, absoluteOutputPath);
        
        
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);
        
        
        
        Process process = processBuilder.start();
        
        
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
                log.debug("GS输出: {}", line);
            }
        }
        
        
        boolean finished = process.waitFor(GHOSTSCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Ghostscript转换超时 (" + GHOSTSCRIPT_TIMEOUT_SECONDS + "秒)");
        }
        
        int exitCode = process.exitValue();
        
        
        if (outputFile.exists() && outputFile.length() > 0) {
            log.info("Ghostscript转换成功: {} -> {} (大小: {} bytes)", 
                    inputPdfPath, outputPdfPath, outputFile.length());
        } else {
            log.error("Ghostscript转换失败，退出码: {}", exitCode);
            log.error("Ghostscript输出: {}", output.toString());
            throw new RuntimeException("Ghostscript转换失败 - 输出文件不存在或为空");
        }
        
        return outputPdfPath;
    }
    
    


    private List<RgbaToCmykResponse.ColorMapping> extractCmykColors(String cmykPdfPath, List<RgbaColor> originalColors) throws Exception {
        List<RgbaToCmykResponse.ColorMapping> mappings = new ArrayList<>();
        
        log.info("开始解析CMYK PDF提取颜色值: {}", cmykPdfPath);
        
        
        try (PdfReader reader = new PdfReader(cmykPdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader)) {
            
            List<CmykColor> extractedCmykColors = new ArrayList<>();
            
            
            for (int pageNum = 1; pageNum <= pdfDoc.getNumberOfPages(); pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);
                log.debug("处理第{}页，提取CMYK颜色", pageNum);
                
                
                CmykColorExtractor extractor = new CmykColorExtractor();
                PdfCanvasProcessor processor = new PdfCanvasProcessor(extractor);
                processor.processPageContent(page);
                
                List<CmykColor> pageColors = extractor.getExtractedColors();
                extractedCmykColors.addAll(pageColors);
                
                log.debug("第{}页提取到{}个CMYK颜色", pageNum, pageColors.size());
            }
            
            log.info("从PDF中提取到{}个CMYK颜色", extractedCmykColors.size());
            
            
            
            List<CmykColor> usedCmykColors = new ArrayList<>(extractedCmykColors);
            
            for (int i = 0; i < originalColors.size(); i++) {
                RgbaColor originalRgba = originalColors.get(i);
                CmykColor extractedCmyk = null;
                
                
                
                if (!usedCmykColors.isEmpty()) {
                    
                    extractedCmyk = usedCmykColors.remove(0);
                    extractedCmyk.setColorId(originalRgba.getColorId());
                    log.debug("使用提取的CMYK颜色: {} -> C:{:.2f}, M:{:.2f}, Y:{:.2f}, K:{:.2f}", 
                             originalRgba.getColorId(), extractedCmyk.getC(), extractedCmyk.getM(), 
                             extractedCmyk.getY(), extractedCmyk.getK());
                } else {
                    
                    extractedCmyk = convertRgbToCmykFallback(originalRgba);
                    log.warn("未提取到CMYK颜色，使用后备转换: {} -> C:{:.2f}, M:{:.2f}, Y:{:.2f}, K:{:.2f}", 
                             originalRgba.getColorId(), extractedCmyk.getC(), extractedCmyk.getM(), 
                             extractedCmyk.getY(), extractedCmyk.getK());
                }
                
                RgbaToCmykResponse.ColorMapping mapping = new RgbaToCmykResponse.ColorMapping(
                    originalRgba, extractedCmyk, originalRgba.getColorId());
                mappings.add(mapping);
                
                log.debug("颜色映射完成: {} RGBA({},{},{},{}) -> CMYK({:.2f},{:.2f},{:.2f},{:.2f})", 
                         originalRgba.getColorId(),
                         originalRgba.getR(), originalRgba.getG(), originalRgba.getB(), originalRgba.getA(),
                         extractedCmyk.getC(), extractedCmyk.getM(), extractedCmyk.getY(), extractedCmyk.getK());
            }
            
            
            if (extractedCmykColors.size() < originalColors.size()) {
                log.warn("提取的CMYK颜色数量({})少于原始RGBA颜色数量({})，使用后备转换补充", 
                        extractedCmykColors.size(), originalColors.size());
            } else {
                log.info("成功提取所有{}个CMYK颜色", originalColors.size());
            }
        }
        
        return mappings;
    }
    
    


    private CmykColor extractSingleCmykColor(String cmykPdfPath, RgbaColor originalColor) throws Exception {
        log.debug("开始从单个PDF提取CMYK颜色: {}", cmykPdfPath);
        
        try (PdfReader reader = new PdfReader(cmykPdfPath);
             PdfDocument pdfDoc = new PdfDocument(reader)) {
            
            
            for (int pageNum = 1; pageNum <= pdfDoc.getNumberOfPages(); pageNum++) {
                PdfPage page = pdfDoc.getPage(pageNum);
                
                
                CmykColorExtractor extractor = new CmykColorExtractor();
                PdfCanvasProcessor processor = new PdfCanvasProcessor(extractor);
                processor.processPageContent(page);
                
                List<CmykColor> extractedColors = extractor.getExtractedColors();
                
                
                if (!extractedColors.isEmpty()) {
                    CmykColor cmykColor = extractedColors.get(0);
                    cmykColor.setColorId(originalColor.getColorId());
                    
                    log.info("🎯 从单个PDF提取CMYK颜色: {} -> C={:.2f}%, M={:.2f}%, Y={:.2f}%, K={:.2f}% (来源文件: {})", 
                             originalColor.getColorId(), cmykColor.getC(), cmykColor.getM(), 
                             cmykColor.getY(), cmykColor.getK(), cmykPdfPath);
                    
                    return cmykColor;
                }
            }
        }
        
        
        log.warn("⚠️  未能从PDF提取CMYK颜色，使用后备转换: {} RGBA({},{},{},{}) - PDF路径: {}", 
                originalColor.getColorId(), originalColor.getR(), originalColor.getG(), 
                originalColor.getB(), originalColor.getA(), cmykPdfPath);
        return convertRgbToCmykFallback(originalColor);
    }
    
    



    private CmykColor extractSingleCmykColorImproved(String cmykPdfPath, RgbaColor originalColor) throws Exception {
        log.debug("开始改进的CMYK颜色提取: {}", cmykPdfPath);
        
        
        try {
            CmykColor itextResult = extractSingleCmykColor(cmykPdfPath, originalColor);
            
            
            if (isValidCmykResult(itextResult, originalColor)) {
                log.info("✅ iText提取成功: {} -> C={:.3f}, M={:.3f}, Y={:.3f}, K={:.3f}", 
                        originalColor.getColorId(), itextResult.getC(), itextResult.getM(), 
                        itextResult.getY(), itextResult.getK());
                return itextResult;
            }
        } catch (Exception e) {
            log.warn("iText提取失败: {}", e.getMessage());
        }
        
        
        try {
            CmykColor gsResult = extractCmykWithGhostscriptAnalysis(cmykPdfPath, originalColor);
            if (gsResult != null && isValidCmykResult(gsResult, originalColor)) {
                log.info("✅ Ghostscript分析成功: {} -> C={:.3f}, M={:.3f}, Y={:.3f}, K={:.3f}", 
                        originalColor.getColorId(), gsResult.getC(), gsResult.getM(), 
                        gsResult.getY(), gsResult.getK());
                return gsResult;
            }
        } catch (Exception e) {
            log.warn("Ghostscript分析失败: {}", e.getMessage());
        }
        
        
        log.warn("⚠️ 所有提取方法失败，使用后备转换算法: {}", originalColor.getColorId());
        return convertRgbToCmykFallback(originalColor);
    }
    
    


    private boolean isValidCmykResult(CmykColor cmyk, RgbaColor original) {
        if (cmyk == null) return false;
        
        
        if (cmyk.getC() < 0 || cmyk.getC() > 100 ||
            cmyk.getM() < 0 || cmyk.getM() > 100 ||
            cmyk.getY() < 0 || cmyk.getY() > 100 ||
            cmyk.getK() < 0 || cmyk.getK() > 100) {
            return false;
        }
        
        
        double totalInk = cmyk.getC() + cmyk.getM() + cmyk.getY() + cmyk.getK();
        if (totalInk > 400) { 
            log.warn("CMYK总墨量过高: {:.1f}%", totalInk);
            return false;
        }
        
        return true;
    }
    
    


    private CmykColor extractCmykWithGhostscriptAnalysis(String cmykPdfPath, RgbaColor originalColor) throws Exception {
        
        List<String> command = new ArrayList<>();
        command.add("gs");
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dSAFER");
        command.add("-dQUIET");
        command.add("-sDEVICE=txtwrite");
        command.add("-dTextFormat=0");
        command.add("-sOutputFile=-");
        command.add(cmykPdfPath);
        
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();
            
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("setcmykcolor") || line.contains(" k") || line.contains(" K")) {
                        output.append(line).append("\n");
                    }
                }
            }
            
            process.waitFor(10, TimeUnit.SECONDS);
            
            
            return parseCmykFromGsOutput(output.toString(), originalColor);
            
        } catch (Exception e) {
            log.debug("Ghostscript分析失败: {}", e.getMessage());
            return null;
        }
    }
    
    


    private CmykColor parseCmykFromGsOutput(String gsOutput, RgbaColor originalColor) {
        try {
            
            String[] lines = gsOutput.split("\n");
            for (String line : lines) {
                line = line.trim();
                
                
                if (line.matches(".*\\d+\\.\\d+\\s+\\d+\\.\\d+\\s+\\d+\\.\\d+\\s+\\d+\\.\\d+\\s+(setcmykcolor|k|K).*")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length >= 4) {
                        try {
                            double c = Double.parseDouble(parts[0]) * 100;
                            double m = Double.parseDouble(parts[1]) * 100;
                            double y = Double.parseDouble(parts[2]) * 100;
                            double k = Double.parseDouble(parts[3]) * 100;
                            
                            CmykColor cmyk = new CmykColor(c, m, y, k);
                            cmyk.setColorId(originalColor.getColorId());
                            return cmyk;
                        } catch (NumberFormatException e) {
                            continue; 
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.debug("解析Ghostscript输出失败: {}", e.getMessage());
        }
        
        return null;
    }

    



    private CmykColor convertRgbToCmykFallback(RgbaColor rgba) {
        
        double r = rgba.getR() / 255.0;
        double g = rgba.getG() / 255.0;
        double b = rgba.getB() / 255.0;
        
        
        double k = 1 - Math.max(Math.max(r, g), b);
        
        
        double c, m, y;
        if (k >= 0.99) {
            c = m = y = 0;
        } else {
            c = (1 - r - k) / (1 - k);
            m = (1 - g - k) / (1 - k);
            y = (1 - b - k) / (1 - k);
        }
        
        
        c = Math.max(0, Math.min(100, c * 100));
        m = Math.max(0, Math.min(100, m * 100));
        y = Math.max(0, Math.min(100, y * 100));
        k = Math.max(0, Math.min(100, k * 100));
        
        CmykColor cmykColor = new CmykColor(c, m, y, k);
        cmykColor.setColorId(rgba.getColorId());
        
        return cmykColor;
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
    
    






    private void generatePreviewImages(
            List<RgbaToCmykResponse.ColorMapping> colorMappings,
            Path workspace,
            String filePrefix,
            int imageSize,
            String iccProfile,
            String customIccFileId
    ) {
        try {
            log.info("开始生成{}个颜色的预览图", colorMappings.size());
            
            for (int i = 0; i < colorMappings.size(); i++) {
                RgbaToCmykResponse.ColorMapping mapping = colorMappings.get(i);
                CmykColor cmykColor = mapping.getConvertedCmyk();
                
                try {
                    String previewBase64 = generateSingleColorPreviewWithSize(
                            cmykColor,
                            i,
                            workspace,
                            filePrefix,
                            imageSize,
                            iccProfile,
                            customIccFileId
                    );
                    mapping.setPreviewImageBase64(previewBase64);
                    
                    log.debug("为颜色{}生成预览图成功: CMYK({}, {}, {}, {})", 
                            i, cmykColor.getC(), cmykColor.getM(), cmykColor.getY(), cmykColor.getK());
                            
                } catch (Exception e) {
                    log.warn("为颜色{}生成预览图失败: {}", i, e.getMessage());
                    
                }
            }
            
            log.info("预览图生成完成");
            
        } catch (Exception e) {
            log.error("生成预览图时出错", e);
            
        }
    }
    
    
    




    private void createSingleColorPdf(CmykColor cmykColor, String outputPath) throws Exception {
        
        PdfWriter writer = new PdfWriter(outputPath);
        PdfDocument pdfDoc = new PdfDocument(writer);
        
        
        Rectangle customSize = new Rectangle(50, 50);
        PdfPage page = pdfDoc.addNewPage(new PageSize(customSize));
        
        
        Rectangle pageRect = page.getPageSize();
        log.debug("PDF页面尺寸: {}x{} 点", pageRect.getWidth(), pageRect.getHeight());
        
        
        PdfCanvas canvas = new PdfCanvas(page);
        
        
        float c = (float) (cmykColor.getC() / 100.0);
        float m = (float) (cmykColor.getM() / 100.0);
        float y = (float) (cmykColor.getY() / 100.0);
        float k = (float) (cmykColor.getK() / 100.0);
        
        
        canvas.setFillColor(new DeviceCmyk(c, m, y, k))
              .rectangle(0, 0, 50, 50)
              .fill();
        
        log.debug("创建CMYK色块: 尺寸=50x50点, CMYK=({}, {}, {}, {})", c, m, y, k);
        
        
        pdfDoc.close();
        
        
        File pdfFile = new File(outputPath);
        if (!pdfFile.exists() || pdfFile.length() == 0) {
            throw new RuntimeException("PDF文件创建失败: " + outputPath);
        }
        log.debug("PDF文件创建成功: {}, 大小: {} bytes", outputPath, pdfFile.length());
    }
    
    




    private void convertPdfToImage(String pdfPath, String imagePath) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("gs");
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dQUIET");
        command.add("-sDEVICE=png16m");
        command.add("-dTextAlphaBits=4");
        command.add("-dGraphicsAlphaBits=4");
        command.add("-g50x50"); 
        command.add("-r72"); 
        command.add("-dUseCropBox"); 
        command.add("-dFIXEDMEDIA"); 
        command.add("-dNOPLATFONTS"); 
        command.add("-dNOSAFER"); 
        command.add("-o");
        command.add(imagePath);
        command.add(pdfPath);
        
        log.debug("执行Ghostscript图片转换命令: {}", String.join(" ", command));
        
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        Process process = processBuilder.start();
        
        
        boolean finished = process.waitFor(GHOSTSCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Ghostscript图片转换超时 (" + GHOSTSCRIPT_TIMEOUT_SECONDS + "秒)");
        }
        
        if (process.exitValue() != 0) {
            throw new RuntimeException("Ghostscript图片转换失败，退出码: " + process.exitValue());
        }
        
        
        File imageFile = new File(imagePath);
        if (!imageFile.exists() || imageFile.length() == 0) {
            throw new RuntimeException("生成的预览图文件无效");
        }
    }

    




    public CmykPreviewResponse generateCmykPreview(CmykPreviewRequest request) {
        long startTime = System.currentTimeMillis();
        CmykPreviewResponse response = new CmykPreviewResponse();
        Path workspace = null;
        
        try {
            log.info("开始生成CMYK颜色预览图: CMYK({}, {}, {}, {})",
                    request != null && request.getCmyk() != null ? request.getCmyk().getC() : "null",
                    request != null && request.getCmyk() != null ? request.getCmyk().getM() : "null",
                    request != null && request.getCmyk() != null ? request.getCmyk().getY() : "null",
                    request != null && request.getCmyk() != null ? request.getCmyk().getK() : "null");
	            
            
            if (request == null || !request.isValid()) {
                response.setSuccess(false);
                response.setErrorMessage("CMYK颜色参数无效");
                return response;
            }

            workspace = createRequestWorkspace("cmyk-preview-");
            String filePrefix = "cmyk_preview_" + UUID.randomUUID().toString().replace("-", "");
            int previewSize = resolveImageSize(request.getImageSize());
            
            
            CMYK cmykDto = request.getCmyk();
            CmykColor cmykColor = new CmykColor(
                cmykDto.getC(), cmykDto.getM(), cmykDto.getY(), cmykDto.getK()
            );
            
            String previewBase64 = generateSingleColorPreviewWithSize(
                cmykColor,
                0,
                workspace,
                filePrefix,
                previewSize,
                request.getOutputIccProfile(),
                null
            );
            
            
            response.setSuccess(true);
            response.setCmykColor(cmykDto);
            response.setPreviewImageBase64(previewBase64);
            response.setImageSize(previewSize);
            response.setProcessingTimeMs(System.currentTimeMillis() - startTime);
            
            
            if (request.getOutputIccProfile() != null && 
                !"default".equalsIgnoreCase(request.getOutputIccProfile())) {
                response.setUsedIccProfile(iccProfileManager.getDisplayName(request.getOutputIccProfile()));
            } else {
                response.setUsedIccProfile("默认");
            }
            
            log.info("CMYK预览图生成成功，耗时: {}ms", response.getProcessingTimeMs());
            
        } catch (Exception e) {
            log.error("CMYK预览图生成失败", e);
            response.setSuccess(false);
            response.setErrorMessage("预览图生成失败: " + e.getMessage());
            response.setProcessingTimeMs(System.currentTimeMillis() - startTime);
        } finally {
            cleanupWorkspace(workspace);
        }
        
        return response;
    }
    
    








    private String generateSingleColorPreviewWithSize(
            CmykColor cmykColor,
            int index,
            Path workspace,
            String filePrefix,
            int imageSize,
            String iccProfile,
            String customIccFileId
    ) throws Exception {
        log.debug("生成CMYK预览图: CMYK({}, {}, {}, {})", 
                cmykColor.getC(), cmykColor.getM(), cmykColor.getY(), cmykColor.getK());
        
        String singleColorPdfPath = workspace.resolve(filePrefix + "_preview_" + index + ".pdf").toString();
        createSingleColorPdfWithSize(cmykColor, singleColorPdfPath, imageSize);
        
        
        String previewImagePath = workspace.resolve(filePrefix + "_preview_" + index + ".png").toString();
        convertPdfToImageWithSize(singleColorPdfPath, previewImagePath, imageSize, iccProfile, customIccFileId);
        
        
        byte[] imageBytes = Files.readAllBytes(Paths.get(previewImagePath));
        String base64Image = Base64.getEncoder().encodeToString(imageBytes);
        
        log.debug("CMYK预览图生成完成: {} bytes", imageBytes.length);
        return "data:image/png;base64," + base64Image;
    }
    

    





    private void createSingleColorPdfWithSize(CmykColor cmykColor, String outputPath, int size) throws Exception {
        
        PdfWriter writer = new PdfWriter(outputPath);
        PdfDocument pdfDoc = new PdfDocument(writer);
        
        Rectangle customSize = new Rectangle(size, size);
        PdfPage page = pdfDoc.addNewPage(new PageSize(customSize));
        
        
        PdfCanvas canvas = new PdfCanvas(page);
        
        
        float c = (float) (cmykColor.getC() / 100.0);
        float m = (float) (cmykColor.getM() / 100.0);
        float y = (float) (cmykColor.getY() / 100.0);
        float k = (float) (cmykColor.getK() / 100.0);
        
        
        canvas.setFillColor(new DeviceCmyk(c, m, y, k))
              .rectangle(0, 0, size, size)
              .fill();
        
        
        log.debug("创建PDF色块: 尺寸={}x{}, CMYK=({}, {}, {}, {})", size, size, c, m, y, k);
        
        
        pdfDoc.close();
        
        
        File pdfFile = new File(outputPath);
        if (!pdfFile.exists() || pdfFile.length() == 0) {
            throw new RuntimeException("PDF文件创建失败: " + outputPath);
        }
        log.debug("PDF文件创建成功: {}, 大小: {} bytes", outputPath, pdfFile.length());
    }
    
    






    private void convertPdfToImageWithSize(
            String pdfPath,
            String imagePath,
            int imageSize,
            String iccProfile,
            String customIccFileId
    ) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("gs");
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dQUIET");
        command.add("-sDEVICE=png16m");
        command.add("-dTextAlphaBits=4");
        command.add("-dGraphicsAlphaBits=4");
        command.add("-g" + imageSize + "x" + imageSize); 
        command.add("-dPDFFitPage"); 
        command.add("-r72"); 
        
        
        if (iccProfile != null && !"default".equalsIgnoreCase(iccProfile)) {
            String iccProfilePath = iccProfileManager.resolveIccProfilePath(iccProfile, customIccFileId);
            if (iccProfilePath != null) {
                File iccFile = new File(iccProfilePath);
                String absoluteIccPath = iccFile.getAbsolutePath();
                command.add("-sProcessColorModel=DeviceCMYK");
                command.add("-sOutputICCProfile=" + absoluteIccPath);
                log.debug("使用ICC配置文件进行预览图生成: {}", absoluteIccPath);
            } else {
                log.warn("ICC配置文件未找到: {}, 使用默认设置", iccProfile);
            }
        } else {
            log.debug("使用默认ICC设置生成预览图");
        }
        
        command.add("-o");
        command.add(imagePath);
        command.add(pdfPath);
        
        log.debug("执行Ghostscript图片转换命令: {}", String.join(" ", command));
        
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        Process process = processBuilder.start();
        
        
        boolean finished = process.waitFor(GHOSTSCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Ghostscript图片转换超时 (" + GHOSTSCRIPT_TIMEOUT_SECONDS + "秒)");
        }
        
        if (process.exitValue() != 0) {
            throw new RuntimeException("Ghostscript图片转换失败，退出码: " + process.exitValue());
        }
        
        
        File imageFile = new File(imagePath);
        if (!imageFile.exists() || imageFile.length() == 0) {
            throw new RuntimeException("生成的预览图文件无效");
        }
    }

    private int resolveImageSize(Integer imageSize) {
        if (imageSize == null) {
            return 50;
        }
        if (imageSize < 10 || imageSize > 500) {
            throw new IllegalArgumentException("imageSize must be between 10 and 500");
        }
        return imageSize;
    }

    private String safeFileToken(String value) {
        if (value == null || value.isBlank()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        String sanitized = value.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitized.isBlank()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        return sanitized.length() > 80 ? sanitized.substring(0, 80) : sanitized;
    }

    private void cleanupWorkspace(Path workspace) {
        if (workspace == null || !Files.exists(workspace)) {
            return;
        }
        try (var stream = Files.walk(workspace)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("无法删除临时路径 {}: {}", path, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("清理请求临时目录失败 {}: {}", workspace, e.getMessage());
        }
    }

    


    private void cleanupTempFiles(String... filePaths) {
        for (String filePath : filePaths) {
            try {
                if (filePath != null) {
                    File file = new File(filePath);
                    if (file.exists()) {
                        boolean deleted = file.delete();
                        if (deleted) {
                            log.debug("清理临时文件: {}", filePath);
                        } else {
                            log.warn("无法删除临时文件: {}", filePath);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("清理临时文件时出错: {} - {}", filePath, e.getMessage());
            }
        }
    }
    
    


    private static class CmykColorExtractor implements IEventListener {
        private List<CmykColor> extractedColors = new ArrayList<>();
        
        @Override
        public void eventOccurred(IEventData data, EventType type) {
            if (type == EventType.RENDER_PATH) {
                PathRenderInfo pathInfo = (PathRenderInfo) data;
                
                
                if (pathInfo.getFillColor() instanceof DeviceCmyk) {
                    DeviceCmyk cmykColor = (DeviceCmyk) pathInfo.getFillColor();
                    
                    
                    double c = cmykColor.getColorValue()[0] * 100;
                    double m = cmykColor.getColorValue()[1] * 100;
                    double y = cmykColor.getColorValue()[2] * 100;
                    double k = cmykColor.getColorValue()[3] * 100;
                    
                    CmykColor color = new CmykColor(c, m, y, k);
                    extractedColors.add(color);
                }
            }
        }
        
        @Override
        public Set<EventType> getSupportedEvents() {
            return Set.of(EventType.RENDER_PATH);
        }
        
        public List<CmykColor> getExtractedColors() {
            return new ArrayList<>(extractedColors);
        }
    }
}
