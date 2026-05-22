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

/**
 * 颜色空间转换工具类
 *
 * 提供 RGB、Gray 到 CMYK 的颜色转换
 *
 * 支持两种转换模式：
 * 1. 简化公式：快速，无依赖，适合渐变（精度 ΔE ≈ 5-7）
 * 2. ICC Profile：精确，与 Ghostscript 一致，适合印刷级精度
 *
 * 理论基础：
 * - 简化公式: 快速但颜色可能偏饱和（特别是绿色）
 * - ICC Profile: 工业级精度，与 Ghostscript 输出完全一致
 * - 保留矢量比精确颜色更重要（但两者兼得更好）
 */
public class ColorSpaceConverter {

    private static final Logger log = LoggerFactory.getLogger(ColorSpaceConverter.class);

    // 🔧 CRITICAL FIX: Initialize base ICC directory with absolute path
    private static final String BASE_ICC_DIR = initBaseIccDir();

    // Default RGB Profile 路径（标准源 RGB Profile）
    private static final String SRGB_PROFILE_PATH = BASE_ICC_DIR + "/default_rgb.icc";

    // 🔧 CRITICAL: Default CMYK Profile 路径
    // 使用通用的 default_cmyk.icc 而不是 PSOcoated_v3.icc
    // 理由：
    // - 当用户没有指定ICC时，应该用通用的默认profile
    // - PSOcoated_v3.icc 是专业打印profile，只在用户明确指定时使用
    // - Stage 0 使用 default_cmyk.icc，Ghostscript 也不传ICC参数
    // - 两边都遵循"使用默认，不指定特定profile"的策略
    private static final String DEFAULT_CMYK_PROFILE_PATH = BASE_ICC_DIR + "/default_cmyk.icc";

    // ICC Profile 缓存（避免重复加载）
    private static final Map<String, ICC_ColorSpace> iccProfileCache = new ConcurrentHashMap<>();

    /**
     * Initialize base ICC directory with absolute path resolution
     *
     * Priority order:
     * 1. Environment variable ICC_PROFILES_DIR
     * 2. System property icc.profiles.dir
     * 3. Default relative path ./icc (resolved to absolute)
     *
     * @return Absolute path to ICC profiles directory
     */
    private static String initBaseIccDir() {
        // Priority 1: Environment variable
        String iccDir = System.getenv("ICC_PROFILES_DIR");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.debug("Using ICC_PROFILES_DIR environment variable: {}", iccDir);
            return iccDir;
        }

