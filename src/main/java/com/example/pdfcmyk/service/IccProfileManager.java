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





@Service
public class IccProfileManager {

    private static final Logger log = LoggerFactory.getLogger(IccProfileManager.class);

    
    private static final String BASE_ICC_DIR = initBaseIccDir();

    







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

    


    private static final String DEFAULT_ICC_PROFILE = "pso-coated-v3";


    


    private static final String ICC_DIRECTORY = BASE_ICC_DIR + "/";

    


    private static final String CUSTOM_ICC_DIRECTORY = initCustomIccDir();

    





    private static String initBaseIccDir() {
        
        String iccDir = System.getenv("ICC_PROFILES_DIR");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.info("✅ Using ICC_PROFILES_DIR environment variable: {}", iccDir);
            return iccDir;
        }

        
        iccDir = System.getProperty("icc.profiles.dir");
        if (iccDir != null && !iccDir.trim().isEmpty()) {
            log.info("✅ Using icc.profiles.dir system property: {}", iccDir);
            return iccDir;
        }

        
        try {
            File iccDirFile = new File("./icc");
            String absolutePath = iccDirFile.getAbsolutePath();
            log.info("✅ Using default ICC directory (resolved to absolute path): {}", absolutePath);
            return absolutePath;
        } catch (Exception e) {
            log.error("Failed to resolve default ICC directory: {}", e.getMessage());
            return "./icc";  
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
    
    





    public String getIccProfilePath(String profileName) {
        if (profileName == null || profileName.trim().isEmpty() || "default".equalsIgnoreCase(profileName)) {
            log.info("使用Ghostscript默认CMYK转换（不指定ICC配置文件）");
            return null;  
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
    
    






    public String getCustomIccProfilePath(String customIccFileId, String customIccFileName) {
        if (customIccFileId == null || customIccFileName == null) {
            return null;
        }
        
        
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
    
    





    public String getCustomIccProfilePathById(String fileId) {
        if (fileId == null) {
            return null;
        }
        
        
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
    
    






    public String resolveIccProfilePath(String iccProfile, String customIccFileId) {
        
        if (customIccFileId != null) {
            String customPath = getCustomIccProfilePathById(customIccFileId);
            if (customPath != null) {
                return customPath;
            }
        }
        
        
        if (iccProfile != null && iccProfile.startsWith("custom:")) {
            String fileId = iccProfile.substring(7); 
            return getCustomIccProfilePathById(fileId);
        }
        
        
        return getIccProfilePath(iccProfile);
    }

    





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
            
            
            if (iccFile.length() < 128) {
                log.warn("ICC配置文件太小，可能不是有效的ICC文件: {}", iccProfilePath);
                return false;
            }
            
            
            byte[] header = new byte[128];
            try {
                byte[] fileBytes = Files.readAllBytes(iccFile.toPath());
                if (fileBytes.length < 128) {
                    log.warn("ICC配置文件头部不完整: {}", iccProfilePath);
                    return false;
                }
                
                System.arraycopy(fileBytes, 0, header, 0, 128);
                
                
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
    
    





    private boolean isValidIccHeader(byte[] header) {
        try {
            
            int profileSize = ((header[0] & 0xFF) << 24) |
                             ((header[1] & 0xFF) << 16) |
                             ((header[2] & 0xFF) << 8) |
                             (header[3] & 0xFF);
            
            if (profileSize < 128) {
                return false;
            }
            
            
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
    
    




    public Set<String> getAvailableIccProfiles() {
        return ICC_PROFILES.keySet();
    }

    public Path getCustomIccDirectory() {
        return Paths.get(CUSTOM_ICC_DIRECTORY).toAbsolutePath().normalize();
    }
    
    





    public String getDisplayName(String profileName) {
        if (profileName == null) {
            return "Unknown";
        }

        switch (profileName.toLowerCase()) {
            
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

            
            case "default":
                return "默认 (Ghostscript默认CMYK)";
            default:
                return profileName;
        }
    }
    
    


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
