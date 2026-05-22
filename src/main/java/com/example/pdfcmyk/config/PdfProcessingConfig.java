package com.example.pdfcmyk.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * PDF处理配置类
 * 管理颜色转换、ICC配置文件和图像下采样设置
 */
public class PdfProcessingConfig {
    
    private static final Logger log = LoggerFactory.getLogger(PdfProcessingConfig.class);
    
    /**
     * 颜色转换模式
     */
    public enum ColorConversion {
        CMYK("cmyk", "CMYK色彩空间", "专业印刷、印前处理"),
        RGB("rgb", "RGB色彩空间", "数字显示、网页用途"),
        GRAY("gray", "灰度色彩空间", "黑白印刷、报纸印刷");
        
        private final String value;
        private final String displayName;
        private final String description;
        
        ColorConversion(String value, String displayName, String description) {
            this.value = value;
            this.displayName = displayName;
            this.description = description;
        }
        
        public String getValue() { return value; }
        public String getDisplayName() { return displayName; }
        public String getDescription() { return description; }
        
        public static ColorConversion fromString(String value) {
            if (value == null) return CMYK;
            for (ColorConversion cc : ColorConversion.values()) {
                if (cc.value.equalsIgnoreCase(value)) {
                    return cc;
                }
            }
            log.warn("⚠️ 未知的颜色转换模式: {}, 使用默认CMYK", value);
            return CMYK;
        }
    }
    
    /**
     * 图像下采样设置
     */
    public enum ImageDownsampling {
        NONE("none", null, "不进行下采样", "最高", "最大", "高质量印刷品"),
        DPI_600("600", 600, "600 DPI", "极高", "大", "精美印刷品、艺术品"),
        DPI_300("300", 300, "300 DPI", "高", "中等", "标准印刷，最常用"),
        DPI_150("150", 150, "150 DPI", "中等", "小", "快速打印、草稿"),
        DPI_96("96", 96, "96 DPI", "中等", "小", "标准屏幕显示"),
        DPI_72("72", 72, "72 DPI", "低", "最小", "网页显示、电子阅读");
        
        private final String value;
        private final Integer dpi;
        private final String displayName;
        private final String quality;
        private final String fileSize;
        private final String useCase;
        
        ImageDownsampling(String value, Integer dpi, String displayName, 
                         String quality, String fileSize, String useCase) {
            this.value = value;
            this.dpi = dpi;
            this.displayName = displayName;
            this.quality = quality;
            this.fileSize = fileSize;
            this.useCase = useCase;
        }
        
        public String getValue() { return value; }
        public Integer getDpi() { return dpi; }
        public String getDisplayName() { return displayName; }
        public String getQuality() { return quality; }
        public String getFileSize() { return fileSize; }
        public String getUseCase() { return useCase; }
        
        public static ImageDownsampling fromString(String value) {
            if (value == null) return NONE;
            for (ImageDownsampling id : ImageDownsampling.values()) {
                if (id.value.equalsIgnoreCase(value)) {
                    return id;
                }
            }
            log.warn("⚠️ 未知的图像下采样设置: {}, 使用默认none", value);
            return NONE;
        }
    }
    
