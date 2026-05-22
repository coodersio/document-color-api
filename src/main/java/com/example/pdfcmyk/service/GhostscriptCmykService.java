package com.example.pdfcmyk.service;

import com.example.pdfcmyk.config.PdfProcessingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Ghostscript CMYK转换服务
 * 使用Ghostscript将PDF转换为CMYK颜色空间
 */
@Service
public class GhostscriptCmykService {
    
    private static final Logger log = LoggerFactory.getLogger(GhostscriptCmykService.class);
    
    // Ghostscript命令路径（可以通过配置文件配置）
    private static final String GS_COMMAND = "gs";
    private static final int GHOSTSCRIPT_TIMEOUT_SECONDS = 180;
    
    // 默认的ICC配置文件路径
    private static final String DEFAULT_ICC_PROFILE = "./icc/PSOcoated_v3.icc";

    // 🔧 显式源 RGB Profile（与 Java 对齐）
    private static final String DEFAULT_RGB_PROFILE = "./icc/default_rgb.icc";

    // 🔧 默认渲染意图和黑点补偿（与 Java 对齐）
    private static final int DEFAULT_RENDER_INTENT = 1;  // Relative Colorimetric
    private static final int DEFAULT_BLACK_POINT_COMPENSATION = 0;  // OFF

    private final IccProfileManager iccProfileManager;

    public GhostscriptCmykService(IccProfileManager iccProfileManager) {
        this.iccProfileManager = iccProfileManager;
    }
    
    /**
     * 将PDF转换为CMYK颜色空间
     *
     * @param inputPdfPath 输入PDF文件路径
     * @param outputPdfPath 输出PDF文件路径
     * @param iccProfilePath ICC配置文件路径（可选，null时不使用ICC参数）
     * @return 转换结果信息
     */
    public ConversionResult convertToCmyk(String inputPdfPath, String outputPdfPath, String iccProfilePath) {
        try {
            log.info("🎨 开始Ghostscript CMYK转换: {} -> {}", inputPdfPath, outputPdfPath);

            // 验证输入文件
            if (!Files.exists(Paths.get(inputPdfPath))) {
                return new ConversionResult(false, "输入文件不存在: " + inputPdfPath, null);
            }

            // Handle "default" marker vs custom ICC profile
            // - "default": Stage 0 uses default_cmyk.icc, Ghostscript doesn't pass ICC parameter
            // - Custom: Both sides use the same ICC profile
            String iccProfileForGhostscript = null;

            if (iccProfilePath == null) {
                // No ICC parameter
                iccProfileForGhostscript = null;
            } else if ("default".equals(iccProfilePath)) {
                // "default" marker: Stage 0 already used default_cmyk.icc, GS shouldn't pass ICC
                iccProfileForGhostscript = null;
            } else {
                // Custom ICC: both sides use the same
                iccProfileForGhostscript = iccProfilePath;
            }

            log.debug("ICC Profile: {}", iccProfileForGhostscript != null ? iccProfileForGhostscript : "default/none");

            // 构建Ghostscript命令（可能传null表示不用ICC参数）
            List<String> command = buildGsCommand(inputPdfPath, outputPdfPath, iccProfileForGhostscript);
            
            // 执行Ghostscript转换
            ProcessResult processResult = executeGsCommand(command);
            
            if (processResult.isSuccess()) {
                // 验证输出文件
                File outputFile = new File(outputPdfPath);
                if (outputFile.exists() && outputFile.length() > 0) {
                    String message = String.format("CMYK转换成功: %s (大小: %d bytes)", 
                        outputPdfPath, outputFile.length());
                    log.info("✅ {}", message);
                    return new ConversionResult(true, message, outputPdfPath);
                } else {
                    return new ConversionResult(false, "输出文件生成失败", null);
                }
            } else {
                return new ConversionResult(false, 
                    "Ghostscript转换失败: " + processResult.getErrorMessage(), null);
            }
            
        } catch (Exception e) {
            String error = "CMYK转换异常: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new ConversionResult(false, error, null);
        }
    }
    
