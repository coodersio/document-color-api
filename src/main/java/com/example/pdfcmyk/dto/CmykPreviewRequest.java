package com.example.pdfcmyk.dto;

/**
 * CMYK颜色预览请求DTO
 */
public class CmykPreviewRequest {
    
    /**
     * CMYK颜色值
     */
    private CMYK cmyk;
    
    /**
     * ICC配置文件名称
     */
    private String outputIccProfile = "default";
    
    /**
     * 预览图尺寸（像素）
     */
    private Integer imageSize = 50;

    public CmykPreviewRequest() {}

    public CmykPreviewRequest(CMYK cmyk) {
        this.cmyk = cmyk;
    }

    public CmykPreviewRequest(CMYK cmyk, String outputIccProfile) {
        this.cmyk = cmyk;
        this.outputIccProfile = outputIccProfile;
    }

    /**
     * 验证请求参数是否有效
     */
    public boolean isValid() {
        if (cmyk == null || !cmyk.isValid()) {
            return false;
        }
        
        if (imageSize != null && (imageSize < 10 || imageSize > 500)) {
            return false; // 限制图片尺寸在合理范围内
        }
        
        return true;
    }

    // Getters and Setters
    public CMYK getCmyk() {
        return cmyk;
    }

    public void setCmyk(CMYK cmyk) {
        this.cmyk = cmyk;
    }

    public String getOutputIccProfile() {
        return outputIccProfile;
    }

    public void setOutputIccProfile(String outputIccProfile) {
        this.outputIccProfile = outputIccProfile;
    }

    public Integer getImageSize() {
        return imageSize;
    }

    public void setImageSize(Integer imageSize) {
        this.imageSize = imageSize;
    }

    @Override
    public String toString() {
        return "CmykPreviewRequest{" +
                "cmyk=" + cmyk +
                ", outputIccProfile='" + outputIccProfile + '\'' +
                ", imageSize=" + imageSize +
                '}';
    }
}