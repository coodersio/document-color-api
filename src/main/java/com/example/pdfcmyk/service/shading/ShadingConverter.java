package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
















public class ShadingConverter {

    private static final Logger log = LoggerFactory.getLogger(ShadingConverter.class);

    






    public static ConversionResult convertShading(PdfDictionary shading, String shadingName) {
        if (shading == null) {
            return ConversionResult.error("Shading is null");
        }

        try {
            
            PdfNumber shadingType = shading.getAsNumber(PdfName.ShadingType);
            if (shadingType == null) {
                return ConversionResult.error("ShadingType missing");
            }

            int type = shadingType.intValue();

            
            if (type != 2 && type != 3) {
                return ConversionResult.unsupported(
                    "Shading Type " + type + " not supported in MVP. " +
                    "Only Type 2 (Axial) and Type 3 (Radial) are supported."
                );
            }

            
            PdfObject colorSpaceObj = shading.get(PdfName.ColorSpace);
            if (colorSpaceObj == null) {
                return ConversionResult.error("ColorSpace missing");
            }

            String colorSpaceName = getColorSpaceName(colorSpaceObj);

            log.info("  Converting Shading '{}' (Type {}): ColorSpace = {}",
                shadingName, type, colorSpaceName);

            
            if ("/DeviceCMYK".equals(colorSpaceName)) {
                log.info("    → Already CMYK, skipping");
                return ConversionResult.skipped("Already CMYK");
            }

            
            
            if (!"/DeviceRGB".equals(colorSpaceName) && !"DeviceRGB".equals(colorSpaceName) &&
                !"/DeviceGray".equals(colorSpaceName) && !"DeviceGray".equals(colorSpaceName) &&
                !"/ICCBased".equals(colorSpaceName) && !"ICCBased".equals(colorSpaceName)) {
                return ConversionResult.unsupported(
                    "ColorSpace " + colorSpaceName + " not supported in MVP. " +
                    "Supported: /DeviceRGB, /DeviceGray, /ICCBased(RGB)"
                );
            }

            
            if ("/ICCBased".equals(colorSpaceName) || "ICCBased".equals(colorSpaceName)) {
                int components = getICCBasedComponents(colorSpaceObj);
                if (components == 4) {
                    
                    log.info("    → ICCBased CMYK detected, skipping");
                    return ConversionResult.skipped("ICCBased CMYK, already CMYK");
                } else if (components != 3 && components != 1) {
                    return ConversionResult.unsupported(
                        "ICCBased with " + components + " components not supported"
                    );
                }
                
                log.info("    → ICCBased {} components detected, treating as {}",
                    components, components == 3 ? "RGB" : "Gray");

                
                colorSpaceName = components == 3 ? "DeviceRGB" : "DeviceGray";
            }

            
            if (colorSpaceName.startsWith("/")) {
                colorSpaceName = colorSpaceName.substring(1);
            }

            
            PdfObject functionObj = shading.get(PdfName.Function);
            if (functionObj == null) {
                return ConversionResult.error("Function missing in Shading");
            }

            FunctionConverter.ConversionResult functionResult = convertShadingFunction(
                functionObj,
                colorSpaceName
            );

            if (!functionResult.isSuccess() && !functionResult.isSkipped()) {
                
                String message = "Function conversion failed: " + functionResult.getMessage();
                if (functionResult.isUnsupported()) {
                    return ConversionResult.unsupported(message, functionResult);
                } else {
                    return ConversionResult.error(message, functionResult);
                }
            }

            
            shading.put(PdfName.ColorSpace, PdfName.DeviceCMYK);

            log.info("    → Converted: {} → /DeviceCMYK ✅", colorSpaceName);

            return ConversionResult.success(
                "Shading Type " + type + " converted from " + colorSpaceName + " to /DeviceCMYK",
                type,
                colorSpaceName,
                "/DeviceCMYK",
                functionResult
            );

        } catch (Exception e) {
            log.error("Failed to convert Shading '{}': {}", shadingName, e.getMessage(), e);
            return ConversionResult.error("Exception: " + e.getMessage());
        }
    }

    