    /**
     * 构建Ghostscript命令参数
     *
     * @param inputPath 输入PDF路径
     * @param outputPath 输出PDF路径
     * @param iccProfilePath ICC Profile路径（可以为null，此时不添加ICC参数）
     */
    private List<String> buildGsCommand(String inputPath, String outputPath, String iccProfilePath) {
        List<String> command = new ArrayList<>();

        command.add(GS_COMMAND);
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dSAFER");
        command.add("-dQUIET");
        command.add("-sDEVICE=pdfwrite");
        command.add("-dPDFSETTINGS=/prepress");
        command.add("-sProcessColorModel=DeviceCMYK");
        command.add("-sColorConversionStrategy=CMYK");

        // Add RGB Profile (explicit source)
        if (Files.exists(Paths.get(DEFAULT_RGB_PROFILE))) {
            File rgbFile = new File(DEFAULT_RGB_PROFILE);
            String absoluteRgbPath = rgbFile.getAbsolutePath();
            command.add("-sDefaultRGBProfile=" + absoluteRgbPath);
            log.debug("Using RGB Profile: {}", absoluteRgbPath);
        } else {
            log.warn("RGB Profile not found: {}", DEFAULT_RGB_PROFILE);
        }

        // Add ICC Profile if specified (output CMYK profile)
        if (iccProfilePath != null && !iccProfilePath.isEmpty()) {
            if (Files.exists(Paths.get(iccProfilePath))) {
                File iccFile = new File(iccProfilePath);
                String absoluteIccPath = iccFile.getAbsolutePath();
                command.add("-sOutputICCProfile=" + absoluteIccPath);
                log.debug("Using CMYK ICC Profile: {}", absoluteIccPath);
            } else {
                log.warn("ICC Profile not found: {}", iccProfilePath);
            }
        }

        // Rendering intent and black point compensation
        command.add("-dRenderIntent=" + DEFAULT_RENDER_INTENT);
        command.add("-dBlackPointCompensation=" + DEFAULT_BLACK_POINT_COMPENSATION);

        // Output file settings
        command.add("-o");
        command.add(outputPath);
        command.add(inputPath);

        log.debug("Ghostscript command: {}", String.join(" ", command));
        return command;
    }
    
    /**
     * 执行Ghostscript命令
     */
    private ProcessResult executeGsCommand(List<String> command) {
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            
            // 让进程使用默认的工作目录和环境变量
            // 移除macOS特定的路径设置，适合Linux生产环境
            log.debug("使用默认工作目录和环境变量");
            
            Process process = pb.start();
            
            // 读取输出
            String output = new String(process.getInputStream().readAllBytes());
            
            // 等待进程完成
            boolean finished = process.waitFor(GHOSTSCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            
            if (!finished) {
                process.destroyForcibly();
                return new ProcessResult(false, "Ghostscript执行超时 (" + GHOSTSCRIPT_TIMEOUT_SECONDS + "秒)");
            }
            
            int exitCode = process.exitValue();
            
            log.info("🔍 Ghostscript退出码: {}", exitCode);
            log.debug("📋 Ghostscript输出: {}", output);
            
            // 采用ColorConversionService的策略：不依赖退出码，检查输出文件是否存在
            // 这是因为Ghostscript在某些ICC配置文件情况下会报错但仍生成有效输出文件
            if (exitCode == 0) {
                log.info("✅ Ghostscript执行成功（退出码0）");
                return new ProcessResult(true, output);
            } else {
                log.warn("⚠️ Ghostscript报告退出码{}，但继续处理", exitCode);
                if (output.length() > 0) {
                    log.warn("⚠️ Ghostscript输出: {}", output);
                }
                // 即使退出码非0，也返回成功，让上层代码检查输出文件存在性
                return new ProcessResult(true, "Ghostscript完成（退出码" + exitCode + "），输出文件检查由上层代码负责");
            }
            
        } catch (IOException e) {
            String error = "执行Ghostscript命令失败: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new ProcessResult(false, error);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            String error = "Ghostscript执行被中断: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new ProcessResult(false, error);
        }
    }
    
