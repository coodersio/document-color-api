package com.example.pdfcmyk.service.shading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;















public class ColorSpaceConverter {

    private static final Logger log = LoggerFactory.getLogger(ColorSpaceConverter.class);

    
    private static final String BASE_ICC_DIR = initBaseIccDir();

    
    private static final String SRGB_PROFILE_PATH = BASE_ICC_DIR + "/default_rgb.icc";

    
    
    
    
    
    
    
    private static final String DEFAULT_CMYK_PROFILE_PATH = BASE_ICC_DIR + "/default_cmyk.icc";

    
    private static final Map<String, ICC_ColorSpace> iccProfileCache = new ConcurrentHashMap<>();

    









    private static String initBaseIccDir() {
        
        String iccDir = System.getenv("ICC_PROFILES_DIR");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.debug("Using ICC_PROFILES_DIR environment variable: {}", iccDir);
            return iccDir;
        }

        
        iccDir = System.getProperty("icc.profiles.dir");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.debug("Using icc.profiles.dir system property: {}", iccDir);
            return iccDir;
        }

        
        try {
            String absolutePath = new java.io.File(".").getAbsolutePath();
            String basePath = new java.io.File(absolutePath, "icc").getAbsolutePath();
            log.debug("Using default ICC directory (resolved to absolute path): {}", basePath);
            return basePath;
        } catch (Exception e) {
            log.error("Failed to resolve default ICC directory: {}", e.getMessage());
            
            return "./icc";
        }
    }

    











    public static float[] rgbToCmykWithICC(float r, float g, float b, String cmykProfilePath) {
        try {
            
            r = clamp(r, 0.0f, 1.0f);
            g = clamp(g, 0.0f, 1.0f);
            b = clamp(b, 0.0f, 1.0f);

            
            String effectiveCmykPath = cmykProfilePath;
            if (effectiveCmykPath == null || effectiveCmykPath.trim().isEmpty()) {
                effectiveCmykPath = DEFAULT_CMYK_PROFILE_PATH;
                log.debug("No CMYK Profile specified, using default: {}", DEFAULT_CMYK_PROFILE_PATH);
            }

            
            ICC_ColorSpace srcRgbSpace = loadOrGetCachedRGBColorSpace(SRGB_PROFILE_PATH);
            ICC_ColorSpace dstCmykSpace = loadOrGetCachedCMYKColorSpace(effectiveCmykPath);

            if (srcRgbSpace == null) {
                log.warn("❌ Failed to load source RGB Profile: {}", SRGB_PROFILE_PATH);
                log.warn("   ICC_PROFILES_DIR env: {}", System.getenv("ICC_PROFILES_DIR"));
                log.warn("   icc.profiles.dir prop: {}", System.getProperty("icc.profiles.dir"));
                log.warn("   Falling back to simple RGB→CMYK formula");
                return null;
            }

            if (dstCmykSpace == null) {
                log.warn("❌ Failed to load destination CMYK Profile: {}", effectiveCmykPath);
                log.warn("   ICC_PROFILES_DIR env: {}", System.getenv("ICC_PROFILES_DIR"));
                log.warn("   icc.profiles.dir prop: {}", System.getProperty("icc.profiles.dir"));
                log.warn("   Falling back to simple RGB→CMYK formula");
                return null;
            }

            
            float[] rgb = {r, g, b};

            
            
            
            float[] xyz = srcRgbSpace.toCIEXYZ(rgb);

            
            float[] cmyk = dstCmykSpace.fromCIEXYZ(xyz);

            
            for (int i = 0; i < cmyk.length; i++) {
                cmyk[i] = clamp(cmyk[i], 0.0f, 1.0f);
            }

            
            log.info("🎨 ICC 颜色转换:");
            log.info("   输入RGB:    [{}]", formatColor(rgb, 4));
            log.info("   中间XYZ:    [{}]", formatColor(xyz, 4));
            log.info("   输出CMYK:   [{}]", formatColor(cmyk, 4));
            log.info("   源RGB配置文件:   {}", SRGB_PROFILE_PATH);
            log.info("   目标CMYK配置文件: {}", cmykProfilePath);

            return cmyk;

        } catch (Exception e) {
            log.error("ICC Profile conversion failed: {}", e.getMessage(), e);
            return null;
        }
    }

    
















    public static float[] rgbToCmyk(float r, float g, float b) {
        
        r = clamp(r, 0.0f, 1.0f);
        g = clamp(g, 0.0f, 1.0f);
        b = clamp(b, 0.0f, 1.0f);

        
        float k = 1.0f - Math.max(Math.max(r, g), b);

        
        if (k >= 0.9999f) {
            return new float[]{0.0f, 0.0f, 0.0f, 1.0f};
        }

        
        float denominator = 1.0f - k;
        float c = (1.0f - r - k) / denominator;
        float m = (1.0f - g - k) / denominator;
        float y = (1.0f - b - k) / denominator;

        
        c = clamp(c, 0.0f, 1.0f);
        m = clamp(m, 0.0f, 1.0f);
        y = clamp(y, 0.0f, 1.0f);
        k = clamp(k, 0.0f, 1.0f);

        return new float[]{c, m, y, k};
    }

    







    public static float[] grayToCmyk(float gray) {
        gray = clamp(gray, 0.0f, 1.0f);

        
        
        
        float k = 1.0f - gray;

        return new float[]{0.0f, 0.0f, 0.0f, k};
    }

    






    public static float[] rgbArrayToCmyk(float[] rgb) {
        if (rgb == null || rgb.length != 3) {
            throw new IllegalArgumentException("RGB array must have exactly 3 components");
        }
        return rgbToCmyk(rgb[0], rgb[1], rgb[2]);
    }

    













    public static float[] cmykToRgb(float c, float m, float y, float k) {
        c = clamp(c, 0.0f, 1.0f);
        m = clamp(m, 0.0f, 1.0f);
        y = clamp(y, 0.0f, 1.0f);
        k = clamp(k, 0.0f, 1.0f);

        float r = (1.0f - c) * (1.0f - k);
        float g = (1.0f - m) * (1.0f - k);
        float b = (1.0f - y) * (1.0f - k);

        r = clamp(r, 0.0f, 1.0f);
        g = clamp(g, 0.0f, 1.0f);
        b = clamp(b, 0.0f, 1.0f);

        return new float[]{r, g, b};
    }

    







    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    






    public static double calculateColorDistance(float[] rgb1, float[] rgb2) {
        if (rgb1.length != 3 || rgb2.length != 3) {
            throw new IllegalArgumentException("Both arrays must have exactly 3 components");
        }

        double dr = rgb1[0] - rgb2[0];
        double dg = rgb1[1] - rgb2[1];
        double db = rgb1[2] - rgb2[2];

        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    






    public static String formatColor(float[] values, int precision) {
        if (values == null || values.length == 0) {
            return "[]";
        }

        StringBuilder sb = new StringBuilder("[");
        String format = "%." + precision + "f";

        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(String.format(format, values[i]));
        }

        sb.append("]");
        return sb.toString();
    }

    







    public static void validateDimension(float[] values, int expectedDimension, String colorSpaceName) {
        if (values == null) {
            throw new IllegalArgumentException(colorSpaceName + " color values cannot be null");
        }
        if (values.length != expectedDimension) {
            throw new IllegalArgumentException(
                colorSpaceName + " must have " + expectedDimension + " components, got " + values.length
            );
        }
    }

    





    private static ICC_ColorSpace loadOrGetCachedRGBColorSpace(String iccProfilePath) {
        if (iccProfilePath == null || iccProfilePath.trim().isEmpty()) {
            log.warn("ICC Profile path is null or empty");
            return null;
        }

        
        ICC_ColorSpace cachedSpace = iccProfileCache.get(iccProfilePath);
        if (cachedSpace != null) {
            return cachedSpace;
        }

        
        try {
            
            if (!Files.exists(Paths.get(iccProfilePath))) {
                log.error("ICC Profile file not found: {}", iccProfilePath);
                return null;
            }

            
            ICC_Profile iccProfile;
            try (FileInputStream fis = new FileInputStream(iccProfilePath)) {
                iccProfile = ICC_Profile.getInstance(fis);
            }

            
            if (iccProfile.getColorSpaceType() != ColorSpace.TYPE_RGB) {
                log.error("ICC Profile is not RGB type: {} (type: {})",
                        iccProfilePath, iccProfile.getColorSpaceType());
                return null;
            }

            
            ICC_ColorSpace rgbSpace = new ICC_ColorSpace(iccProfile);

            
            iccProfileCache.put(iccProfilePath, rgbSpace);

            log.info("Successfully loaded and cached RGB ICC Profile: {}", iccProfilePath);
            log.info("  Profile class: {}", getProfileClassString(iccProfile.getProfileClass()));
            log.info("  Color space: RGB ({} components)", rgbSpace.getNumComponents());

            return rgbSpace;

        } catch (IOException e) {
            log.error("Failed to load ICC Profile from {}: {}", iccProfilePath, e.getMessage(), e);
            return null;
        } catch (Exception e) {
            log.error("Unexpected error loading ICC Profile {}: {}", iccProfilePath, e.getMessage(), e);
            return null;
        }
    }

    





    private static ICC_ColorSpace loadOrGetCachedCMYKColorSpace(String iccProfilePath) {
        if (iccProfilePath == null || iccProfilePath.trim().isEmpty()) {
            log.warn("ICC Profile path is null or empty");
            return null;
        }

        
        ICC_ColorSpace cachedSpace = iccProfileCache.get(iccProfilePath);
        if (cachedSpace != null) {
            return cachedSpace;
        }

        
        try {
            
            if (!Files.exists(Paths.get(iccProfilePath))) {
                log.error("ICC Profile file not found: {}", iccProfilePath);
                return null;
            }

            
            ICC_Profile iccProfile;
            try (FileInputStream fis = new FileInputStream(iccProfilePath)) {
                iccProfile = ICC_Profile.getInstance(fis);
            }

            
            if (iccProfile.getColorSpaceType() != ColorSpace.TYPE_CMYK) {
                log.error("ICC Profile is not CMYK type: {} (type: {})",
                        iccProfilePath, iccProfile.getColorSpaceType());
                return null;
            }

            
            ICC_ColorSpace cmykSpace = new ICC_ColorSpace(iccProfile);

            
            iccProfileCache.put(iccProfilePath, cmykSpace);

            log.info("Successfully loaded and cached ICC Profile: {}", iccProfilePath);
            log.info("  Profile class: {}", getProfileClassString(iccProfile.getProfileClass()));
            log.info("  Color space: CMYK ({} components)", cmykSpace.getNumComponents());

            return cmykSpace;

        } catch (IOException e) {
            log.error("Failed to load ICC Profile from {}: {}", iccProfilePath, e.getMessage(), e);
            return null;
        } catch (Exception e) {
            log.error("Unexpected error loading ICC Profile {}: {}", iccProfilePath, e.getMessage(), e);
            return null;
        }
    }

    





    private static String getProfileClassString(int profileClass) {
        switch (profileClass) {
            case ICC_Profile.CLASS_INPUT:
                return "INPUT (Scanner)";
            case ICC_Profile.CLASS_DISPLAY:
                return "DISPLAY (Monitor)";
            case ICC_Profile.CLASS_OUTPUT:
                return "OUTPUT (Printer)";
            case ICC_Profile.CLASS_DEVICELINK:
                return "DEVICE LINK";
            case ICC_Profile.CLASS_COLORSPACECONVERSION:
                return "COLOR SPACE CONVERSION";
            case ICC_Profile.CLASS_ABSTRACT:
                return "ABSTRACT";
            case ICC_Profile.CLASS_NAMEDCOLOR:
                return "NAMED COLOR";
            default:
                return "UNKNOWN (" + profileClass + ")";
        }
    }

    




    public static void clearIccProfileCache() {
        iccProfileCache.clear();
        log.info("ICC Profile cache cleared");
    }

    




    public static int getCachedIccProfileCount() {
        return iccProfileCache.size();
    }
}