    private static FunctionConverter.ConversionResult convertShadingFunction(
            PdfObject functionObj,
            String sourceColorSpaceName) {

        log.debug("    Converting Function, type: {}, class: {}",
            functionObj.getType(), functionObj.getClass().getSimpleName());

        
        
        
        if (functionObj.isStream() || functionObj instanceof PdfStream) {
            log.debug("    Function is PdfStream (likely Type 4), converting directly");
            return FunctionConverter.convertFunction((PdfDictionary) functionObj, sourceColorSpaceName);
        }

        
        if (functionObj.isDictionary()) {
            log.debug("    Function is Dictionary, converting directly");
            return FunctionConverter.convertFunction((PdfDictionary) functionObj, sourceColorSpaceName);
        }

        
        if (functionObj.isIndirectReference()) {
            log.debug("    Function is IndirectReference, resolving...");
            PdfObject resolved = ((PdfIndirectReference) functionObj).getRefersTo();

            if (resolved == null) {
                log.warn("    Failed to resolve indirect reference");
                return FunctionConverter.ConversionResult.error("Failed to resolve Function indirect reference");
            }

            log.debug("    Resolved to: type={}, class={}",
                resolved.getType(), resolved.getClass().getSimpleName());

            
            if (resolved.isDictionary()) {
                log.debug("    Resolved Function is Dictionary/Stream, converting");
                return FunctionConverter.convertFunction((PdfDictionary) resolved, sourceColorSpaceName);
            } else if (resolved.isArray()) {
                log.debug("    Resolved Function is Array, converting array");
                return convertFunctionArray((PdfArray) resolved, sourceColorSpaceName);
            } else {
                log.warn("    Resolved Function is neither Dictionary nor Array: {}", resolved.getClass().getSimpleName());
            }
        }

        
        if (functionObj.isArray()) {
            log.debug("    Function is Array, converting array");
            return convertFunctionArray((PdfArray) functionObj, sourceColorSpaceName);
        }

        log.error("    Unknown Function object type: type={}, class={}, isDictionary={}, isArray={}, isIndirectReference={}",
            functionObj.getType(), functionObj.getClass().getSimpleName(),
            functionObj.isDictionary(), functionObj.isArray(), functionObj.isIndirectReference());

        return FunctionConverter.ConversionResult.error("Unknown Function object type: " + functionObj.getClass().getSimpleName());
    }

    








    private static FunctionConverter.ConversionResult convertFunctionArray(
            PdfArray functionsArray,
            String sourceColorSpaceName) {

        int totalCount = functionsArray.size();
        int successCount = 0;
        int skipCount = 0;
        int errorCount = 0;

        for (int i = 0; i < totalCount; i++) {
            PdfObject obj = functionsArray.get(i);

            PdfDictionary function = null;
            if (obj.isDictionary()) {
                function = (PdfDictionary) obj;
            } else if (obj.isIndirectReference()) {
                PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
                if (resolved != null && resolved.isDictionary()) {
                    function = (PdfDictionary) resolved;
                }
            }

            if (function == null) {
                log.warn("    Function[{}] is not a dictionary, skipping", i);
                errorCount++;
                continue;
            }

            FunctionConverter.ConversionResult result = FunctionConverter.convertFunction(
                function,
                sourceColorSpaceName
            );

            if (result.isSuccess()) {
                successCount++;
            } else if (result.isSkipped()) {
                skipCount++;
            } else {
                errorCount++;
                log.warn("    Function[{}] conversion failed: {}", i, result.getMessage());
            }
        }

        
        String message = String.format(
            "Function Array: %d/%d converted (%d skipped, %d errors)",
            successCount, totalCount, skipCount, errorCount
        );

        if (errorCount > 0) {
            return FunctionConverter.ConversionResult.error(message);
        } else if (successCount > 0) {
            return FunctionConverter.ConversionResult.success(message, -1, 4);
        } else {
            return FunctionConverter.ConversionResult.skipped(message);
        }
    }

    









