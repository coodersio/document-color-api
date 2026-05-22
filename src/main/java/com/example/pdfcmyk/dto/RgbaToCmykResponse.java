package com.example.pdfcmyk.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * RGBA到CMYK转换响应DTO
 */
public class RgbaToCmykResponse {
    
    /**
     * 转换成功状态
     */
    private boolean success;
    
    /**
     * 颜色映射结果
     */
    private List<ColorMapping> colorMappings;
    
    /**
     * 使用的ICC配置文件信息
     */
    private String usedIccProfile;
    
    /**
     * 处理的颜色数量
     */
    private int processedColors;
    
    /**
     * 转换耗时（毫秒）
     */
    private long processingTimeMs;
    
    /**
     * 响应时间戳
     */
    private LocalDateTime timestamp;
    
    /**
     * 错误消息（如果转换失败）
     */
    private String errorMessage;
    
    public RgbaToCmykResponse() {
        this.timestamp = LocalDateTime.now();
    }
    
    public RgbaToCmykResponse(boolean success, List<ColorMapping> colorMappings) {
        this();
        this.success = success;
        this.colorMappings = colorMappings;
        this.processedColors = colorMappings != null ? colorMappings.size() : 0;
    }
    
    /**
     * 颜色映射关系
     */
    public static class ColorMapping {
        private RgbaColor originalRgba;
        private CmykColor convertedCmyk;
        private String colorId;
        private String previewImageBase64;
        
        public ColorMapping() {}
        
        public ColorMapping(RgbaColor originalRgba, CmykColor convertedCmyk) {
            this.originalRgba = originalRgba;
            this.convertedCmyk = convertedCmyk;
            this.colorId = originalRgba != null ? originalRgba.getColorId() : null;
        }
        
        public ColorMapping(RgbaColor originalRgba, CmykColor convertedCmyk, String colorId) {
            this.originalRgba = originalRgba;
            this.convertedCmyk = convertedCmyk;
            this.colorId = colorId;
        }
        
        // Getters and Setters
        public RgbaColor getOriginalRgba() {
            return originalRgba;
        }
        
        public void setOriginalRgba(RgbaColor originalRgba) {
            this.originalRgba = originalRgba;
        }
        
        public CmykColor getConvertedCmyk() {
            return convertedCmyk;
        }
        
        public void setConvertedCmyk(CmykColor convertedCmyk) {
            this.convertedCmyk = convertedCmyk;
        }
        
        public String getColorId() {
            return colorId;
        }
        
        public void setColorId(String colorId) {
            this.colorId = colorId;
        }
        
        public String getPreviewImageBase64() {
            return previewImageBase64;
        }
        
        public void setPreviewImageBase64(String previewImageBase64) {
            this.previewImageBase64 = previewImageBase64;
        }
        
        @Override
        public String toString() {
            return "ColorMapping{" +
                    "originalRgba=" + originalRgba +
                    ", convertedCmyk=" + convertedCmyk +
                    ", colorId='" + colorId + '\'' +
                    ", hasPreviewImage=" + (previewImageBase64 != null && !previewImageBase64.isEmpty()) +
                    '}';
        }
    }
    
    // Getters and Setters
    public boolean isSuccess() {
        return success;
    }
    
    public void setSuccess(boolean success) {
        this.success = success;
    }
    
    public List<ColorMapping> getColorMappings() {
        return colorMappings;
    }
    
    public void setColorMappings(List<ColorMapping> colorMappings) {
        this.colorMappings = colorMappings;
        this.processedColors = colorMappings != null ? colorMappings.size() : 0;
    }
    
    public String getUsedIccProfile() {
        return usedIccProfile;
    }
    
    public void setUsedIccProfile(String usedIccProfile) {
        this.usedIccProfile = usedIccProfile;
    }
    
    public int getProcessedColors() {
        return processedColors;
    }
    
    public void setProcessedColors(int processedColors) {
        this.processedColors = processedColors;
    }
    
    public long getProcessingTimeMs() {
        return processingTimeMs;
    }
    
    public void setProcessingTimeMs(long processingTimeMs) {
        this.processingTimeMs = processingTimeMs;
    }
    
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
    
    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
    
    public String getErrorMessage() {
        return errorMessage;
    }
    
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
    
    @Override
    public String toString() {
        return "RgbaToCmykResponse{" +
                "success=" + success +
                ", colorMappings=" + colorMappings +
                ", usedIccProfile='" + usedIccProfile + '\'' +
                ", processedColors=" + processedColors +
                ", processingTimeMs=" + processingTimeMs +
                ", timestamp=" + timestamp +
                ", errorMessage='" + errorMessage + '\'' +
                '}';
    }
}