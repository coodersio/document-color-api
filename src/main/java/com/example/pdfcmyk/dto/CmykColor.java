package com.example.pdfcmyk.dto;

/**
 * CMYK颜色表示
 */
public class CmykColor {
    
    /**
     * 青色分量 (0-100)
     */
    private double c;
    
    /**
     * 品红色分量 (0-100)
     */
    private double m;
    
    /**
     * 黄色分量 (0-100)
     */
    private double y;
    
    /**
     * 黑色分量 (0-100)
     */
    private double k;
    
    /**
     * 对应的原始RGBA颜色ID
     */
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
    
    /**
     * 从0-1范围的浮点数创建CMYK颜色
     */
    public static CmykColor fromNormalized(double c, double m, double y, double k) {
        return new CmykColor(c * 100, m * 100, y * 100, k * 100);
    }
    
    /**
     * 转换为0-1范围的浮点数数组
     */
    public double[] toNormalizedArray() {
        return new double[]{c / 100.0, m / 100.0, y / 100.0, k / 100.0};
    }
    
    /**
     * 验证CMYK值是否有效
     */
    public boolean isValid() {
        return c >= 0 && c <= 100 &&
               m >= 0 && m <= 100 &&
               y >= 0 && y <= 100 &&
               k >= 0 && k <= 100;
    }
    
    // Getters and Setters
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