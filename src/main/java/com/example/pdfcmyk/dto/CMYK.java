package com.example.pdfcmyk.dto;

/**
 * CMYK颜色表示（百分比格式）
 */
public class CMYK {
    private double c;
    private double m;
    private double y;
    private double k;

    public CMYK() {}

    public CMYK(double c, double m, double y, double k) {
        this.c = c;
        this.m = m;
        this.y = y;
        this.k = k;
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

    /**
     * 转换为0-1范围的浮点数数组
     */
    public double[] toNormalizedArray() {
        return new double[]{c / 100.0, m / 100.0, y / 100.0, k / 100.0};
    }

    // Getters and Setters
    public double getC() { return c; }
    public void setC(double c) { this.c = c; }
    
    public double getM() { return m; }
    public void setM(double m) { this.m = m; }
    
    public double getY() { return y; }
    public void setY(double y) { this.y = y; }
    
    public double getK() { return k; }
    public void setK(double k) { this.k = k; }

    @Override
    public String toString() {
        return String.format("CMYK(%.1f%%,%.1f%%,%.1f%%,%.1f%%)", c, m, y, k);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CMYK)) return false;
        CMYK cmyk = (CMYK) o;
        return Double.compare(cmyk.c, c) == 0 &&
               Double.compare(cmyk.m, m) == 0 &&
               Double.compare(cmyk.y, y) == 0 &&
               Double.compare(cmyk.k, k) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(c, m, y, k);
    }
}