        // Priority 2: System property
        iccDir = System.getProperty("icc.profiles.dir");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.debug("Using icc.profiles.dir system property: {}", iccDir);
            return iccDir;
        }

        // Priority 3: Default relative path (resolved to absolute)
        try {
            String absolutePath = new java.io.File(".").getAbsolutePath();
            String basePath = new java.io.File(absolutePath, "icc").getAbsolutePath();
            log.debug("Using default ICC directory (resolved to absolute path): {}", basePath);
            return basePath;
        } catch (Exception e) {
            log.error("Failed to resolve default ICC directory: {}", e.getMessage());
            // Fallback to relative path
            return "./icc";
        }
    }

    /**
     * RGB 转 CMYK（使用 ICC Profile，精确转换）
     *
     * 使用显式的源 RGB Profile 和目标 CMYK Profile 进行颜色转换，
     * 确保与 Ghostscript 输出一致（对齐源ICC、目标ICC、渲染意图）
     *
     * @param r Red (0.0 - 1.0)
     * @param g Green (0.0 - 1.0)
     * @param b Blue (0.0 - 1.0)
     * @param cmykProfilePath 目标 CMYK ICC Profile 文件路径（如 ISOcoated_v2_300_eci.icc）
     * @return CMYK 数组 [C, M, Y, K] (0.0 - 1.0)，如果 ICC 转换失败则返回 null
     */
    public static float[] rgbToCmykWithICC(float r, float g, float b, String cmykProfilePath) {
        try {
            // 边界检查
            r = clamp(r, 0.0f, 1.0f);
            g = clamp(g, 0.0f, 1.0f);
            b = clamp(b, 0.0f, 1.0f);

            // 🔧 NEW: 如果未指定 CMYK Profile，使用默认（与 Ghostscript 默认一致）
            String effectiveCmykPath = cmykProfilePath;
            if (effectiveCmykPath == null || effectiveCmykPath.trim().isEmpty()) {
                effectiveCmykPath = DEFAULT_CMYK_PROFILE_PATH;
                log.debug("No CMYK Profile specified, using default: {}", DEFAULT_CMYK_PROFILE_PATH);
            }

            // 🔧 关键修改：显式加载源 RGB Profile 和目标 CMYK Profile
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

            // RGB 输入
            float[] rgb = {r, g, b};

            // 🔧 使用显式 ICC Profile 转换路径：RGB → CIE XYZ → CMYK
            // 这与 Ghostscript 的转换路径一致
            // 步骤1: RGB → CIE XYZ（使用源 RGB Profile）
            float[] xyz = srcRgbSpace.toCIEXYZ(rgb);

            // 步骤2: CIE XYZ → CMYK（使用目标 CMYK Profile）
            float[] cmyk = dstCmykSpace.fromCIEXYZ(xyz);

            // 确保结果在有效范围内
            for (int i = 0; i < cmyk.length; i++) {
                cmyk[i] = clamp(cmyk[i], 0.0f, 1.0f);
            }

            // 🔍 详细调试日志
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

    /**
     * RGB 转 CMYK（简化公式，快速但可能不够精确）
     *
     * 公式：
     * K = 1 - max(R, G, B)
     * C = (1 - R - K) / (1 - K)
     * M = (1 - G - K) / (1 - K)
     * Y = (1 - B - K) / (1 - K)
     *
     * 注意：这个方法可能产生偏饱和的颜色（特别是绿色）
     * 建议使用 rgbToCmykWithICC() 以获得与 Ghostscript 一致的结果
     *
     * @param r Red (0.0 - 1.0)
     * @param g Green (0.0 - 1.0)
     * @param b Blue (0.0 - 1.0)
     * @return CMYK 数组 [C, M, Y, K] (0.0 - 1.0)
     */
    public static float[] rgbToCmyk(float r, float g, float b) {
        // 边界检查
        r = clamp(r, 0.0f, 1.0f);
        g = clamp(g, 0.0f, 1.0f);
        b = clamp(b, 0.0f, 1.0f);

        // 计算 K (黑色分量)
        float k = 1.0f - Math.max(Math.max(r, g), b);

        // 特殊情况：纯黑色
        if (k >= 0.9999f) {
            return new float[]{0.0f, 0.0f, 0.0f, 1.0f};
        }

        // 计算 CMY
        float denominator = 1.0f - k;
        float c = (1.0f - r - k) / denominator;
        float m = (1.0f - g - k) / denominator;
        float y = (1.0f - b - k) / denominator;

        // 确保结果在有效范围内
        c = clamp(c, 0.0f, 1.0f);
        m = clamp(m, 0.0f, 1.0f);
        y = clamp(y, 0.0f, 1.0f);
        k = clamp(k, 0.0f, 1.0f);

        return new float[]{c, m, y, k};
    }

    /**
     * Gray 转 CMYK
     *
     * 直接映射到 K 通道（纯黑白）
     *
     * @param gray Gray value (0.0 - 1.0, 0=黑, 1=白)
     * @return CMYK 数组 [0, 0, 0, K] (0.0 - 1.0)
     */
    public static float[] grayToCmyk(float gray) {
        gray = clamp(gray, 0.0f, 1.0f);

        // Gray 空间: 0 = 黑, 1 = 白
        // CMYK K 通道: 0 = 白, 1 = 黑
        // 因此需要反转
        float k = 1.0f - gray;

        return new float[]{0.0f, 0.0f, 0.0f, k};
    }

    /**
     * RGB 数组转 CMYK
     *
     * @param rgb RGB 数组 [R, G, B] (0.0 - 1.0)
     * @return CMYK 数组 [C, M, Y, K] (0.0 - 1.0)
     * @throws IllegalArgumentException 如果数组长度不是 3
     */
    public static float[] rgbArrayToCmyk(float[] rgb) {
        if (rgb == null || rgb.length != 3) {
            throw new IllegalArgumentException("RGB array must have exactly 3 components");
        }
        return rgbToCmyk(rgb[0], rgb[1], rgb[2]);
    }

    /**
     * CMYK 转 RGB（用于调试/验证）
     *
     * 公式：
     * R = (1 - C) × (1 - K)
     * G = (1 - M) × (1 - K)
     * B = (1 - Y) × (1 - K)
     *
     * @param c Cyan (0.0 - 1.0)
     * @param m Magenta (0.0 - 1.0)
     * @param y Yellow (0.0 - 1.0)
     * @param k Black (0.0 - 1.0)
     * @return RGB 数组 [R, G, B] (0.0 - 1.0)
     */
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

    /**
     * 限制值在指定范围内
     *
     * @param value 原始值
     * @param min 最小值
     * @param max 最大值
     * @return 限制后的值
     */
    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 计算两个 RGB 颜色之间的欧几里得距离（用于调试）
     *
     * @param rgb1 RGB 颜色 1
     * @param rgb2 RGB 颜色 2
     * @return 欧几里得距离 (0.0 - √3 ≈ 1.732)
     */
    public static double calculateColorDistance(float[] rgb1, float[] rgb2) {
        if (rgb1.length != 3 || rgb2.length != 3) {
            throw new IllegalArgumentException("Both arrays must have exactly 3 components");
        }

        double dr = rgb1[0] - rgb2[0];
        double dg = rgb1[1] - rgb2[1];
        double db = rgb1[2] - rgb2[2];

        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /**
     * 格式化颜色值为字符串（用于日志）
     *
     * @param values 颜色值数组
     * @param precision 小数位数
     * @return 格式化的字符串
     */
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

    /**
     * 验证颜色空间维度
     *
     * @param values 颜色值数组
     * @param expectedDimension 期望的维度
     * @param colorSpaceName 颜色空间名称（用于错误消息）
     * @throws IllegalArgumentException 如果维度不匹配
     */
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

    /**
     * 加载或获取缓存的 RGB ICC ColorSpace
     *
     * @param iccProfilePath ICC Profile 文件路径
     * @return ICC_ColorSpace 对象，失败时返回 null
     */
    private static ICC_ColorSpace loadOrGetCachedRGBColorSpace(String iccProfilePath) {
        if (iccProfilePath == null || iccProfilePath.trim().isEmpty()) {
            log.warn("ICC Profile path is null or empty");
            return null;
        }

        // 检查缓存
        ICC_ColorSpace cachedSpace = iccProfileCache.get(iccProfilePath);
        if (cachedSpace != null) {
            return cachedSpace;
        }

        // 加载 ICC Profile
        try {
            // 验证文件存在
            if (!Files.exists(Paths.get(iccProfilePath))) {
                log.error("ICC Profile file not found: {}", iccProfilePath);
                return null;
            }

            // 加载 ICC Profile
            ICC_Profile iccProfile;
            try (FileInputStream fis = new FileInputStream(iccProfilePath)) {
                iccProfile = ICC_Profile.getInstance(fis);
            }

            // 验证是 RGB Profile
            if (iccProfile.getColorSpaceType() != ColorSpace.TYPE_RGB) {
                log.error("ICC Profile is not RGB type: {} (type: {})",
                        iccProfilePath, iccProfile.getColorSpaceType());
                return null;
            }

            // 创建 ColorSpace
            ICC_ColorSpace rgbSpace = new ICC_ColorSpace(iccProfile);

            // 缓存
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

    /**
     * 加载或获取缓存的 CMYK ICC ColorSpace
     *
     * @param iccProfilePath ICC Profile 文件路径
     * @return ICC_ColorSpace 对象，失败时返回 null
     */
    private static ICC_ColorSpace loadOrGetCachedCMYKColorSpace(String iccProfilePath) {
        if (iccProfilePath == null || iccProfilePath.trim().isEmpty()) {
            log.warn("ICC Profile path is null or empty");
            return null;
        }

        // 检查缓存
        ICC_ColorSpace cachedSpace = iccProfileCache.get(iccProfilePath);
        if (cachedSpace != null) {
            return cachedSpace;
        }

        // 加载 ICC Profile
        try {
            // 验证文件存在
            if (!Files.exists(Paths.get(iccProfilePath))) {
                log.error("ICC Profile file not found: {}", iccProfilePath);
                return null;
            }

            // 加载 ICC Profile
            ICC_Profile iccProfile;
            try (FileInputStream fis = new FileInputStream(iccProfilePath)) {
                iccProfile = ICC_Profile.getInstance(fis);
            }

            // 验证是 CMYK Profile
            if (iccProfile.getColorSpaceType() != ColorSpace.TYPE_CMYK) {
                log.error("ICC Profile is not CMYK type: {} (type: {})",
                        iccProfilePath, iccProfile.getColorSpaceType());
                return null;
            }

            // 创建 ColorSpace
            ICC_ColorSpace cmykSpace = new ICC_ColorSpace(iccProfile);

            // 缓存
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

    /**
     * 获取 ICC Profile Class 的字符串表示
     *
     * @param profileClass ICC Profile class 常量
     * @return 可读的字符串描述
     */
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

    /**
     * 清除 ICC Profile 缓存
     *
     * 用于测试或重新加载 ICC Profile
     */
    public static void clearIccProfileCache() {
        iccProfileCache.clear();
        log.info("ICC Profile cache cleared");
    }

    /**
     * 获取已缓存的 ICC Profile 数量
     *
     * @return 缓存中的 ICC Profile 数量
     */
    public static int getCachedIccProfileCount() {
        return iccProfileCache.size();
    }
}
