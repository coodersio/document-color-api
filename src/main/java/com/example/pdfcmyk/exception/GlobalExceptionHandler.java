package com.example.pdfcmyk.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;





@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    


    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        log.warn("文件上传大小超限: {}", e.getMessage());

        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", true);
        errorResponse.put("message", "File size exceeds limit, maximum supported is 50MB");
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", HttpStatus.PAYLOAD_TOO_LARGE.value());

        return new ResponseEntity<>(errorResponse, HttpStatus.PAYLOAD_TOO_LARGE);
    }

    


    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException e) {
        log.warn("非法参数: {}", e.getMessage());
        
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", true);
        errorResponse.put("message", e.getMessage());
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", HttpStatus.BAD_REQUEST.value());
        
        return new ResponseEntity<>(errorResponse, HttpStatus.BAD_REQUEST);
    }

    


    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, Object>> handleRuntimeException(RuntimeException e) {
        log.error("运行时异常", e);

        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", true);
        errorResponse.put("message", sanitizeErrorMessage(e.getMessage()));
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());

        return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    


    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(Exception e) {
        log.error("未处理的异常", e);

        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("error", true);
        errorResponse.put("message", sanitizeErrorMessage(e.getMessage()));
        errorResponse.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        errorResponse.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());

        return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    



    private String sanitizeErrorMessage(String errorMessage) {
        if (errorMessage == null) {
            return "An error occurred while processing the request";
        }

        
        if (errorMessage.contains("prisma") ||
            errorMessage.contains("database") ||
            errorMessage.contains("SQL") ||
            errorMessage.contains("denied access") ||
            errorMessage.contains("connection") ||
            errorMessage.contains("schema")) {
            log.warn("检测到数据库相关错误，已脱敏: {}", errorMessage);
            return "Database operation failed, please try again later";
        }

        
        if (errorMessage.contains("/") || errorMessage.contains("\\")) {
            log.warn("检测到文件路径泄露，已脱敏: {}", errorMessage);
            return "File processing failed";
        }

        
        if (errorMessage.contains("at ") || errorMessage.contains(".java:")) {
            log.warn("检测到堆栈跟踪信息，已脱敏: {}", errorMessage);
            return "An error occurred while processing the request";
        }

        
        String sanitized = errorMessage
            .replaceAll("User `[^`]+`", "User `***`")
            .replaceAll("user '[^']+'", "user '***'")
            .replaceAll("database `[^`]+`", "database `***`")
            .replaceAll("host '[^']+'", "host '***'")
            .replaceAll("/[a-zA-Z0-9/_.-]+", "/***/")  
            .replaceAll("\\\\[a-zA-Z0-9\\\\._-]+", "\\***\\");  

        
        if (sanitized.length() > 100 || sanitized.contains("Exception") || sanitized.contains("Error")) {
            return "An error occurred while processing the request";
        }

        return sanitized;
    }
}
