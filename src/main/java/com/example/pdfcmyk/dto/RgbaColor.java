package com.example.pdfcmyk.dto;




public class RgbaColor {
    
    


    private int r;
    
    


    private int g;
    
    


    private int b;
    
    


    private int a;
    
    


    private String colorId;
    
    public RgbaColor() {}
    
    public RgbaColor(int r, int g, int b, int a) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
    }
    
    public RgbaColor(int r, int g, int b, int a, String colorId) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
        this.colorId = colorId;
    }
    
    


    public boolean isValid() {
        return r >= 0 && r <= 255 &&
               g >= 0 && g <= 255 &&
               b >= 0 && b <= 255 &&
               a >= 0 && a <= 255;
    }
    
    


    public double[] toNormalizedArray() {
        return new double[]{r / 255.0, g / 255.0, b / 255.0, a / 255.0};
    }
    
    
    public int getR() {
        return r;
    }
    
    public void setR(int r) {
        this.r = r;
    }
    
    public int getG() {
        return g;
    }
    
    public void setG(int g) {
        this.g = g;
    }
    
    public int getB() {
        return b;
    }
    
    public void setB(int b) {
        this.b = b;
    }
    
    public int getA() {
        return a;
    }
    
    public void setA(int a) {
        this.a = a;
    }
    
    public String getColorId() {
        return colorId;
    }
    
    public void setColorId(String colorId) {
        this.colorId = colorId;
    }
    
    @Override
    public String toString() {
        return "RgbaColor{" +
                "r=" + r +
                ", g=" + g +
                ", b=" + b +
                ", a=" + a +
                ", colorId='" + colorId + '\'' +
                '}';
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RgbaColor)) return false;
        RgbaColor rgbaColor = (RgbaColor) o;
        return r == rgbaColor.r && g == rgbaColor.g && b == rgbaColor.b && a == rgbaColor.a;
    }
    
    @Override
    public int hashCode() {
        return java.util.Objects.hash(r, g, b, a);
    }
}