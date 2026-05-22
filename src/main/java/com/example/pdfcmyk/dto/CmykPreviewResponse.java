package com.example.pdfcmyk.dto;

import java.time.LocalDateTime;




public class CmykPreviewResponse {
    
    


    private boolean success;
    
    


    private CMYK cmykColor;
    
    


    private String previewImageBase64;
    
    


    private String usedIccProfile;
    
    


    private int imageSize;
    
    


    private long processingTimeMs;
    
    


    private LocalDateTime timestamp;
    
    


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