package com.example.pdfcmyk.dto;

import java.util.List;




public class RgbaToCmykRequest {
    
    


    private List<RgbaColor> rgbaColors;
    
    



    private String outputIccProfile;
    
    


    private String customIccFileId;
    
    


    private String customIccFileName;
    
    


    private Integer imageSize = 50;
    
    public RgbaToCmykRequest() {}
    
    public RgbaToCmykRequest(List<RgbaColor> rgbaColors, String outputIccProfile) {
        this.rgbaColors = rgbaColors;
        this.outputIccProfile = outputIccProfile;
    }
    
    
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