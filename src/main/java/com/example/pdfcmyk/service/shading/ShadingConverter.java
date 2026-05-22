package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PDF Shading 转换器
 *
 * 负责将 PDF Shading 对象从 RGB/Gray ColorSpace 转换为 CMYK
 *
 * 转换步骤：
 * 1. 检查 Shading.ColorSpace
 * 2. 如果是 /DeviceRGB 或 /DeviceGray → 转换 Function → 修改 ColorSpace
 * 3. 如果是 /DeviceCMYK → 跳过
 *
 * 支持的 Shading 类型（MVP）：
 * - Type 2: Axial (线性渐变) ✅ 最常见
 * - Type 3: Radial (径向渐变) ✅ 常见
 * - Type 1, 4, 5, 6, 7: 未来扩展
 */
public class ShadingConverter {

    private static final Logger log = LoggerFactory.getLogger(ShadingConverter.class);

    /**
     * 转换 Shading 对象
     *
     * @param shading Shading 字典
     * @param shadingName Shading 名称（用于日志）
     * @return 转换结果
     */
    public static ConversionResult convertShading(PdfDictionary shading, String shadingName) {
        if (shading == null) {
            return ConversionResult.error("Shading is null");
        }

        try {
            // 1. 获取 ShadingType
            PdfNumber shadingType = shading.getAsNumber(PdfName.ShadingType);
            if (shadingType == null) {
                return ConversionResult.error("ShadingType missing");
            }

            int type = shadingType.intValue();

            // MVP 仅支持 Type 2, 3
            if (type != 2 && type != 3) {
                return ConversionResult.unsupported(
                    "Shading Type " + type + " not supported in MVP. " +
                    "Only Type 2 (Axial) and Type 3 (Radial) are supported."
                );
            }

            // 2. 获取 ColorSpace
            PdfObject colorSpaceObj = shading.get(PdfName.ColorSpace);
            if (colorSpaceObj == null) {
                return ConversionResult.error("ColorSpace missing");
            }

            String colorSpaceName = getColorSpaceName(colorSpaceObj);

            log.info("  Converting Shading '{}' (Type {}): ColorSpace = {}",
                shadingName, type, colorSpaceName);

            // 3. 检查是否需要转换
            if ("/DeviceCMYK".equals(colorSpaceName)) {
                log.info("    → Already CMYK, skipping");
                return ConversionResult.skipped("Already CMYK");
            }

            // 扩展支持：ICCBased 可能是 RGB
            // 注意：colorSpaceName 可能带或不带前导斜杠
            if (!"/DeviceRGB".equals(colorSpaceName) && !"DeviceRGB".equals(colorSpaceName) &&
                !"/DeviceGray".equals(colorSpaceName) && !"DeviceGray".equals(colorSpaceName) &&
                !"/ICCBased".equals(colorSpaceName) && !"ICCBased".equals(colorSpaceName)) {
                return ConversionResult.unsupported(
                    "ColorSpace " + colorSpaceName + " not supported in MVP. " +
                    "Supported: /DeviceRGB, /DeviceGray, /ICCBased(RGB)"
                );
            }

            // ICCBased: 需要检查维度来确定是 RGB 还是 CMYK
            if ("/ICCBased".equals(colorSpaceName) || "ICCBased".equals(colorSpaceName)) {
                int components = getICCBasedComponents(colorSpaceObj);
                if (components == 4) {
                    // ICCBased CMYK - 已经是 CMYK
                    log.info("    → ICCBased CMYK detected, skipping");
                    return ConversionResult.skipped("ICCBased CMYK, already CMYK");
                } else if (components != 3 && components != 1) {
                    return ConversionResult.unsupported(
                        "ICCBased with " + components + " components not supported"
                    );
                }
                // components == 3 (RGB) or 1 (Gray) - 继续转换
                log.info("    → ICCBased {} components detected, treating as {}",
                    components, components == 3 ? "RGB" : "Gray");

                // 临时修改 colorSpaceName 用于后续处理（使用不带斜杠的形式）
                colorSpaceName = components == 3 ? "DeviceRGB" : "DeviceGray";
            }

            // 标准化 colorSpaceName（移除前导斜杠以便后续处理）
            if (colorSpaceName.startsWith("/")) {
                colorSpaceName = colorSpaceName.substring(1);
            }

            // 4. 转换 Function
            PdfObject functionObj = shading.get(PdfName.Function);
            if (functionObj == null) {
                return ConversionResult.error("Function missing in Shading");
            }

            FunctionConverter.ConversionResult functionResult = convertShadingFunction(
                functionObj,
                colorSpaceName
            );

            if (!functionResult.isSuccess() && !functionResult.isSkipped()) {
                // Function 转换失败
                String message = "Function conversion failed: " + functionResult.getMessage();
                if (functionResult.isUnsupported()) {
                    return ConversionResult.unsupported(message, functionResult);
                } else {
                    return ConversionResult.error(message, functionResult);
                }
            }

            // 5. 修改 ColorSpace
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

    /**
     * 转换 Shading 的 Function
     *
     * Function 可能是：
     * - 单个 Function 字典
     * - Function 数组（多个 Function）
     *
     * @param functionObj Function 对象
     * @param sourceColorSpaceName 源颜色空间名称
     * @return 转换结果
     */
    private static FunctionConverter.ConversionResult convertShadingFunction(
            PdfObject functionObj,
            String sourceColorSpaceName) {

        log.debug("    Converting Function, type: {}, class: {}",
            functionObj.getType(), functionObj.getClass().getSimpleName());

        // 情况 0: PdfStream (Type 4 PostScript Function)
        // IMPORTANT: PdfStream extends PdfDictionary, but isDictionary() returns FALSE!
        // Must check isStream() first, or check instanceof PdfStream
        if (functionObj.isStream() || functionObj instanceof PdfStream) {
            log.debug("    Function is PdfStream (likely Type 4), converting directly");
            return FunctionConverter.convertFunction((PdfDictionary) functionObj, sourceColorSpaceName);
        }

        // 情况 1: 单个 Function (Dictionary)
        if (functionObj.isDictionary()) {
            log.debug("    Function is Dictionary, converting directly");
            return FunctionConverter.convertFunction((PdfDictionary) functionObj, sourceColorSpaceName);
        }

        // 情况 2: 间接引用
        if (functionObj.isIndirectReference()) {
            log.debug("    Function is IndirectReference, resolving...");
            PdfObject resolved = ((PdfIndirectReference) functionObj).getRefersTo();

            if (resolved == null) {
                log.warn("    Failed to resolve indirect reference");
                return FunctionConverter.ConversionResult.error("Failed to resolve Function indirect reference");
            }

            log.debug("    Resolved to: type={}, class={}",
                resolved.getType(), resolved.getClass().getSimpleName());

            // PdfStream extends PdfDictionary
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

        // 情况 3: Function 数组
        if (functionObj.isArray()) {
            log.debug("    Function is Array, converting array");
            return convertFunctionArray((PdfArray) functionObj, sourceColorSpaceName);
        }

        log.error("    Unknown Function object type: type={}, class={}, isDictionary={}, isArray={}, isIndirectReference={}",
            functionObj.getType(), functionObj.getClass().getSimpleName(),
            functionObj.isDictionary(), functionObj.isArray(), functionObj.isIndirectReference());

        return FunctionConverter.ConversionResult.error("Unknown Function object type: " + functionObj.getClass().getSimpleName());
    }

    /**
     * 转换 Function 数组
     *
     * 某些 Shading（尤其是多颜色 Radial）可能使用 Function 数组
     *
     * @param functionsArray Function 数组
     * @param sourceColorSpaceName 源颜色空间名称
     * @return 转换结果
     */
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

        // 汇总结果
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

    /**
     * 获取 ColorSpace 名称
     *
     * ColorSpace 可能是：
     * - PdfName: /DeviceRGB, /DeviceCMYK, /DeviceGray
     * - PdfArray: [/ICCBased <stream>] 或 [/CalRGB <dict>]
     *
     * @param colorSpaceObj ColorSpace 对象
     * @return ColorSpace 名称字符串
     */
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

    /**
     * 获取 ICCBased ColorSpace 的组件数
     *
     * ICCBased ColorSpace 格式：[/ICCBased stream]
     * stream 中的 /N 键表示组件数：1=Gray, 3=RGB, 4=CMYK
     *
     * @param colorSpaceObj ColorSpace 对象
     * @return 组件数 (1, 3, 4) 或 -1 如果无法确定
     */
    private static int getICCBasedComponents(PdfObject colorSpaceObj) {
        //  ColorSpace 可能是间接引用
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

        // array[0] 是 /ICCBased
        // array[1] 是 ICC Profile stream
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

        // 读取 /N (Number of components)
        PdfNumber n = iccStream.getAsNumber(PdfName.N);
        int components = n != null ? n.intValue() : -1;

        log.debug("ICCBased: {} components detected", components);
        return components;
    }

    /**
     * 转换结果
     */
    public static class ConversionResult {
        public enum Status {
            SUCCESS,      // 转换成功
            SKIPPED,      // 已经是 CMYK，跳过
            UNSUPPORTED,  // 不支持的类型
            ERROR         // 转换失败
        }

        private final Status status;
        private final String message;
        private final int shadingType;           // Shading Type (1-7)
        private final String sourceColorSpace;   // 源 ColorSpace
        private final String targetColorSpace;   // 目标 ColorSpace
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
