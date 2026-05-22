package com.example.pdfcmyk.dto;




public class CmykColor {
    
    


    private double c;
    
    


    private double m;
    
    


    private double y;
    
    


    private double k;
    
    


    private String colorId;
    
    public CmykColor() {}
    
    public CmykColor(double c, double m, double y, double k) {
        this.c = c;
        this.m = m;
        this.y = y;
        this.k = k;
    }
    
    public CmykColor(double c, double m, double y, double k, String colorId) {
        this.c = c;
        this.m = m;
        this.y = y;
        this.k = k;
        this.colorId = colorId;
    }
    
    


    public static CmykColor fromNormalized(double c, double m, double y, double k) {
        return new CmykColor(c * 100, m * 100, y * 100, k * 100);
    }
    
    


    public double[] toNormalizedArray() {
        return new double[]{c / 100.0, m / 100.0, y / 100.0, k / 100.0};
    }
    
    


    public boolean isValid() {
        return c >= 0 && c <= 100 &&
               m >= 0 && m <= 100 &&
               y >= 0 && y <= 100 &&
               k >= 0 && k <= 100;
    }
    
    
    public double getC() {
        return c;
    }
    
    public void setC(double c) {
        this.c = c;
    }
    
    public double getM() {
        return m;
    }
    
    public void setM(double m) {
        this.m = m;
    }
    
    public double getY() {
        return y;
    }
    
    public void setY(double y) {
        this.y = y;
    }
    
    public double getK() {
        return k;
    }
    
    public void setK(double k) {
        this.k = k;
    }
    
    public String getColorId() {
        return colorId;
    }
    
    public void setColorId(String colorId) {
        this.colorId = colorId;
    }
    
    @Override
    public String toString() {
        return "CmykColor{" +
                "c=" + String.format("%.2f", c) +
                ", m=" + String.format("%.2f", m) +
                ", y=" + String.format("%.2f", y) +
                ", k=" + String.format("%.2f", k) +
                ", colorId='" + colorId + '\'' +
                '}';
    }
    
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CmykColor)) return false;
        CmykColor cmykColor = (CmykColor) o;
        return Double.compare(cmykColor.c, c) == 0 &&
               Double.compare(cmykColor.m, m) == 0 &&
               Double.compare(cmykColor.y, y) == 0 &&
               Double.compare(cmykColor.k, k) == 0;
    }
    
    @Override
    public int hashCode() {
        return java.util.Objects.hash(c, m, y, k);
    }
}