    /**
     * ICC配置文件选项
     */
    public enum IccProfile {
        ISO_COATED_V2("iso-coated-v2", "ISO Coated v2 (ECI)", "欧洲", "欧洲标准涂布纸印刷", "广泛兼容，色域适中", "ISOcoated_v2_300_eci.icc"),
        ISO_COATED_V2_300("iso-coated-v2-300", "ISO Coated v2 300% (ECI)", "欧洲", "欧洲标准涂布纸印刷", "总墨量300%", "ISOcoated_v2_300_eci.icc"),
        FOGRA39("fogra39", "FOGRA39", "欧洲", "欧洲标准涂布纸印刷", "高兼容", "CoatedFOGRA39.icc"),
        FOGRA51("fogra51", "PSO Coated v3", "德国", "德国印刷标准", "推荐默认，色彩准确", "PSOcoated_v3.icc"),
        FOGRA59("fogra59", "FOGRA59 / eciCMYK v2", "欧洲", "通用印刷标准", "国际化项目", "eciCMYK_v2.icc"),
        PSO_COATED_V3("pso-coated-v3", "PSO Coated v3", "德国", "德国印刷标准", "推荐默认，色彩准确", "./icc/PSOcoated_v3.icc"),
        COATED_FOGRA39("coated-fogra39", "Coated FOGRA39", "欧洲", "高质量涂布纸", "色彩饱和度高", "CoatedFOGRA39.icc"),
        US_WEB_COATED("us-web-coated", "US Web Coated SWOP", "美国", "美国网页涂布纸", "美国市场标准", "USWebCoatedSWOP.icc"),
        JAPAN_COLOR("japan-color", "Japan Color 2001 Coated", "日本", "日本颜色标准", "亚洲市场适用", "JapanColor2001Coated.icc"),
        JAPAN_COLOR_2011("japan-color-2011", "Japan Color 2011 Coated", "日本", "日本颜色标准", "亚洲市场适用", "JapanColor2011Coated.icc"),
        JAPAN_COLOR_2003_WEB("japan-color-2003-web", "Japan Color 2003 Web Coated", "日本", "日本轮转/网页涂布纸", "亚洲市场适用", "JapanColor2003WebCoated.icc"),
        JAPAN_COLOR_2001_UNCOATED("japan-color-2001-uncoated", "Japan Color 2001 Uncoated", "日本", "日本非涂布纸", "亚洲市场适用", "JapanColor2001Uncoated.icc"),
        JAPAN_COLOR_2002_NEWSPAPER("japan-color-2002-newspaper", "Japan Color 2002 Newspaper", "日本", "日本报纸印刷", "亚洲市场适用", "JapanColor2002Newspaper.icc"),
        ECI_CMYK_V2("eci-cmyk-v2", "ECI CMYK v2", "国际", "通用印刷标准", "国际化项目", "eciCMYK_v2.icc"),
        DEFAULT("default", "系统默认", "通用", "快速处理", "无特殊要求时使用", "PSOcoated_v3.icc");
        
        private final String value;
        private final String fullName;
        private final String region;
        private final String useCase;
        private final String features;
        private final String filePath;
        
        IccProfile(String value, String fullName, String region, String useCase, String features, String filePath) {
            this.value = value;
            this.fullName = fullName;
            this.region = region;
            this.useCase = useCase;
            this.features = features;
            this.filePath = filePath;
        }
        
        public String getValue() { return value; }
        public String getFullName() { return fullName; }
        public String getRegion() { return region; }
        public String getUseCase() { return useCase; }
        public String getFeatures() { return features; }
        public String getFilePath() {
            Path configuredPath = Paths.get(filePath);
            if (configuredPath.isAbsolute()) {
                return configuredPath.normalize().toString();
            }

            String profilesDir = System.getenv("ICC_PROFILES_DIR");
            if (profilesDir == null || profilesDir.isBlank()) {
                profilesDir = System.getProperty("icc.profiles.dir");
            }
            if (profilesDir == null || profilesDir.isBlank()) {
                profilesDir = "./icc";
            }

            String filename = configuredPath.getFileName().toString();
            return Paths.get(profilesDir, filename).toAbsolutePath().normalize().toString();
        }
        
        public static IccProfile fromString(String value) {
            if (value == null) return PSO_COATED_V3;
            for (IccProfile profile : IccProfile.values()) {
                if (profile.value.equalsIgnoreCase(value)) {
                    return profile;
                }
            }
            log.warn("⚠️ 未知的ICC配置文件: {}, 使用默认pso-coated-v3", value);
            return PSO_COATED_V3;
        }
    }
    
    /**
     * 处理配置
     */
    private final ColorConversion colorConversion;
    private final ImageDownsampling imageDownsampling;
    private final IccProfile iccProfile;
    private final String customIccProfile; // 支持custom:uuid格式
    private final String customIccFileId;  // 单独的custom ICC文件ID
    
    public PdfProcessingConfig(String colorConversion, String imageDownsampling, String outputIccProfile) {
        this(colorConversion, imageDownsampling, outputIccProfile, null);
    }
    
