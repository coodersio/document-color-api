package com.example.pdfcmyk.controller;

import com.example.pdfcmyk.service.ColorConversionService;
import com.example.pdfcmyk.service.IccProfileManager;
import com.example.pdfcmyk.dto.RgbaToCmykRequest;
import com.example.pdfcmyk.dto.RgbaToCmykResponse;
import com.example.pdfcmyk.dto.CmykPreviewRequest;
import com.example.pdfcmyk.dto.CmykPreviewResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 颜色转换REST控制器
 * 提供RGBA到CMYK颜色转换的API接口
 */
@RestController
@RequestMapping("/pdf/color")
// @CrossOrigin 由Nginx统一处理CORS
public class ColorConversionController {

    private static final Logger log = LoggerFactory.getLogger(ColorConversionController.class);
    
    private final ColorConversionService colorConversionService;
    private final IccProfileManager iccProfileManager;

    public ColorConversionController(ColorConversionService colorConversionService, 
                                   IccProfileManager iccProfileManager) {
        this.colorConversionService = colorConversionService;
        this.iccProfileManager = iccProfileManager;
    }

    /**
     * RGBA颜色数组转换为CMYK
     * 
     * @param request 包含RGBA颜色数组和ICC配置文件信息的请求
     * @return CMYK转换结果
     */
    @PostMapping(value = "/convert-rgba-to-cmyk", 
                consumes = MediaType.APPLICATION_JSON_VALUE, 
                produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> convertRgbaToCmyk(@RequestBody RgbaToCmykRequest request) {
        try {
            log.info("收到RGBA到CMYK转换请求，颜色数量: {}, ICC配置文件: {}", 
                    request.getRgbaColors() != null ? request.getRgbaColors().size() : 0, 
                    request.getOutputIccProfile());

            // 验证请求参数
            if (request.getRgbaColors() == null || request.getRgbaColors().isEmpty()) {
                return createErrorResponse("RGBA颜色数组不能为空", HttpStatus.BAD_REQUEST);
            }

            if (request.getRgbaColors().size() > 1000) {
                return createErrorResponse("颜色数量过多，最大支持1000个颜色", HttpStatus.BAD_REQUEST);
            }

            // 执行颜色转换
            RgbaToCmykResponse response = colorConversionService.convertRgbaToCmyk(request);

            if (response.isSuccess()) {
                log.info("RGBA到CMYK转换成功，处理了{}个颜色，耗时{}ms", 
                        response.getProcessedColors(), response.getProcessingTimeMs());
                return ResponseEntity.ok(response);
            } else {
                log.error("RGBA到CMYK转换失败: {}", response.getErrorMessage());
                return createErrorResponse(response.getErrorMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
            }

        } catch (Exception e) {
            log.error("RGBA到CMYK转换时出错", e);
            return createErrorResponse("转换失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 获取可用的ICC配置文件列表
     * 
     * @return 可用的ICC配置文件信息
     */
    @GetMapping("/icc-profiles")
    public ResponseEntity<Map<String, Object>> getAvailableIccProfiles() {
        try {
            Map<String, Object> response = new HashMap<>();
            Map<String, String> profiles = new HashMap<>();
            
            // 添加预定义的ICC配置文件
            for (String profileName : iccProfileManager.getAvailableIccProfiles()) {
                String displayName = iccProfileManager.getDisplayName(profileName);
                String profilePath = iccProfileManager.getIccProfilePath(profileName);
                boolean available = profilePath != null && iccProfileManager.validateIccProfile(profilePath);
                
                profiles.put(profileName, displayName + (available ? " (可用)" : " (不可用)"));
            }
            
            // 添加默认选项
            profiles.put("default", "默认 (无ICC配置文件)");
            
            response.put("profiles", profiles);
            response.put("defaultProfile", "pso-coated-v3");
            response.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取ICC配置文件列表时出错", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "获取ICC配置文件列表失败: " + e.getMessage()));
        }
    }

    /**
     * 获取特定ICC配置文件的详细信息
     * 
     * @param profileName ICC配置文件名称
     * @return ICC配置文件详细信息
     */
    @GetMapping("/icc-profiles/{profileName}")
    public ResponseEntity<Map<String, Object>> getIccProfileInfo(@PathVariable String profileName) {
        try {
            String profilePath = iccProfileManager.getIccProfilePath(profileName);
            
            if (profilePath == null) {
                return createErrorResponse("ICC配置文件不存在: " + profileName, HttpStatus.NOT_FOUND);
            }
            
            Map<String, Object> profileInfo = iccProfileManager.getIccProfileInfo(profilePath);
            profileInfo.put("profileName", profileName);
            profileInfo.put("displayName", iccProfileManager.getDisplayName(profileName));
            profileInfo.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
            return ResponseEntity.ok(profileInfo);

        } catch (Exception e) {
            log.error("获取ICC配置文件信息时出错", e);
            return createErrorResponse("获取ICC配置文件信息失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 生成单个CMYK颜色的预览图
     * 
     * @param request CMYK预览请求
     * @return CMYK预览响应
     */
    @PostMapping(value = "/cmyk-preview", 
                consumes = MediaType.APPLICATION_JSON_VALUE, 
                produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> generateCmykPreview(@RequestBody CmykPreviewRequest request) {
        try {
            log.info("收到CMYK预览请求: CMYK({}, {}, {}, {}), ICC配置文件: {}, 图片尺寸: {}", 
                    request.getCmyk() != null ? request.getCmyk().getC() : "null",
                    request.getCmyk() != null ? request.getCmyk().getM() : "null",
                    request.getCmyk() != null ? request.getCmyk().getY() : "null",
                    request.getCmyk() != null ? request.getCmyk().getK() : "null",
                    request.getOutputIccProfile(),
                    request.getImageSize());

            // 验证请求参数
            if (request.getCmyk() == null) {
                return createErrorResponse("CMYK颜色参数不能为空", HttpStatus.BAD_REQUEST);
            }

            if (!request.isValid()) {
                return createErrorResponse("CMYK颜色参数无效或图片尺寸超出范围(10-500像素)", HttpStatus.BAD_REQUEST);
            }

            // 生成预览图
            CmykPreviewResponse response = colorConversionService.generateCmykPreview(request);

            if (response.isSuccess()) {
                log.info("CMYK预览图生成成功，尺寸: {}x{}px, 耗时: {}ms", 
                        response.getImageSize(), response.getImageSize(), response.getProcessingTimeMs());
                return ResponseEntity.ok(response);
            } else {
                log.error("CMYK预览图生成失败: {}", response.getErrorMessage());
                return createErrorResponse(response.getErrorMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
            }

        } catch (Exception e) {
            log.error("CMYK预览图生成时出错", e);
            return createErrorResponse("预览图生成失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 创建错误响应
     * 
     * @param message 错误消息
     * @param status HTTP状态码
     * @return 错误响应实体
     */

    private ResponseEntity<Map<String, Object>> createErrorResponse(String message, HttpStatus status) {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", true);
        errorResponse.put("message", message);
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", status.value());
        
        return new ResponseEntity<>(errorResponse, status);
    }
}