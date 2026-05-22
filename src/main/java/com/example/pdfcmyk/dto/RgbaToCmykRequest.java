package com.example.pdfcmyk.dto;

import java.util.List;

/**
 * RGBA到CMYK转换请求DTO
 */
public class RgbaToCmykRequest {
    
    /**
     * RGBA颜色数组
     */
    private List<RgbaColor> rgbaColors;
    
    /**
     * ICC配置文件名称 (可选)
     * 支持的值: iso-coated-v2, pso-coated-v3, coated-fogra39, us-web-coated, japan-color, eci-cmyk-v2, default
     */
    private String outputIccProfile;
    
    /**
     * 自定义ICC文件ID (可选)
     */
    private String customIccFileId;
    
    /**
     * 自定义ICC文件名 (可选)
     */
    private String customIccFileName;
    
    /**
     * 预览图尺寸（像素）
     */
    private Integer imageSize = 50;
    
    public RgbaToCmykRequest() {}
    
    public RgbaToCmykRequest(List<RgbaColor> rgbaColors, String outputIccProfile) {
        this.rgbaColors = rgbaColors;
        this.outputIccProfile = outputIccProfile;
    }
    
    // Getters and Setters
    public List<RgbaColor> getRgbaColors() {
        return rgbaColors;
    }
    
    public void setRgbaColors(List<RgbaColor> rgbaColors) {
        this.rgbaColors = rgbaColors;
    }
    
    public String getOutputIccProfile() {
        return outputIccProfile;
    }
    
    public void setOutputIccProfile(String outputIccProfile) {
        this.outputIccProfile = outputIccProfile;
    }
    
    public String getCustomIccFileId() {
        return customIccFileId;
    }
    
    public void setCustomIccFileId(String customIccFileId) {
        this.customIccFileId = customIccFileId;
    }
    
    public String getCustomIccFileName() {
        return customIccFileName;
    }
    
    public void setCustomIccFileName(String customIccFileName) {
        this.customIccFileName = customIccFileName;
    }
    
    public Integer getImageSize() {
        return imageSize;
    }
    
    public void setImageSize(Integer imageSize) {
        this.imageSize = imageSize;
    }
    
    @Override
    public String toString() {
        return "RgbaToCmykRequest{" +
                "rgbaColors=" + rgbaColors +
                ", outputIccProfile='" + outputIccProfile + '\'' +
                ", customIccFileId='" + customIccFileId + '\'' +
                ", customIccFileName='" + customIccFileName + '\'' +
                ", imageSize=" + imageSize +
                '}';
    }
}