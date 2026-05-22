package com.example.pdfcmyk.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * ICC配置文件管理器
 * 管理各种CMYK ICC配置文件
 */
@Service
public class IccProfileManager {

    private static final Logger log = LoggerFactory.getLogger(IccProfileManager.class);

    // 🔧 与 Ghostscript 和 ColorSpaceConverter 对齐：使用绝对路径
    private static final String BASE_ICC_DIR = initBaseIccDir();

    /**
     * 预定义的ICC配置文件映射
     *
     * 支持的ICC配置文件：
     * - 欧洲标准 (FOGRA): fogra39, fogra47, fogra51, fogra52, fogra59
     * - 北美标准 (GRACoL, SWOP): gracol-2013, swop-2013, us-web-coated
     * - 日本标准 (Japan Color): japan-color, japan-color-2011, japan-color-2003-web
     */
    private static final Map<String, String> ICC_PROFILES = new LinkedHashMap<String, String>() {{
        put("fogra51", BASE_ICC_DIR + "/PSOcoated_v3.icc");
        put("pso-coated-v3", BASE_ICC_DIR + "/PSOcoated_v3.icc");
        put("fogra39", BASE_ICC_DIR + "/CoatedFOGRA39.icc");
        put("coated-fogra39", BASE_ICC_DIR + "/CoatedFOGRA39.icc");
        put("fogra59", BASE_ICC_DIR + "/eciCMYK_v2.icc");
        put("eci-cmyk-v2", BASE_ICC_DIR + "/eciCMYK_v2.icc");
        put("iso-coated-v2", BASE_ICC_DIR + "/ISOcoated_v2_300_eci.icc");
        put("iso-coated-v2-300", BASE_ICC_DIR + "/ISOcoated_v2_300_eci.icc");
        put("us-web-coated", BASE_ICC_DIR + "/USWebCoatedSWOP.icc");
        put("us-web-coated-swop", BASE_ICC_DIR + "/USWebCoatedSWOP.icc");
        put("gracol-2006", BASE_ICC_DIR + "/CoatedGRACoL2006.icc");
        put("gracol-2006-coated", BASE_ICC_DIR + "/CoatedGRACoL2006.icc");
        put("swop-2006-grade3", BASE_ICC_DIR + "/WebCoatedSWOP2006Grade3.icc");
        put("swop-2006-grade5", BASE_ICC_DIR + "/WebCoatedSWOP2006Grade5.icc");
        put("japan-color-2011", BASE_ICC_DIR + "/JapanColor2011Coated.icc");
        put("japan-color-2001", BASE_ICC_DIR + "/JapanColor2001Coated.icc");
        put("japan-color", BASE_ICC_DIR + "/JapanColor2001Coated.icc");
        put("japan-color-2001-uncoated", BASE_ICC_DIR + "/JapanColor2001Uncoated.icc");
        put("japan-color-2002-newspaper", BASE_ICC_DIR + "/JapanColor2002Newspaper.icc");
        put("japan-color-2003-web", BASE_ICC_DIR + "/JapanColor2003WebCoated.icc");
        put("japan-web-coated", BASE_ICC_DIR + "/JapanWebCoated.icc");
    }};

    /**
     * 默认ICC配置文件
     */
    private static final String DEFAULT_ICC_PROFILE = "pso-coated-v3";


    /**
     * ICC配置文件目录（绝对路径）
     */
    private static final String ICC_DIRECTORY = BASE_ICC_DIR + "/";

    /**
     * 自定义ICC文件存储目录（绝对路径）
     */
    private static final String CUSTOM_ICC_DIRECTORY = initCustomIccDir();

    /**
     * 初始化基础 ICC 目录（与 ColorSpaceConverter 同样的逻辑）
     * 与 Ghostscript 的 getAbsolutePath() 方式对齐
     *
     * @return 绝对路径的 ICC 目录
     */
    private static String initBaseIccDir() {
        // 优先级1: 环境变量
        String iccDir = System.getenv("ICC_PROFILES_DIR");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.info("✅ Using ICC_PROFILES_DIR environment variable: {}", iccDir);
            return iccDir;
        }

