package com.example.pdfcmyk.dto;




public class CmykPreviewRequest {
    
    


    private CMYK cmyk;
    
    


    private String outputIccProfile = "default";
    
    


    private Integer imageSize = 50;

    public CmykPreviewRequest() {}

    public CmykPreviewRequest(CMYK cmyk) {
        this.cmyk = cmyk;
    }

    public CmykPreviewRequest(CMYK cmyk, String outputIccProfile) {
        this.cmyk = cmyk;
        this.outputIccProfile = outputIccProfile;
    }

    


    public boolean isValid() {
        if (cmyk == null || !cmyk.isValid()) {
            return false;
        }
        
        if (imageSize != null && (imageSize < 10 || imageSize > 500)) {
            return false; 
        }
        
        return true;
    }

    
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