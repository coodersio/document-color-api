package com.example.pdfcmyk.controller;

import com.example.pdfcmyk.service.IccProfileManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;




@RestController
@RequestMapping("/pdf/icc")

public class IccUploadController {

    private static final Logger log = LoggerFactory.getLogger(IccUploadController.class);
    
    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024; 
    private static final String FILE_ID_PATTERN = "^[a-zA-Z0-9_-]{1,128}$";

    private final IccProfileManager iccProfileManager;

    public IccUploadController(IccProfileManager iccProfileManager) {
        this.iccProfileManager = iccProfileManager;
    }

    










    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadIccFile(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "icc", required = false) MultipartFile iccFile,
            @RequestParam(value = "fileId", required = false) String fileId) {
        try {
            
            MultipartFile uploadFile = file != null ? file : iccFile;
            
            if (uploadFile == null) {
                log.error("ICC文件上传请求缺少文件参数");
                return createErrorResponse("缺少文件参数，请提供file或icc参数", HttpStatus.BAD_REQUEST);
            }
            
            log.info("收到ICC文件上传请求，参数: file={}, icc={}, fileId={}", 
                    file != null ? file.getOriginalFilename() : "null",
                    iccFile != null ? iccFile.getOriginalFilename() : "null",
                    fileId);
            log.info("使用文件: {}, 大小: {} bytes", 
                    uploadFile.getOriginalFilename(), uploadFile.getSize());
            
            
            ResponseEntity<?> validationError = validateIccFile(uploadFile);
            if (validationError != null) {
                return validationError;
            }
            
            
            Path uploadDir = createUploadDirectoryIfNeeded();
            
            
            String uniqueId = resolveFileId(fileId);
            String originalName = uploadFile.getOriginalFilename();
            String fileName = uniqueId + ".icc";
            
            
            Path filePath = uploadDir.resolve(fileName).normalize();
            if (!filePath.startsWith(uploadDir)) {
                return createErrorResponse("无效的ICC文件ID", HttpStatus.BAD_REQUEST);
            }
            Files.copy(uploadFile.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);
            
            
            boolean isValidIcc = validateIccFileContent(filePath);
            if (!isValidIcc) {
                
                Files.deleteIfExists(filePath);
                return createErrorResponse("无效的ICC配置文件格式", HttpStatus.BAD_REQUEST);
            }
            
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("fileId", uniqueId);
            response.put("originalFileName", originalName);
            response.put("savedFileName", fileName);
            response.put("filePath", "/icc/custom/" + fileName);
            response.put("fileSize", uploadFile.getSize());
            response.put("uploadTime", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            response.put("message", "ICC配置文件上传成功");
            
            log.info("ICC文件上传成功: {} -> {}, 大小: {} bytes", 
                    originalName, fileName, uploadFile.getSize());
            
            return ResponseEntity.ok(response);
            
        } catch (IllegalArgumentException e) {
            return createErrorResponse(e.getMessage(), HttpStatus.BAD_REQUEST);
        } catch (IOException e) {
            log.error("ICC文件上传失败", e);
            return createErrorResponse("文件保存失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        } catch (Exception e) {
            log.error("ICC文件上传时出现未知错误", e);
            return createErrorResponse("上传失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
    
    




    @GetMapping("/custom-files")
    public ResponseEntity<?> getCustomIccFiles() {
        try {
            Path customDir = iccProfileManager.getCustomIccDirectory();
            
            if (!Files.exists(customDir)) {
                return ResponseEntity.ok(Map.of(
                    "customFiles", new HashMap<>(),
                    "count", 0,
                    "message", "暂无自定义ICC配置文件"
                ));
            }
            
            Map<String, Object> customFiles = new HashMap<>();
            
            try (Stream<Path> paths = Files.list(customDir)) {
                paths.filter(this::isSupportedIccPath)
                    .forEach(path -> {
                        try {
                            File file = path.toFile();
                            String fileName = file.getName();
                            String fileId = fileName.substring(0, fileName.lastIndexOf('.'));

                            Map<String, Object> fileInfo = new HashMap<>();
                            fileInfo.put("fileName", fileName);
                            fileInfo.put("fileSize", file.length());
                            fileInfo.put("lastModified",
                                LocalDateTime.ofEpochSecond(file.lastModified() / 1000, 0,
                                    java.time.ZoneOffset.systemDefault().getRules().getOffset(
                                        java.time.Instant.ofEpochMilli(file.lastModified())))
                                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                            fileInfo.put("filePath", "/icc/custom/" + fileName);

                            customFiles.put(fileId, fileInfo);
                        } catch (Exception e) {
                            log.warn("读取ICC文件信息失败: {}", path, e);
                        }
                    });
            }
            
            Map<String, Object> response = new HashMap<>();
            response.put("customFiles", customFiles);
            response.put("count", customFiles.size());
            response.put("uploadDirectory", customDir.toString());
            response.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("获取自定义ICC文件列表失败", e);
            return createErrorResponse("获取文件列表失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
    
    





    @DeleteMapping("/custom-files/{fileId}")
    public ResponseEntity<?> deleteCustomIccFile(@PathVariable String fileId) {
        try {
            validateFileId(fileId);
            Path customDir = iccProfileManager.getCustomIccDirectory();
            Path filePath = customDir.resolve(fileId + ".icc").normalize();
            if (!filePath.startsWith(customDir)) {
                return createErrorResponse("无效的ICC文件ID", HttpStatus.BAD_REQUEST);
            }
            
            if (!Files.exists(filePath)) {
                return createErrorResponse("ICC文件不存在: " + fileId, HttpStatus.NOT_FOUND);
            }
            
            Files.delete(filePath);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("fileId", fileId);
            response.put("message", "ICC配置文件删除成功");
            response.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            
            log.info("删除自定义ICC文件: {}", fileId);
            
            return ResponseEntity.ok(response);
            
        } catch (IllegalArgumentException e) {
            return createErrorResponse(e.getMessage(), HttpStatus.BAD_REQUEST);
        } catch (Exception e) {
            log.error("删除ICC文件失败: {}", fileId, e);
            return createErrorResponse("删除文件失败: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
    
    


    private ResponseEntity<?> validateIccFile(MultipartFile file) {
        if (file.isEmpty()) {
            return createErrorResponse("文件不能为空", HttpStatus.BAD_REQUEST);
        }
        
        String fileName = file.getOriginalFilename();
        String lowerName = fileName == null ? "" : fileName.toLowerCase();
        if (!lowerName.endsWith(".icc") && !lowerName.endsWith(".icm")) {
            return createErrorResponse("只支持.icc或.icm格式的配置文件", HttpStatus.BAD_REQUEST);
        }
        
        if (file.getSize() > MAX_FILE_SIZE) {
            return createErrorResponse("文件大小不能超过10MB", HttpStatus.BAD_REQUEST);
        }
        
        return null;
    }
    
    


    private boolean validateIccFileContent(Path filePath) {
        try {
            byte[] fileBytes = Files.readAllBytes(filePath);
            
            
            if (fileBytes.length < 128) {
                log.warn("ICC文件太小，可能不是有效的ICC配置文件");
                return false;
            }
            
            
            if (fileBytes.length > 40) {
                String signature = new String(fileBytes, 36, 4);
                if (!"acsp".equals(signature)) {
                    log.warn("ICC文件缺少有效签名，可能不是标准ICC配置文件");
                    return false;
                }
            }
            
            return true;
            
        } catch (Exception e) {
            log.error("验证ICC文件内容失败", e);
            return false;
        }
    }
    
    


    private Path createUploadDirectoryIfNeeded() throws IOException {
        Path uploadDir = iccProfileManager.getCustomIccDirectory();
        if (!Files.exists(uploadDir)) {
            Files.createDirectories(uploadDir);
            log.info("创建ICC上传目录: {}", uploadDir.toAbsolutePath());
        }
        return uploadDir;
    }

    private String resolveFileId(String requestedFileId) {
        String resolved = (requestedFileId != null && !requestedFileId.trim().isEmpty())
                ? requestedFileId.trim()
                : UUID.randomUUID().toString();
        validateFileId(resolved);
        return resolved;
    }

    private void validateFileId(String fileId) {
        if (fileId == null || !fileId.matches(FILE_ID_PATTERN)) {
            throw new IllegalArgumentException("无效的ICC文件ID");
        }
    }

    private boolean isSupportedIccPath(Path path) {
        String lower = path.toString().toLowerCase();
        return lower.endsWith(".icc") || lower.endsWith(".icm");
    }
    
    


    private ResponseEntity<Map<String, Object>> createErrorResponse(String message, HttpStatus status) {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("success", false);
        errorResponse.put("error", true);
        errorResponse.put("message", message);
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", status.value());
        
        return new ResponseEntity<>(errorResponse, status);
    }
}