    public PdfProcessingConfig(String colorConversion, String imageDownsampling, String outputIccProfile, String customIccFileId) {
        this.colorConversion = ColorConversion.fromString(colorConversion);
        this.imageDownsampling = ImageDownsampling.fromString(imageDownsampling);
        this.customIccFileId = customIccFileId;
        
        // 处理custom ICC profile
        if (customIccFileId != null) {
            this.customIccProfile = "custom:" + customIccFileId;
            this.iccProfile = null; // custom profile时不使用预定义profile
            log.info("📋 PDF处理配置: 颜色转换={}, 图像下采样={}, 自定义ICC配置文件={}", 
                this.colorConversion.getDisplayName(), 
                this.imageDownsampling.getDisplayName(),
                this.customIccProfile);
        } else if (outputIccProfile != null && outputIccProfile.startsWith("custom:")) {
            this.customIccProfile = outputIccProfile;
            this.iccProfile = null; // custom profile时不使用预定义profile
            log.info("📋 PDF处理配置: 颜色转换={}, 图像下采样={}, 自定义ICC配置文件={}", 
                this.colorConversion.getDisplayName(), 
                this.imageDownsampling.getDisplayName(),
                this.customIccProfile);
        } else {
            this.iccProfile = IccProfile.fromString(outputIccProfile);
            this.customIccProfile = null;
            log.info("📋 PDF处理配置: 颜色转换={}, 图像下采样={}, ICC配置文件={}", 
                this.colorConversion.getDisplayName(), 
                this.imageDownsampling.getDisplayName(),
                this.iccProfile.getFullName());
        }
    }
    
    public ColorConversion getColorConversion() { return colorConversion; }
    public ImageDownsampling getImageDownsampling() { return imageDownsampling; }
    public IccProfile getIccProfile() { return iccProfile; }
    public String getCustomIccProfile() { return customIccProfile; }
    public String getCustomIccFileId() { return customIccFileId; }

    /**
     * 是否使用系统默认ICC配置文件
     */
    public boolean isUsingDefaultIccProfile() {
        return !isUsingCustomIccProfile() && iccProfile != null && iccProfile == IccProfile.DEFAULT;
    }
    
    /**
     * 是否使用自定义ICC配置文件
     */
    public boolean isUsingCustomIccProfile() {
        return customIccProfile != null;
    }
    
    /**
     * 获取ICC配置文件名称（用于显示）
     */
    public String getIccProfileDisplayName() {
        if (customIccProfile != null) {
            return "Custom ICC Profile (" + customIccProfile + ")";
        } else if (iccProfile != null) {
            return iccProfile.getFullName();
        } else {
            return "Unknown ICC Profile";
        }
    }
    
    /**
     * 验证配置是否有效
     */
    public boolean isValid() {
        return colorConversion != null && imageDownsampling != null && 
               (iccProfile != null || customIccProfile != null);
    }
    
    /**
     * 获取Ghostscript颜色转换策略
     */
    public String getGhostscriptColorStrategy() {
        switch (colorConversion) {
            case CMYK:
                return "CMYK";
            case RGB:
                return "RGB";
            case GRAY:
                return "Gray";
            default:
                return "CMYK";
        }
    }
    
    /**
     * 获取Ghostscript设备参数
     */
    public String getGhostscriptDevice() {
        return "pdfwrite";
    }
    
    /**
     * 获取图像下采样参数
     */
    public String getImageDownsamplingParams() {
        if (imageDownsampling == ImageDownsampling.NONE) {
            return "-dConvertImagesToIndexed=false -dDownsampleColorImages=false -dDownsampleGrayImages=false -dDownsampleMonoImages=false";
        } else {
            Integer dpi = imageDownsampling.getDpi();
            return String.format(
                "-dDownsampleColorImages=true -dColorImageResolution=%d " +
                "-dDownsampleGrayImages=true -dGrayImageResolution=%d " +
                "-dDownsampleMonoImages=true -dMonoImageResolution=%d",
                dpi, dpi, dpi);
        }
    }
    
    /**
     * 获取处理模式参数
     */
    public String getProcessColorModel() {
        switch (colorConversion) {
            case CMYK:
                return "/DeviceCMYK";
            case RGB:
                return "/DeviceRGB";
            case GRAY:
                return "/DeviceGray";
            default:
                return "/DeviceCMYK";
        }
    }
    
    @Override
    public String toString() {
        String iccValue = customIccProfile != null ? customIccProfile : 
                         (iccProfile != null ? iccProfile.getValue() : "unknown");
        return String.format("PdfProcessingConfig{colorConversion=%s, imageDownsampling=%s, iccProfile=%s}",
            colorConversion.getValue(), imageDownsampling.getValue(), iccValue);
    }
}