    private static String getColorSpaceName(PdfObject colorSpaceObj) {
        if (colorSpaceObj.isName()) {
            return ((PdfName) colorSpaceObj).getValue();
        }

        if (colorSpaceObj.isArray()) {
            PdfArray array = (PdfArray) colorSpaceObj;
            if (array.size() > 0 && array.get(0).isName()) {
                return ((PdfName) array.get(0)).getValue();
            }
        }

        return "Unknown";
    }

    








    private static int getICCBasedComponents(PdfObject colorSpaceObj) {
        
        PdfArray array = null;

        if (colorSpaceObj.isArray()) {
            array = (PdfArray) colorSpaceObj;
        } else if (colorSpaceObj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) colorSpaceObj).getRefersTo();
            if (resolved != null && resolved.isArray()) {
                array = (PdfArray) resolved;
            }
        }

        if (array == null || array.size() < 2) {
            log.debug("ICCBased: invalid array structure");
            return -1;
        }

        
        
        PdfObject iccStreamObj = array.get(1);

        PdfStream iccStream = null;
        if (iccStreamObj.isStream()) {
            iccStream = (PdfStream) iccStreamObj;
        } else if (iccStreamObj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) iccStreamObj).getRefersTo();
            if (resolved != null && resolved.isStream()) {
                iccStream = (PdfStream) resolved;
            }
        }

        if (iccStream == null) {
            log.debug("ICCBased: cannot resolve ICC stream");
            return -1;
        }

        
        PdfNumber n = iccStream.getAsNumber(PdfName.N);
        int components = n != null ? n.intValue() : -1;

        log.debug("ICCBased: {} components detected", components);
        return components;
    }

    


    public static class ConversionResult {
        public enum Status {
            SUCCESS,      
            SKIPPED,      
            UNSUPPORTED,  
            ERROR         
        }

        private final Status status;
        private final String message;
        private final int shadingType;           
        private final String sourceColorSpace;   
        private final String targetColorSpace;   
        private final FunctionConverter.ConversionResult functionResult;

        private ConversionResult(Status status, String message, int shadingType,
                                 String sourceColorSpace, String targetColorSpace,
                                 FunctionConverter.ConversionResult functionResult) {
            this.status = status;
            this.message = message;
            this.shadingType = shadingType;
            this.sourceColorSpace = sourceColorSpace;
            this.targetColorSpace = targetColorSpace;
            this.functionResult = functionResult;
        }

        public static ConversionResult success(String message, int shadingType,
                                                String sourceColorSpace, String targetColorSpace,
                                                FunctionConverter.ConversionResult functionResult) {
            return new ConversionResult(Status.SUCCESS, message, shadingType, sourceColorSpace, targetColorSpace, functionResult);
        }

        public static ConversionResult skipped(String message) {
            return new ConversionResult(Status.SKIPPED, message, -1, null, null, null);
        }

        public static ConversionResult unsupported(String message) {
            return new ConversionResult(Status.UNSUPPORTED, message, -1, null, null, null);
        }

        public static ConversionResult unsupported(String message, FunctionConverter.ConversionResult functionResult) {
            return new ConversionResult(Status.UNSUPPORTED, message, -1, null, null, functionResult);
        }

        public static ConversionResult error(String message) {
            return new ConversionResult(Status.ERROR, message, -1, null, null, null);
        }

        public static ConversionResult error(String message, FunctionConverter.ConversionResult functionResult) {
            return new ConversionResult(Status.ERROR, message, -1, null, null, functionResult);
        }

        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }

        public boolean isSkipped() {
            return status == Status.SKIPPED;
        }

        public boolean isUnsupported() {
            return status == Status.UNSUPPORTED;
        }

        public boolean isError() {
            return status == Status.ERROR;
        }

        public Status getStatus() {
            return status;
        }

        public String getMessage() {
            return message;
        }

        public int getShadingType() {
            return shadingType;
        }

        public String getSourceColorSpace() {
            return sourceColorSpace;
        }

        public String getTargetColorSpace() {
            return targetColorSpace;
        }

        public FunctionConverter.ConversionResult getFunctionResult() {
            return functionResult;
        }

        @Override
        public String toString() {
            return String.format("%s: %s", status, message);
        }
    }
}