        // 优先级2: 系统属性
        iccDir = System.getProperty("icc.profiles.dir");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.info("✅ Using icc.profiles.dir system property: {}", iccDir);
            return iccDir;
        }

        // 优先级3: 默认相对路径，转换为绝对（与 Ghostscript 的 getAbsolutePath() 对齐）
        try {
            File iccDirFile = new File("./icc");
            String absolutePath = iccDirFile.getAbsolutePath();
            log.info("✅ Using default ICC directory (resolved to absolute path): {}", absolutePath);
            return absolutePath;
        } catch (Exception e) {
            log.error("Failed to resolve default ICC directory: {}", e.getMessage());
            return "./icc";  // 最后的降级方案
        }
    }

    private static String initCustomIccDir() {
        String customDir = System.getenv("CUSTOM_ICC_DIR");
        if (customDir != null && !customDir.trim().isEmpty()) {
            log.info("✅ Using CUSTOM_ICC_DIR environment variable: {}", customDir);
            return Paths.get(customDir).toAbsolutePath().normalize().toString();
        }

        customDir = System.getProperty("icc.custom.dir");
        if (customDir != null && !customDir.trim().isEmpty()) {
            log.info("✅ Using icc.custom.dir system property: {}", customDir);
            return Paths.get(customDir).toAbsolutePath().normalize().toString();
        }

        return Paths.get(BASE_ICC_DIR, "custom").toAbsolutePath().normalize().toString();
    }
    
    /**
     * 获取ICC配置文件路径
     * 
     * @param profileName ICC配置文件名称
     * @return ICC配置文件的完整路径，如果不存在返回null
     */
    public String getIccProfilePath(String profileName) {
        if (profileName == null || profileName.trim().isEmpty() || "default".equalsIgnoreCase(profileName)) {
            log.info("使用Ghostscript默认CMYK转换（不指定ICC配置文件）");
            return null;  // 返回 null，让 Ghostscript 使用默认转换
        }
        
        String profilePath = ICC_PROFILES.get(profileName.toLowerCase());
        if (profilePath != null) {
            File profileFile = new File(profilePath);
            if (profileFile.exists() && profileFile.isFile()) {
                log.info("找到ICC配置文件: {} -> {}", profileName, profilePath);
                return profilePath;
            } else {
                log.warn("ICC配置文件不存在: {} -> {}", profileName, profilePath);
            }
        } else {
            log.warn("未知的ICC配置文件名称: {}", profileName);
        }
        
        return null;
    }
    
    /**
     * 获取自定义ICC配置文件路径
     * 
     * @param customIccFileId 自定义ICC文件ID
     * @param customIccFileName 自定义ICC文件名
     * @return 自定义ICC配置文件的完整路径，如果不存在返回null
     */
    public String getCustomIccProfilePath(String customIccFileId, String customIccFileName) {
        if (customIccFileId == null || customIccFileName == null) {
            return null;
        }
        
        // 构建自定义ICC文件路径
        String customPath = Paths.get(CUSTOM_ICC_DIRECTORY, customIccFileId + "_" + customIccFileName)
                .toAbsolutePath()
                .normalize()
                .toString();
        
        File customFile = new File(customPath);
        if (customFile.exists() && customFile.isFile()) {
            log.info("找到自定义ICC配置文件: {} -> {}", customIccFileId, customPath);
            return customPath;
        } else {
            log.warn("自定义ICC配置文件不存在: {} -> {}", customIccFileId, customPath);
            return null;
        }
    }
    
    /**
     * 通过文件ID获取自定义ICC配置文件路径（新上传接口使用）
     * 
     * @param fileId 文件ID（UUID格式）
     * @return 自定义ICC配置文件的完整路径，如果不存在返回null
     */
    public String getCustomIccProfilePathById(String fileId) {
        if (fileId == null) {
            return null;
        }
        
        // 构建自定义ICC文件路径（新格式：fileId.icc）
        String customPath = Paths.get(CUSTOM_ICC_DIRECTORY, fileId + ".icc")
                .toAbsolutePath()
                .normalize()
                .toString();
        
        File customFile = new File(customPath);
        if (customFile.exists() && customFile.isFile()) {
            log.info("找到自定义ICC配置文件: {} -> {}", fileId, customPath);
            return customPath;
        } else {
            log.warn("自定义ICC配置文件不存在: {} -> {}", fileId, customPath);
            return null;
        }
    }
    
    /**
     * 解析ICC配置文件参数，支持预设和自定义文件
     * 
     * @param iccProfile ICC配置文件参数（如："pso-coated-v3" 或 "custom:fileId"）
     * @param customIccFileId 自定义ICC文件ID（可为null）
     * @return ICC配置文件路径
     */
    public String resolveIccProfilePath(String iccProfile, String customIccFileId) {
        // 优先使用自定义文件ID
        if (customIccFileId != null) {
            String customPath = getCustomIccProfilePathById(customIccFileId);
            if (customPath != null) {
                return customPath;
            }
        }
        
        // 检查是否是custom:fileId格式
        if (iccProfile != null && iccProfile.startsWith("custom:")) {
            String fileId = iccProfile.substring(7); // 去掉"custom:"前缀
            return getCustomIccProfilePathById(fileId);
        }
        
        // 使用预设ICC配置文件（如果 iccProfile 为 null 则返回 null，不使用 ICC）
        return getIccProfilePath(iccProfile);
    }

    /**
     * 验证ICC配置文件是否有效
     * 
     * @param iccProfilePath ICC配置文件路径
     * @return 是否为有效的ICC配置文件
     */
    public boolean validateIccProfile(String iccProfilePath) {
        if (iccProfilePath == null || iccProfilePath.trim().isEmpty()) {
            return false;
        }
        
        try {
            File iccFile = new File(iccProfilePath);
            if (!iccFile.exists() || !iccFile.isFile()) {
                log.warn("ICC配置文件不存在: {}", iccProfilePath);
                return false;
            }
            
            // 检查文件大小
            if (iccFile.length() < 128) {
                log.warn("ICC配置文件太小，可能不是有效的ICC文件: {}", iccProfilePath);
                return false;
            }
            
            // 读取ICC文件头部进行基本验证
            byte[] header = new byte[128];
            try {
                byte[] fileBytes = Files.readAllBytes(iccFile.toPath());
                if (fileBytes.length < 128) {
                    log.warn("ICC配置文件头部不完整: {}", iccProfilePath);
                    return false;
                }
                
                System.arraycopy(fileBytes, 0, header, 0, 128);
                
                // 验证ICC配置文件签名和基本结构
                if (isValidIccHeader(header)) {
                    log.info("ICC配置文件验证成功: {} (大小: {} bytes)", iccProfilePath, fileBytes.length);
                    return true;
                } else {
                    log.warn("ICC配置文件头部验证失败: {}", iccProfilePath);
                    return false;
                }
                
            } catch (IOException e) {
                log.error("读取ICC配置文件失败: {} - {}", iccProfilePath, e.getMessage());
                return false;
            }
            
        } catch (Exception e) {
            log.error("验证ICC配置文件时出错: {} - {}", iccProfilePath, e.getMessage());
            return false;
        }
    }
    
    /**
     * 验证ICC文件头部
     * 
     * @param header ICC文件头部字节数组
     * @return 是否为有效的ICC头部
     */
    private boolean isValidIccHeader(byte[] header) {
        try {
            // 检查文件大小字段 (字节0-3)
            int profileSize = ((header[0] & 0xFF) << 24) |
                             ((header[1] & 0xFF) << 16) |
                             ((header[2] & 0xFF) << 8) |
                             (header[3] & 0xFF);
            
            if (profileSize < 128) {
                return false;
            }
            
            // 检查颜色空间字段 (字节16-19)
            String colorSpace = new String(header, 16, 4).trim();
            boolean isCmykOrRgb = "CMYK".equals(colorSpace) || "RGB".equals(colorSpace.trim());
            
            if (isCmykOrRgb) {
                log.debug("ICC配置文件颜色空间: {}", colorSpace);
                return true;
            } else {
                log.debug("不支持的ICC配置文件颜色空间: {}", colorSpace);
                return false;
            }
            
        } catch (Exception e) {
            log.debug("ICC头部验证时出错: {}", e.getMessage());
            return false;
        }
    }
    
    /**
     * 获取所有可用的ICC配置文件名称
     * 
     * @return 可用的ICC配置文件名称集合
     */
    public Set<String> getAvailableIccProfiles() {
        return ICC_PROFILES.keySet();
    }

    public Path getCustomIccDirectory() {
        return Paths.get(CUSTOM_ICC_DIRECTORY).toAbsolutePath().normalize();
    }
    
    /**
     * 获取ICC配置文件的显示名称
     *
     * @param profileName ICC配置文件名称
     * @return 显示名称
     */
    public String getDisplayName(String profileName) {
        if (profileName == null) {
            return "Unknown";
        }

        switch (profileName.toLowerCase()) {
            // 欧洲标准 (FOGRA)
            case "fogra59":
            case "eci-cmyk-v2":
                return "FOGRA59 (eciCMYK_v2.icc)";
            case "fogra51":
            case "pso-coated-v3":
                return "PSO Coated v3 [FOGRA 51] (PSOcoated_v3.icc)";
            case "fogra52":
            case "pso-uncoated-v3":
                return "PSO Uncoated v3 [FOGRA 52] (PSouncoated_v3_FOGRA52.icc)";
            case "fogra47":
            case "pso-uncoated":
                return "PSO Uncoated [FOGRA47] (PSO_Uncoated_ISO12647_eci.icc)";
            case "fogra39":
                return "FOGRA39 / Coated FOGRA39 (CoatedFOGRA39.icc)";
            case "iso-coated-v2":
            case "iso-coated-v2-300":
                return "ISO Coated v2 300% [FOGRA39] (ISOcoated_v2_300_eci.icc)";
            case "coated-fogra39":
                return "Coated FOGRA39 (CoatedFOGRA39.icc)";

            // 北美标准 (GRACoL, SWOP)
            case "gracol-2006":
            case "gracol-2006-coated":
                return "GRACoL 2006 Coated (CoatedGRACoL2006.icc)";
            case "swop-2006-grade3":
                return "SWOP 2006 Grade #3 (WebCoatedSWOP2006Grade3.icc)";
            case "swop-2006-grade5":
                return "SWOP 2006 Grade #5 (WebCoatedSWOP2006Grade5.icc)";
            case "us-web-coated":
            case "us-web-coated-swop":
                return "U.S. Web Coated (SWOP) v2 (USWebCoatedSWOP.icc)";

            // 日本标准 (Japan Color)
            case "japan-color-2011":
                return "Japan Color 2011 (JapanColor2011Coated.icc)";
            case "japan-color-2001":
            case "japan-color":
                return "Japan Color 2001 Coated (JapanColor2001Coated.icc)";
            case "japan-color-2001-uncoated":
                return "Japan Color 2001 Uncoated (JapanColor2001Uncoated.icc)";
            case "japan-color-2002-newspaper":
                return "Japan Color 2002 Newspaper (JapanColor2002Newspaper.icc)";
            case "japan-color-2003-web":
                return "Japan Color 2003 Web Coated (JapanColor2003WebCoated.icc)";
            case "japan-web-coated":
                return "Japan Web Coated (Ad) (JapanWebCoated.icc)";

            // 默认
            case "default":
                return "默认 (Ghostscript默认CMYK)";
            default:
                return profileName;
        }
    }
    
    /**
     * 确保ICC目录存在
     */
    public void ensureIccDirectoryExists() {
        try {
            Path iccDir = Paths.get(ICC_DIRECTORY);
            if (!Files.exists(iccDir)) {
                Files.createDirectories(iccDir);
                log.info("创建ICC配置文件目录: {}", ICC_DIRECTORY);
            }
            
            Path customIccDir = Paths.get(CUSTOM_ICC_DIRECTORY);
            if (!Files.exists(customIccDir)) {
                Files.createDirectories(customIccDir);
                log.info("创建自定义ICC配置文件目录: {}", CUSTOM_ICC_DIRECTORY);
            }
        } catch (IOException e) {
            log.error("创建ICC目录失败: {}", e.getMessage());
        }
    }
    
    /**
     * 解析ICC配置文件的详细信息
     * 
     * @param iccProfilePath ICC配置文件路径
     * @return ICC配置文件信息
     */
    public Map<String, Object> getIccProfileInfo(String iccProfilePath) {
        Map<String, Object> info = new HashMap<>();
        
        try {
            File iccFile = new File(iccProfilePath);
            if (!iccFile.exists()) {
                info.put("error", "ICC配置文件不存在");
                return info;
            }
            
            byte[] iccData = Files.readAllBytes(iccFile.toPath());
            info.put("fileSize", iccData.length);
            info.put("filePath", iccProfilePath);
            
            if (iccData.length >= 128) {
                // 解析ICC头部信息
                int profileSize = ((iccData[0] & 0xFF) << 24) |
                                 ((iccData[1] & 0xFF) << 16) |
                                 ((iccData[2] & 0xFF) << 8) |
                                 (iccData[3] & 0xFF);
                
                String colorSpace = new String(iccData, 16, 4).trim();
                String deviceClass = new String(iccData, 12, 4).trim();
                
                info.put("profileSize", profileSize);
                info.put("colorSpace", colorSpace);
                info.put("deviceClass", deviceClass);
                info.put("valid", isValidIccHeader(iccData));
            }
            
        } catch (Exception e) {
            info.put("error", "解析ICC配置文件失败: " + e.getMessage());
        }
        
        return info;
    }
}
