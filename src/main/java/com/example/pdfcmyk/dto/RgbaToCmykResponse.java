package com.example.pdfcmyk.dto;

import java.time.LocalDateTime;
import java.util.List;




public class RgbaToCmykResponse {
    
    


    private boolean success;
    
    


    private List<ColorMapping> colorMappings;
    
    


    private String usedIccProfile;
    
    


    private int processedColors;
    
    


    private long processingTimeMs;
    
    


    private LocalDateTime timestamp;
    
    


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