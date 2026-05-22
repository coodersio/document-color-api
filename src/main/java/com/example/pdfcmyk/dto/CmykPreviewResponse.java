package com.example.pdfcmyk.dto;

import java.time.LocalDateTime;

/**
 * CMYK颜色预览响应DTO
 */
public class CmykPreviewResponse {
    
    /**
     * 预览生成是否成功
     */
    private boolean success;
    
    /**
     * 输入的CMYK颜色
     */
    private CMYK cmykColor;
    
    /**
     * 预览图Base64编码
     */
    private String previewImageBase64;
    
    /**
     * 使用的ICC配置文件
     */
    private String usedIccProfile;
    
    /**
     * 预览图尺寸
     */
    private int imageSize;
    
    /**
     * 处理耗时（毫秒）
     */
    private long processingTimeMs;
    
    /**
     * 响应时间戳
     */
    private LocalDateTime timestamp;
    
    /**
     * 错误消息（如果生成失败）
     */
    private String errorMessage;

    public CmykPreviewResponse() {
        this.timestamp = LocalDateTime.now();
    }

    public CmykPreviewResponse(boolean success) {
        this();
        this.success = success;
    }

    public CmykPreviewResponse(boolean success, CMYK cmykColor, String previewImageBase64) {
        this();
        this.success = success;
        this.cmykColor = cmykColor;
        this.previewImageBase64 = previewImageBase64;
    }

    // Getters and Setters
    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public CMYK getCmykColor() {
        return cmykColor;
    }

    public void setCmykColor(CMYK cmykColor) {
        this.cmykColor = cmykColor;
    }

    public String getPreviewImageBase64() {
        return previewImageBase64;
    }

    public void setPreviewImageBase64(String previewImageBase64) {
        this.previewImageBase64 = previewImageBase64;
    }

    public String getUsedIccProfile() {
        return usedIccProfile;
    }

    public void setUsedIccProfile(String usedIccProfile) {
        this.usedIccProfile = usedIccProfile;
    }

    public int getImageSize() {
        return imageSize;
    }

    public void setImageSize(int imageSize) {
        this.imageSize = imageSize;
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
        return "CmykPreviewResponse{" +
                "success=" + success +
                ", cmykColor=" + cmykColor +
                ", hasPreviewImage=" + (previewImageBase64 != null && !previewImageBase64.isEmpty()) +
                ", usedIccProfile='" + usedIccProfile + '\'' +
                ", imageSize=" + imageSize +
                ", processingTimeMs=" + processingTimeMs +
                ", timestamp=" + timestamp +
                ", errorMessage='" + errorMessage + '\'' +
                '}';
    }
}