    /**
     * 检查Ghostscript是否可用
     */
    public boolean isGhostscriptAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder(GS_COMMAND, "--version");
            Process process = pb.start();
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            
            if (finished && process.exitValue() == 0) {
                String version = new String(process.getInputStream().readAllBytes()).trim();
                log.info("✅ Ghostscript可用: {}", version);
                return true;
            } else {
                log.warn("⚠️ Ghostscript不可用或版本检查失败");
                return false;
            }
        } catch (Exception e) {
            log.warn("⚠️ Ghostscript检查失败: {}", e.getMessage());
            return false;
        }
    }
    
    /**
     * 转换结果类
     */
    public static class ConversionResult {
        private final boolean success;
        private final String message;
        private final String outputPath;
        
        public ConversionResult(boolean success, String message, String outputPath) {
            this.success = success;
            this.message = message;
            this.outputPath = outputPath;
        }
        
        public boolean isSuccess() { return success; }
        public String getMessage() { return message; }
        public String getOutputPath() { return outputPath; }
        
        @Override
        public String toString() {
            return String.format("ConversionResult{success=%s, message='%s', outputPath='%s'}", 
                success, message, outputPath);
        }
    }
    
    /**
     * 使用增强配置将PDF转换为指定颜色空间
     * 
     * @param inputPdfPath 输入PDF文件路径
     * @param outputPdfPath 输出PDF文件路径
     * @param config PDF处理配置
     * @return 转换结果信息
     */
    public ConversionResult convertWithConfig(String inputPdfPath, String outputPdfPath, PdfProcessingConfig config) {
        try {
            log.info("🎨 开始增强配置Ghostscript转换: {} -> {}", inputPdfPath, outputPdfPath);
            log.info("📋 使用配置: {}", config);
            
            // 验证输入文件
            if (!Files.exists(Paths.get(inputPdfPath))) {
                return new ConversionResult(false, "输入文件不存在: " + inputPdfPath, null);
            }
            
            // 验证配置
            if (!config.isValid()) {
                return new ConversionResult(false, "无效的PDF处理配置", null);
            }
            
            // 构建增强的Ghostscript命令
            List<String> command = buildEnhancedGsCommand(inputPdfPath, outputPdfPath, config);
            
            // 执行前再次检查输入文件状态
            File inputFile = new File(inputPdfPath);
            if (!inputFile.exists()) {
                return new ConversionResult(false, "执行前发现输入文件不存在: " + inputPdfPath, null);
            }
            if (!inputFile.canRead()) {
                return new ConversionResult(false, "输入文件无法读取: " + inputPdfPath, null);
            }
            log.debug("输入文件状态: 存在={}, 可读={}, 大小={}bytes", 
                inputFile.exists(), inputFile.canRead(), inputFile.length());
            
            // 执行Ghostscript转换
            ProcessResult processResult = executeGsCommand(command);
            
            if (processResult.isSuccess()) {
                // 验证输出文件
                File outputFile = new File(outputPdfPath);
                if (outputFile.exists() && outputFile.length() > 0) {
                    String message = String.format("增强配置转换成功: %s (大小: %d bytes, 配置: %s)", 
                        outputPdfPath, outputFile.length(), config.toString());
                    log.info("✅ {}", message);
                    return new ConversionResult(true, message, outputPdfPath);
                } else {
                    return new ConversionResult(false, "输出文件生成失败", null);
                }
            } else {
                return new ConversionResult(false, 
                    "增强配置Ghostscript转换失败: " + processResult.getErrorMessage(), null);
            }
            
        } catch (Exception e) {
            String error = "增强配置转换异常: " + e.getMessage();
            log.error("❌ {}", error, e);
            return new ConversionResult(false, error, null);
        }
    }
    
    /**
     * 构建降采样参数（参考Node.js代码逻辑）
     */
    private String buildDownsamplingParams(PdfProcessingConfig.ImageDownsampling imageDownsampling, String colorMode) {
        if (imageDownsampling == PdfProcessingConfig.ImageDownsampling.NONE) {
            return "-dDownsampleColorImages=false -dDownsampleGrayImages=false -dDownsampleMonoImages=false";
        } else {
            int dpi = imageDownsampling.getDpi();
            if ("Gray".equals(colorMode)) {
                return String.format("-dDownsampleGrayImages=true -dGrayImageResolution=%d -dDownsampleMonoImages=true -dMonoImageResolution=%d", 
                    dpi, dpi);
            } else {
                return String.format("-dDownsampleColorImages=true -dColorImageDownsampleThreshold=1.0 -dColorImageResolution=%d -dDownsampleGrayImages=true -dGrayImageResolution=%d", 
                    dpi, dpi);
            }
        }
    }
    
    /**
     * 构建增强的Ghostscript命令参数
     */
    private List<String> buildEnhancedGsCommand(String inputPath, String outputPath, PdfProcessingConfig config) {
        List<String> command = new ArrayList<>();
        
        command.add(GS_COMMAND);
        command.add("-dNOPAUSE");
        command.add("-dBATCH");
        command.add("-dSAFER");
        command.add("-dQUIET");
        command.add("-sDEVICE=pdfwrite");
        command.add("-dPDFSETTINGS=/prepress");
        
        // 颜色模式映射（参考Node.js代码）
        String colorMode = config.getColorConversion().getValue().toUpperCase();
        String colorStrategy = colorMode;
        
        // 修正颜色模式映射
        if ("GRAY".equals(colorMode) || "GREY".equals(colorMode)) {
            colorMode = "Gray";
            colorStrategy = "Gray";
        } else if ("RGB".equals(colorMode)) {
            colorMode = "RGB";
            colorStrategy = "RGB";
        } else {
            colorMode = "CMYK";
            colorStrategy = "CMYK";
        }
        
        log.info("🎨 颜色模式映射: colorMode={}, colorStrategy={}", colorMode, colorStrategy);
        
        // 动态设置颜色转换参数
        command.add("-sProcessColorModel=Device" + colorMode);
        command.add("-sColorConversionStrategy=" + colorStrategy);

        // 🔧 显式源 RGB Profile（与 Java 对齐）- 仅对 CMYK 模式
        if ("CMYK".equals(colorMode)) {
            if (Files.exists(Paths.get(DEFAULT_RGB_PROFILE))) {
                File rgbFile = new File(DEFAULT_RGB_PROFILE);
                String absoluteRgbPath = rgbFile.getAbsolutePath();
                command.add("-sDefaultRGBProfile=" + absoluteRgbPath);
                log.info("📄 使用源 RGB Profile: {} (绝对路径: {})", DEFAULT_RGB_PROFILE, absoluteRgbPath);
            } else {
                log.warn("⚠️ 源 RGB Profile 不存在: {}", DEFAULT_RGB_PROFILE);
            }
        }

        // 构建降采样参数（参考Node.js代码）
        String downsamplingParams = buildDownsamplingParams(config.getImageDownsampling(), colorMode);
        if (downsamplingParams != null && !downsamplingParams.isEmpty()) {
            String[] params = downsamplingParams.split(" ");
            for (String param : params) {
                if (!param.trim().isEmpty()) {
                    command.add(param.trim());
                }
            }
            log.info("📷 应用图像下采样设置: {}", downsamplingParams);
        }
        
        // ICC配置文件设置（仅对CMYK模式）
        if (config.getColorConversion() == PdfProcessingConfig.ColorConversion.CMYK) {
            String iccProfilePath = null;

            // 处理自定义ICC配置文件
            if (config.isUsingCustomIccProfile()) {
                iccProfilePath = iccProfileManager.resolveIccProfilePath(
                        config.getCustomIccProfile(),
                        config.getCustomIccFileId()
                );
                if (iccProfilePath == null) {
                    log.warn("⚠️ 自定义ICC配置文件不存在，使用默认CMYK设置: {}", config.getCustomIccProfile());
                } else if (Files.exists(Paths.get(iccProfilePath))) {
                    File iccFile = new File(iccProfilePath);
                    String absoluteIccPath = iccFile.getAbsolutePath();
                    command.add("-sOutputICCProfile=" + absoluteIccPath);
                    log.info("📄 使用自定义输出ICC配置文件: {}", absoluteIccPath);
                } else {
                    log.warn("⚠️ 自定义ICC配置文件不可读，使用默认CMYK设置: {}", iccProfilePath);
                }
            } else if (config.getIccProfile() != null) {
                iccProfilePath = config.getIccProfile().getFilePath();

                // 检查是否为"default"类型，如果是则不添加ICC参数
                if ("default".equals(config.getIccProfile().getValue())) {
                    log.info("📄 使用Ghostscript默认CMYK设置（未指定ICC配置文件）");
                } else if (Files.exists(Paths.get(iccProfilePath))) {
                    File iccFile = new File(iccProfilePath);
                    String absoluteIccPath = iccFile.getAbsolutePath();
                    command.add("-sOutputICCProfile=" + absoluteIccPath);
                    log.info("📄 重新启用ICC配置文件: {} ({}) 绝对路径: {}", iccProfilePath, config.getIccProfile().getFullName(), absoluteIccPath);
                } else {
                    log.warn("⚠️ ICC配置文件不存在，使用默认CMYK设置: {}", iccProfilePath);
                }
            } else {
                log.info("📄 未指定ICC配置文件，使用Ghostscript默认CMYK设置");
            }

            // 🔧 渲染意图和黑点补偿（与 Java 对齐）
            command.add("-dRenderIntent=" + DEFAULT_RENDER_INTENT);
            command.add("-dBlackPointCompensation=" + DEFAULT_BLACK_POINT_COMPENSATION);
            log.info("🎨 渲染意图: {} (Relative Colorimetric), 黑点补偿: {} (OFF)",
                DEFAULT_RENDER_INTENT, DEFAULT_BLACK_POINT_COMPENSATION);
        }
        
        // 输出文件设置 - 使用绝对路径（与ColorConversionService保持一致）
        File inputFile = new File(inputPath);
        File outputFile = new File(outputPath);
        String absoluteInputPath = inputFile.getAbsolutePath();
        String absoluteOutputPath = outputFile.getAbsolutePath();
        
        command.add("-o");
        command.add(absoluteOutputPath);
        command.add(absoluteInputPath);
        
        log.info("🔧 使用绝对路径: 输入={}, 输出={}", absoluteInputPath, absoluteOutputPath);
        log.info("🔧 增强Ghostscript命令: {}", String.join(" ", command));
        return command;
    }
    
    /**
     * 进程执行结果类
     */
    private static class ProcessResult {
        private final boolean success;
        private final String errorMessage;
        
        public ProcessResult(boolean success, String errorMessage) {
            this.success = success;
            this.errorMessage = errorMessage;
        }
        
        public boolean isSuccess() { return success; }
        public String getErrorMessage() { return errorMessage; }
    }
}
