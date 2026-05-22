package com.example.pdfcmyk.service.shading;

import com.itextpdf.kernel.pdf.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PDF Function 转换器
 *
 * 负责将 PDF Function 对象从 RGB/Gray 转换为 CMYK
 *
 * 支持的 Function 类型：
 * - Type 2: Exponential Interpolation（指数插值）- MVP 重点
 * - Type 3: Stitching（拼接多段函数）- MVP 重点
 *
 * MVP 不支持（未来扩展）：
 * - Type 0: Sampled
 * - Type 4: PostScript Calculator
 */
public class FunctionConverter {

    private static final Logger log = LoggerFactory.getLogger(FunctionConverter.class);
    public static final String EVALUATOR_NONE = "NONE";
    public static final String EVALUATOR_ITEXT_REFLECTION = "ITEXT_REFLECTION";
    public static final String EVALUATOR_GHOSTSCRIPT = "GHOSTSCRIPT";
    public static final String EVALUATOR_SIMPLIFIED = "SIMPLIFIED";
    private static final String TYPE4_SAMPLE_COUNT_PROPERTY = "pdfcmyk.stage0.type4.sample-count";
    private static final String TYPE4_BITS_PER_SAMPLE_PROPERTY = "pdfcmyk.stage0.type4.bits-per-sample";
    private static final int DEFAULT_TYPE4_SAMPLE_COUNT = 1024;
    private static final int DEFAULT_TYPE4_BITS_PER_SAMPLE = 16;

    // 使用 ThreadLocal 传递 ICC Profile 路径（避免修改所有方法签名）
    private static final ThreadLocal<String> iccProfilePathHolder = new ThreadLocal<>();

    /**
     * 设置当前线程的 ICC Profile 路径
     *
     * @param iccProfilePath ICC Profile 文件路径
     */
    public static void setIccProfilePath(String iccProfilePath) {
        iccProfilePathHolder.set(iccProfilePath);
    }

    /**
     * 清除当前线程的 ICC Profile 路径
     */
    public static void clearIccProfilePath() {
        iccProfilePathHolder.remove();
    }

    /**
     * 转换 Function（自动识别类型）
     *
     * @param function PDF Function 字典
     * @param sourceColorSpaceName 源颜色空间名称（/DeviceRGB, /DeviceGray 等）
     * @return 转换结果
     */
    public static ConversionResult convertFunction(PdfDictionary function, String sourceColorSpaceName) {
        if (function == null) {
            return ConversionResult.error("Function is null");
        }

        PdfNumber functionType = function.getAsNumber(PdfName.FunctionType);
        if (functionType == null) {
            return ConversionResult.error("FunctionType missing");
        }

        int type = functionType.intValue();

        try {
            switch (type) {
                case 2:
                    return convertType2Function(function, sourceColorSpaceName);
                case 3:
                    return convertType3Function(function, sourceColorSpaceName);
                case 4:
                    return convertType4Function(function, sourceColorSpaceName);
                case 0:
                    return ConversionResult.unsupported(
                        type,
                        "Function Type 0 (Sampled) not supported for conversion. " +
                        "Function will not be converted (may cause rasterization)."
                    );
                default:
                    return ConversionResult.error(type, "Unknown FunctionType: " + type);
            }
        } catch (Exception e) {
            log.error("Failed to convert Function Type {}: {}", type, e.getMessage(), e);
            return ConversionResult.error(type, "Exception: " + e.getMessage());
        }
    }

    /**
     * 转换 Type 2 Function（Exponential Interpolation）
     *
     * Type 2 Function 定义：
     * f(x) = C0 + x^N × (C1 - C0)
     *
     * 需要转换的字段：
     * - C0: 起始颜色 [r,g,b] → [c,m,y,k]
     * - C1: 结束颜色 [r,g,b] → [c,m,y,k]
     * - Range: [min max] × 3 → [min max] × 4
     *
     * @param function Type 2 Function 字典
     * @param sourceColorSpaceName 源颜色空间名称
     * @return 转换结果
     */
    private static ConversionResult convertType2Function(PdfDictionary function, String sourceColorSpaceName) {
        log.debug("Converting Type 2 Function from {}", sourceColorSpaceName);

        // 检查是否需要转换（支持带/不带斜杠）
        if ("/DeviceCMYK".equals(sourceColorSpaceName) || "DeviceCMYK".equals(sourceColorSpaceName)) {
            return ConversionResult.skipped(2, "Already CMYK");
        }

        // 获取 C0, C1
        PdfArray c0Array = function.getAsArray(PdfName.C0);
        PdfArray c1Array = function.getAsArray(PdfName.C1);

        if (c0Array == null || c1Array == null) {
            return ConversionResult.error(2, "C0 or C1 missing in Type 2 Function");
        }

        float[] c0 = toFloatArray(c0Array);
        float[] c1 = toFloatArray(c1Array);

        // 检查维度
        int dimension = c0.length;
        if (dimension != c1.length) {
            return ConversionResult.error(2, "C0 and C1 dimension mismatch: " + c0.length + " vs " + c1.length);
        }

        // 根据源颜色空间转换（支持带/不带斜杠）
        float[] c0Cmyk;
        float[] c1Cmyk;
        boolean useIccProfile = false;  // 调试标记

        if ("/DeviceRGB".equals(sourceColorSpaceName) || "DeviceRGB".equals(sourceColorSpaceName)) {
            if (dimension != 3) {
                return ConversionResult.error(2, "DeviceRGB requires 3 components, got " + dimension);
            }

            // 🔧 FIX: 使用 ICC Profile 进行精确转换（与 Ghostscript 一致）
            String iccProfilePath = getIccProfilePath();
            useIccProfile = (iccProfilePath != null && !iccProfilePath.isEmpty());

            if (useIccProfile) {
                log.debug("Using ICC Profile for Type 2 gradient conversion: {}", iccProfilePath);
                c0Cmyk = ColorSpaceConverter.rgbToCmykWithICC(c0[0], c0[1], c0[2], iccProfilePath);
                c1Cmyk = ColorSpaceConverter.rgbToCmykWithICC(c1[0], c1[1], c1[2], iccProfilePath);

                // Fallback to simplified formula if ICC conversion fails
                if (c0Cmyk == null) {
                    log.debug("ICC conversion failed for C0, using simplified formula");
                    c0Cmyk = ColorSpaceConverter.rgbToCmyk(c0[0], c0[1], c0[2]);
                }
                if (c1Cmyk == null) {
                    log.debug("ICC conversion failed for C1, using simplified formula");
                    c1Cmyk = ColorSpaceConverter.rgbToCmyk(c1[0], c1[1], c1[2]);
                }
            } else {
                log.debug("No ICC Profile, using simplified formula for Type 2 gradient");
                c0Cmyk = ColorSpaceConverter.rgbToCmyk(c0[0], c0[1], c0[2]);
                c1Cmyk = ColorSpaceConverter.rgbToCmyk(c1[0], c1[1], c1[2]);
            }

        } else if ("/DeviceGray".equals(sourceColorSpaceName) || "DeviceGray".equals(sourceColorSpaceName)) {
            if (dimension != 1) {
                return ConversionResult.error(2, "DeviceGray requires 1 component, got " + dimension);
            }
            c0Cmyk = ColorSpaceConverter.grayToCmyk(c0[0]);
            c1Cmyk = ColorSpaceConverter.grayToCmyk(c1[0]);

        } else {
            return ConversionResult.unsupported(2, "ColorSpace " + sourceColorSpaceName + " not supported in MVP");
        }

        // Conversion details
        log.debug("Type 2 Function color conversion: {}", useIccProfile ? "ICC Profile" : "Simplified formula");

        // 修改 C0, C1
        function.put(PdfName.C0, toArray(c0Cmyk));
        function.put(PdfName.C1, toArray(c1Cmyk));

        // Adjust Range: [min max] × 3 → [min max] × 4
        PdfArray range = function.getAsArray(PdfName.Range);
        if (range != null && range.size() == dimension * 2) {
            PdfArray newRange = new PdfArray();
            for (int i = 0; i < 4; i++) {  // CMYK = 4 components
                newRange.add(new PdfNumber(0));
                newRange.add(new PdfNumber(1));
            }
            function.put(PdfName.Range, newRange);
        }

        return ConversionResult.success(2, "Type 2 Function converted", c0.length, 4);
    }

    /**
     * 转换 Type 3 Function（Stitching）
     *
     * Type 3 Function 用于拼接多个子函数，支持多段渐变
     *
     * 需要递归转换：
     * - Functions: 子函数数组，每个都需要转换
     *
     * @param function Type 3 Function 字典
     * @param sourceColorSpaceName 源颜色空间名称
     * @return 转换结果
     */
    private static ConversionResult convertType3Function(PdfDictionary function, String sourceColorSpaceName) {
        log.debug("Converting Type 3 Stitching Function from {}", sourceColorSpaceName);

        // 检查是否需要转换（支持带/不带斜杠）
        if ("/DeviceCMYK".equals(sourceColorSpaceName) || "DeviceCMYK".equals(sourceColorSpaceName)) {
            return ConversionResult.skipped(3, "Already CMYK");
        }

        // 获取子函数数组
        PdfArray functionsArray = function.getAsArray(PdfName.Functions);
        if (functionsArray == null || functionsArray.size() == 0) {
            return ConversionResult.error(3, "Functions array missing or empty in Type 3 Function");
        }

        int subFunctionCount = functionsArray.size();
        int successCount = 0;
        int skipCount = 0;
        int errorCount = 0;
        int convertedType2Count = 0;
        int convertedType3Count = 0;
        int convertedType4Count = 0;
        int type4EvalByITextCount = 0;
        int type4EvalByGhostscriptCount = 0;
        int type4EvalBySimplifiedCount = 0;
        int type4EvalFailedCount = 0;
        String lastFailureReason = null;

        // 递归转换每个子函数
        for (int i = 0; i < functionsArray.size(); i++) {
            PdfObject obj = functionsArray.get(i);

            PdfDictionary subFunction = null;
            if (obj.isDictionary()) {
                subFunction = (PdfDictionary) obj;
            } else if (obj.isIndirectReference()) {
                PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
                if (resolved != null && resolved.isDictionary()) {
                    subFunction = (PdfDictionary) resolved;
                }
            }

            if (subFunction == null) {
                log.warn("  Sub-function {} is not a dictionary, skipping", i);
                errorCount++;
                continue;
            }

            // 递归转换
            ConversionResult subResult = convertFunction(subFunction, sourceColorSpaceName);

            if (subResult.isSuccess()) {
                successCount++;
                log.debug("  Sub-function {} converted successfully", i);
            } else if (subResult.isSkipped()) {
                skipCount++;
            } else {
                errorCount++;
                log.warn("  Sub-function {} conversion failed: {}", i, subResult.getMessage());
            }

            convertedType2Count += subResult.getConvertedType2Count();
            convertedType3Count += subResult.getConvertedType3Count();
            convertedType4Count += subResult.getConvertedType4Count();
            type4EvalByITextCount += subResult.getType4EvalByITextCount();
            type4EvalByGhostscriptCount += subResult.getType4EvalByGhostscriptCount();
            type4EvalBySimplifiedCount += subResult.getType4EvalBySimplifiedCount();
            type4EvalFailedCount += subResult.getType4EvalFailedCount();
            if (subResult.getFailureReason() != null) {
                lastFailureReason = subResult.getFailureReason();
            }
        }

        // 汇总结果
        String message = String.format(
            "Type 3 Function: %d/%d sub-functions converted (%d skipped, %d errors)",
            successCount, subFunctionCount, skipCount, errorCount
        );

        if (errorCount > 0) {
            return ConversionResult.error(
                3,
                message,
                convertedType2Count,
                convertedType3Count,
                convertedType4Count,
                type4EvalByITextCount,
                type4EvalByGhostscriptCount,
                type4EvalBySimplifiedCount,
                type4EvalFailedCount,
                lastFailureReason
            );
        } else if (successCount > 0) {
            return ConversionResult.success(
                3,
                message,
                -1,
                4,
                EVALUATOR_NONE,
                null,
                null,
                convertedType2Count,
                convertedType3Count + 1,
                convertedType4Count,
                type4EvalByITextCount,
                type4EvalByGhostscriptCount,
                type4EvalBySimplifiedCount,
                type4EvalFailedCount,
                lastFailureReason
            );
        } else {
            return ConversionResult.skipped(3, message);
        }
    }

    /**
     * 转换 Type 4 Function（PostScript Calculator）
     *
     * Type 4 Function 使用 PostScript 代码计算颜色，无法直接修改
     *
     * 策略：采样转换
     * 1. 在 N 个采样点评估 PostScript 函数（使用 iText 的 PdfFunction）
     * 2. 将每个 RGB 采样值转换为 CMYK
     * 3. 将 Function 替换为 Type 0 (Sampled) Function
     * 4. 修改相关参数（Range, BitsPerSample, Size等）
     *
     * 注意：这会将 PostScript 函数"冻结"为查找表，可能略微增加文件大小
     * 但可以保证 Ghostscript 保留为矢量
     *
     * @param function Type 4 Function 字典（也是 PdfStream）
     * @param sourceColorSpaceName 源颜色空间名称
     * @return 转换结果
     */
    private static ConversionResult convertType4Function(PdfDictionary function, String sourceColorSpaceName) {
        log.info("Converting Type 4 (PostScript) Function from {} using sampling strategy", sourceColorSpaceName);

        // 检查是否需要转换（支持带/不带斜杠）
        if ("/DeviceCMYK".equals(sourceColorSpaceName) || "DeviceCMYK".equals(sourceColorSpaceName)) {
            return ConversionResult.skipped(4, "Already CMYK");
        }

        try {
            // 确保这是一个 PdfStream（Type 4 必须是 stream）
            if (!(function instanceof PdfStream)) {
                return ConversionResult.error(4, "Type 4 Function must be a stream");
            }

            PdfStream functionStream = (PdfStream) function;

            // 获取 Range（输出范围）
            PdfArray rangeArray = functionStream.getAsArray(PdfName.Range);
            if (rangeArray == null) {
                return ConversionResult.error(4, "Type 4 Function missing Range");
            }

            int outputDimension = rangeArray.size() / 2;

            // 验证输出维度是否符合源颜色空间
            if ("/DeviceRGB".equals(sourceColorSpaceName) || "DeviceRGB".equals(sourceColorSpaceName)) {
                if (outputDimension != 3) {
                    return ConversionResult.error(
                        4,
                        "DeviceRGB Function should have 3 output components, got " + outputDimension
                    );
                }
            } else if ("/DeviceGray".equals(sourceColorSpaceName) || "DeviceGray".equals(sourceColorSpaceName)) {
                if (outputDimension != 1) {
                    return ConversionResult.error(
                        4,
                        "DeviceGray Function should have 1 output component, got " + outputDimension
                    );
                }
            } else {
                return ConversionResult.unsupported(
                    4,
                    "ColorSpace " + sourceColorSpaceName + " not supported for Type 4 conversion"
                );
            }

            // Step 1: 采样 PostScript Function
            int sampleCount = resolveType4SampleCount();
            int bitsPerSample = resolveType4BitsPerSample();
            log.info("  Type 4 sampled conversion settings: sampleCount={}, bitsPerSample={}",
                sampleCount, bitsPerSample);
            log.debug("  Sampling PostScript function at {} points...", sampleCount);

            SampleResult sampleResult = sampleFunction(functionStream, sampleCount, outputDimension);

            if (!sampleResult.success || sampleResult.samples == null || sampleResult.samples.length != sampleCount) {
                log.error("[STAGE0_TYPE4_EVAL_FAIL] reason={}", sampleResult.failureReason);
                return ConversionResult.error(
                    4,
                    "Failed to sample PostScript function",
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    1,
                    sampleResult.failureReason
                );
            }

            float[][] rgbSamples = sampleResult.samples;
            log.debug("  Successfully sampled {} RGB values", rgbSamples.length);

            // Step 2: 转换所有采样值为 CMYK（使用 ICC Profile 精确转换）
            float[][] cmykSamples = new float[sampleCount][];

            // 尝试使用 ICC Profile 进行精确转换
            String iccProfilePath = getIccProfilePath();
            boolean useIccProfile = (iccProfilePath != null && !iccProfilePath.isEmpty());

            if (useIccProfile) {
                log.info("  Using ICC Profile for color conversion: {}", iccProfilePath);
            } else {
                log.info("  Using simplified formula for color conversion (no ICC Profile)");
            }

            int iccSuccessCount = 0;
            int iccFailCount = 0;

            for (int i = 0; i < sampleCount; i++) {
                float[] cmyk = null;

                if ("/DeviceRGB".equals(sourceColorSpaceName) || "DeviceRGB".equals(sourceColorSpaceName)) {
                    // 优先使用 ICC Profile 转换
                    if (useIccProfile) {
                        cmyk = ColorSpaceConverter.rgbToCmykWithICC(
                            rgbSamples[i][0],
                            rgbSamples[i][1],
                            rgbSamples[i][2],
                            iccProfilePath
                        );

                        if (cmyk != null) {
                            iccSuccessCount++;
                        } else {
                            iccFailCount++;
                        }
                    }

                    // 如果 ICC 转换失败，fallback 到简化公式
                    if (cmyk == null) {
                        cmyk = ColorSpaceConverter.rgbToCmyk(
                            rgbSamples[i][0],
                            rgbSamples[i][1],
                            rgbSamples[i][2]
                        );
                    }

                    cmykSamples[i] = cmyk;

                } else if ("/DeviceGray".equals(sourceColorSpaceName) || "DeviceGray".equals(sourceColorSpaceName)) {
                    cmykSamples[i] = ColorSpaceConverter.grayToCmyk(rgbSamples[i][0]);
                }
            }

            if (useIccProfile) {
                log.info("  ICC Profile conversion: {} succeeded, {} failed (fallback to simple formula)",
                    iccSuccessCount, iccFailCount);
            }

            log.debug("  Converted {} samples to CMYK", cmykSamples.length);

            // Step 3: 将 Function 转换为 Type 0 (Sampled)
            replaceFunctionWithSampled(functionStream, cmykSamples, sampleCount, bitsPerSample);

            log.info("  ✅ Type 4 Function converted to Type 0 (Sampled) with {} samples", sampleCount);
            logType4Success(sampleResult.evaluatorMethod, sampleCount, bitsPerSample);

            return ConversionResult.success(
                4,
                "Type 4 (PostScript) converted to Type 0 (Sampled) with " + sampleCount + " samples",
                outputDimension,
                4,
                sampleResult.evaluatorMethod,
                sampleCount,
                bitsPerSample,
                0,
                0,
                1,
                EVALUATOR_ITEXT_REFLECTION.equals(sampleResult.evaluatorMethod) ? 1 : 0,
                EVALUATOR_GHOSTSCRIPT.equals(sampleResult.evaluatorMethod) ? 1 : 0,
                EVALUATOR_SIMPLIFIED.equals(sampleResult.evaluatorMethod) ? 1 : 0,
                0,
                null
            );

        } catch (Exception e) {
            log.error("Failed to convert Type 4 Function: {}", e.getMessage(), e);
            log.error("[STAGE0_TYPE4_EVAL_FAIL] reason={}", e.getMessage());
            return ConversionResult.error(
                4,
                "Sampling failed: " + e.getMessage(),
                0,
                0,
                0,
                0,
                0,
                0,
                1,
                e.getMessage()
            );
        }
    }

    /**
     * 采样 PostScript Function（多层降级策略）
     *
     * 尝试多种方法评估 PostScript 函数：
     * Level 1: 使用 iText PdfFunction（如果可用）
     * Level 2: 使用外部 Ghostscript 解释器 ✅ 主要方法
     * Level 3: 使用简化的 PostScript 解析器（未来扩展）
     *
     * @param functionStream Type 4 Function stream
     * @param sampleCount 采样点数量
     * @param outputDimension 输出维度（RGB=3, Gray=1）
     * @return 采样结果，包含 evaluator 来源和失败原因
     */
    private static SampleResult sampleFunction(PdfStream functionStream, int sampleCount, int outputDimension) {
        // Level 1: 尝试使用 iText PdfFunction（反射调用）
        float[][] samples = sampleFunctionWithIText(functionStream, sampleCount, outputDimension);
        if (samples != null) {
            log.info("  ✅ Level 1: Successfully sampled using iText PdfFunction");
            return SampleResult.success(samples, EVALUATOR_ITEXT_REFLECTION);
        }

        // Level 2: 使用外部 Ghostscript 解释器（推荐方法）
        log.info("  ⬇️ Level 1 failed, trying Level 2: Ghostscript evaluator...");
        samples = PostScriptEvaluator.evaluateFunction(functionStream, sampleCount, outputDimension);
        if (samples != null) {
            log.info("  ✅ Level 2: Successfully sampled using Ghostscript");
            return SampleResult.success(samples, EVALUATOR_GHOSTSCRIPT);
        }

        // Level 3: 简化的 PostScript 解析器（未来扩展）
        log.warn("  ⬇️ Level 2 failed, trying Level 3: Simplified parser...");
        samples = sampleFunctionWithSimplifiedParser(functionStream, sampleCount, outputDimension);
        if (samples != null) {
            log.info("  ✅ Level 3: Successfully sampled using simplified parser");
            return SampleResult.success(samples, EVALUATOR_SIMPLIFIED);
        }

        // 所有方法都失败
        log.error("  ❌ All PostScript evaluation methods failed");
        return SampleResult.failure("iText reflection failed; Ghostscript evaluator failed; simplified parser not implemented");
    }

    /**
     * Level 1: 使用 iText PdfFunction 评估（反射调用）
     */
    private static float[][] sampleFunctionWithIText(PdfStream functionStream, int sampleCount, int outputDimension) {
        try {
            // 尝试使用反射查找 PdfFunction 类
            Class<?> pdfFunctionClass = null;
            try {
                pdfFunctionClass = Class.forName("com.itextpdf.kernel.pdf.function.PdfFunction");
            } catch (ClassNotFoundException e1) {
                try {
                    pdfFunctionClass = Class.forName("com.itextpdf.kernel.pdf.PdfFunction");
                } catch (ClassNotFoundException e2) {
                    log.debug("  PdfFunction class not found in iText");
                    return null;
                }
            }

            // 调用 makeFunction 静态方法
            java.lang.reflect.Method makeFunction = pdfFunctionClass.getMethod("makeFunction", PdfObject.class);
            Object pdfFunc = makeFunction.invoke(null, functionStream);

            if (pdfFunc == null) {
                log.warn("  makeFunction returned null");
                return null;
            }

            // 调用 calculateDoubleArray 方法
            java.lang.reflect.Method calculate = pdfFunctionClass.getMethod("calculateDoubleArray", double[].class);

            float[][] samples = new float[sampleCount][];

            for (int i = 0; i < sampleCount; i++) {
                double t = (double) i / (sampleCount - 1);
                double[] input = {t};
                double[] output = (double[]) calculate.invoke(pdfFunc, (Object) input);

                if (output == null) {
                    log.warn("  Sample {} returned null", i);
                    return null;
                }

                samples[i] = new float[output.length];
                for (int j = 0; j < output.length; j++) {
                    samples[i][j] = (float) output[j];
                }
            }

            return samples;

        } catch (Exception e) {
            log.debug("  iText evaluation failed: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Level 3: 使用简化的 PostScript 解析器（未来扩展）
     *
     * 识别常见的设计工具 PostScript 模式并直接转换为数学函数
     * 目前返回 null，表示未实现
     */
    private static float[][] sampleFunctionWithSimplifiedParser(
            PdfStream functionStream, int sampleCount, int outputDimension) {
        // TODO: 实现简化的 PostScript 解析器
        // 可以识别常见模式：
        // - 常量颜色: {R G B}
        // - 线性插值: {R0 G0 B0 t mul R1 G1 B1 1 t sub mul add ...}
        // - 二次缓动: {... dup mul ...}
        // - 三次缓动: {... dup dup mul mul ...}

        log.debug("  Simplified parser not implemented yet");
        return null;
    }

    /**
     * 将 Function 替换为 Type 0 (Sampled) Function
     *
     * 修改原 Function 对象的所有相关字段
     *
     * @param functionStream 原 Function stream（Type 4）
     * @param cmykSamples CMYK 采样数据 [sampleCount][4]
     * @param sampleCount 采样点数量
     * @param bitsPerSample 每个分量的采样位数（支持 8/16）
     */
    private static void replaceFunctionWithSampled(PdfStream functionStream,
                                                     float[][] cmykSamples,
                                                     int sampleCount,
                                                     int bitsPerSample) {
        // 1. 修改 FunctionType: 4 → 0
        functionStream.put(PdfName.FunctionType, new PdfNumber(0));

        // 2. 设置 Size（采样数组的大小）
        PdfArray size = new PdfArray();
        size.add(new PdfNumber(sampleCount));
        functionStream.put(PdfName.Size, size);

        // 3. 设置 BitsPerSample（每个采样值的位数）
        functionStream.put(PdfName.BitsPerSample, new PdfNumber(bitsPerSample));

        // 4. 修改 Range: [0 1 0 1 0 1] → [0 1 0 1 0 1 0 1]
        PdfArray newRange = new PdfArray();
        newRange.add(new PdfNumber(0)); newRange.add(new PdfNumber(1));  // C
        newRange.add(new PdfNumber(0)); newRange.add(new PdfNumber(1));  // M
        newRange.add(new PdfNumber(0)); newRange.add(new PdfNumber(1));  // Y
        newRange.add(new PdfNumber(0)); newRange.add(new PdfNumber(1));  // K
        functionStream.put(PdfName.Range, newRange);

        // 5. 设置 Domain（输入范围，通常已经是 [0 1]）
        PdfArray domain = functionStream.getAsArray(PdfName.Domain);
        if (domain == null) {
            domain = new PdfArray();
            domain.add(new PdfNumber(0));
            domain.add(new PdfNumber(1));
            functionStream.put(PdfName.Domain, domain);
        }

        // 6. 编码采样数据为二进制流
        byte[] sampleData = encodeCmykSamples(cmykSamples, bitsPerSample);

        // 7. 替换 stream 内容（移除 PostScript 代码，替换为采样数据）
        functionStream.setData(sampleData);

        // 8. 移除 PostScript 相关的可选参数
        // （Type 0 不使用这些参数）
        // 注意：不移除 /Length，它会自动重新计算

        log.debug("  Function replaced with Type 0 (Sampled)");
        log.debug("    Size: [{}]", sampleCount);
        log.debug("    BitsPerSample: {}", bitsPerSample);
        log.debug("    Range: [0 1 0 1 0 1 0 1] (CMYK)");
        log.debug("    Data size: {} bytes", sampleData.length);
    }

    /**
     * 编码 CMYK 采样数据为二进制流
     *
     * 格式：每个采样点 4 个值（C, M, Y, K），支持 8/16 bit。
     * 对于 16-bit，按 PDF sampled function 约定使用高字节在前（big-endian）。
     *
     * @param cmykSamples CMYK 采样数组 [sampleCount][4]
     * @param bitsPerSample 每个采样值的位数（8 或 16）
     * @return 二进制数据
     */
    private static byte[] encodeCmykSamples(float[][] cmykSamples, int bitsPerSample) {
        if (bitsPerSample != 8 && bitsPerSample != 16) {
            throw new IllegalArgumentException("Unsupported BitsPerSample: " + bitsPerSample);
        }

        int sampleCount = cmykSamples.length;
        int components = 4;  // CMYK
        int bytesPerComponent = bitsPerSample / 8;  // 8 bits = 1 byte
        int maxEncodedValue = (1 << bitsPerSample) - 1;

        byte[] data = new byte[sampleCount * components * bytesPerComponent];

        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            for (int j = 0; j < components; j++) {
                // 将 [0, 1] 的浮点值量化到目标位深。
                int value = Math.round(cmykSamples[i][j] * maxEncodedValue);
                value = Math.max(0, Math.min(maxEncodedValue, value));

                if (bitsPerSample == 8) {
                    data[offset++] = (byte) value;
                } else {
                    data[offset++] = (byte) ((value >>> 8) & 0xFF);
                    data[offset++] = (byte) (value & 0xFF);
                }
            }
        }

        return data;
    }

    private static int resolveType4SampleCount() {
        Integer configuredValue = Integer.getInteger(TYPE4_SAMPLE_COUNT_PROPERTY, DEFAULT_TYPE4_SAMPLE_COUNT);
        if (configuredValue == null || configuredValue < 2) {
            log.warn("Invalid {}={}, falling back to {}",
                TYPE4_SAMPLE_COUNT_PROPERTY, configuredValue, DEFAULT_TYPE4_SAMPLE_COUNT);
            return DEFAULT_TYPE4_SAMPLE_COUNT;
        }
        return configuredValue;
    }

    private static int resolveType4BitsPerSample() {
        Integer configuredValue = Integer.getInteger(TYPE4_BITS_PER_SAMPLE_PROPERTY, DEFAULT_TYPE4_BITS_PER_SAMPLE);
        if (configuredValue == null || (configuredValue != 8 && configuredValue != 16)) {
            log.warn("Invalid {}={}, falling back to {}",
                TYPE4_BITS_PER_SAMPLE_PROPERTY, configuredValue, DEFAULT_TYPE4_BITS_PER_SAMPLE);
            return DEFAULT_TYPE4_BITS_PER_SAMPLE;
        }
        return configuredValue;
    }

    /**
     * PdfArray 转 float[]
     */
    private static float[] toFloatArray(PdfArray array) {
        float[] result = new float[array.size()];
        for (int i = 0; i < array.size(); i++) {
            PdfNumber num = array.getAsNumber(i);
            result[i] = num != null ? num.floatValue() : 0.0f;
        }
        return result;
    }

    /**
     * float[] 转 PdfArray
     */
    private static PdfArray toArray(float[] values) {
        PdfArray array = new PdfArray();
        for (float v : values) {
            array.add(new PdfNumber(v));
        }
        return array;
    }

    /**
     * 获取 ICC Profile 路径
     *
     * 优先使用 ThreadLocal 中设置的路径，否则尝试从标准位置查找 PSOcoated_v3.icc
     *
     * @return ICC Profile 文件路径，找不到时返回 null
     */
    private static String getIccProfilePath() {
        // Try ThreadLocal first (explicitly set ICC profile)
        String threadLocalPath = iccProfilePathHolder.get();
        if (threadLocalPath != null && !threadLocalPath.isEmpty()) {
            java.io.File file = new java.io.File(threadLocalPath);
            if (file.exists() && file.isFile()) {
                log.debug("Using ICC Profile from ThreadLocal: {}", threadLocalPath);
                return threadLocalPath;
            } else {
                log.warn("ICC Profile path from ThreadLocal does not exist: {}", threadLocalPath);
                return null;
            }
        }

        // Fallback: Search standard locations
        // Priority 1: default_cmyk.icc (default generic profile)
        // Priority 2: PSOcoated_v3.icc (professional print profile)
        String[] possiblePaths = {
            "default_cmyk.icc",
            "./default_cmyk.icc",
            "./icc/default_cmyk.icc",
            "../default_cmyk.icc",
            "PSOcoated_v3.icc",
            "./PSOcoated_v3.icc",
            "./icc/PSOcoated_v3.icc",
            "../PSOcoated_v3.icc"
        };

        for (String path : possiblePaths) {
            java.io.File file = new java.io.File(path);
            if (file.exists() && file.isFile()) {
                try {
                    String absolutePath = file.getAbsolutePath();
                    log.debug("Found ICC Profile at: {}", absolutePath);
                    return absolutePath;
                } catch (Exception e) {
                    log.debug("Error getting absolute path for {}: {}", path, e.getMessage());
                }
            }
        }

        log.debug("ICC Profile not found in standard locations, using simplified formula");
        return null;
    }

    /**
     * 转换结果
     */
    public static class ConversionResult {
        public enum Status {
            SUCCESS,    // 转换成功
            SKIPPED,    // 已经是 CMYK，跳过
            UNSUPPORTED,  // 不支持的类型
            ERROR       // 转换失败
        }

        private final Status status;
        private final String message;
        private final int sourceDimension;  // 源颜色空间维度
        private final int targetDimension;  // 目标颜色空间维度
        private final int functionType;
        private final String evaluatorMethod;
        private final Integer sampleCount;
        private final Integer bitsPerSample;
        private final String failureReason;
        private final int convertedType2Count;
        private final int convertedType3Count;
        private final int convertedType4Count;
        private final int type4EvalByITextCount;
        private final int type4EvalByGhostscriptCount;
        private final int type4EvalBySimplifiedCount;
        private final int type4EvalFailedCount;

        private ConversionResult(Status status, String message, int sourceDimension, int targetDimension,
                                 int functionType, String evaluatorMethod, Integer sampleCount,
                                 Integer bitsPerSample, String failureReason,
                                 int convertedType2Count, int convertedType3Count, int convertedType4Count,
                                 int type4EvalByITextCount, int type4EvalByGhostscriptCount,
                                 int type4EvalBySimplifiedCount, int type4EvalFailedCount) {
            this.status = status;
            this.message = message;
            this.sourceDimension = sourceDimension;
            this.targetDimension = targetDimension;
            this.functionType = functionType;
            this.evaluatorMethod = evaluatorMethod;
            this.sampleCount = sampleCount;
            this.bitsPerSample = bitsPerSample;
            this.failureReason = failureReason;
            this.convertedType2Count = convertedType2Count;
            this.convertedType3Count = convertedType3Count;
            this.convertedType4Count = convertedType4Count;
            this.type4EvalByITextCount = type4EvalByITextCount;
            this.type4EvalByGhostscriptCount = type4EvalByGhostscriptCount;
            this.type4EvalBySimplifiedCount = type4EvalBySimplifiedCount;
            this.type4EvalFailedCount = type4EvalFailedCount;
        }

        public static ConversionResult success(String message, int sourceDimension, int targetDimension) {
            return success(-1, message, sourceDimension, targetDimension);
        }

        public static ConversionResult success(int functionType, String message, int sourceDimension, int targetDimension) {
            int convertedType2 = functionType == 2 ? 1 : 0;
            int convertedType3 = functionType == 3 ? 1 : 0;
            int convertedType4 = functionType == 4 ? 1 : 0;
            return success(functionType, message, sourceDimension, targetDimension,
                EVALUATOR_NONE, null, null,
                convertedType2, convertedType3, convertedType4,
                0, 0, 0, 0, null);
        }

        public static ConversionResult success(int functionType, String message, int sourceDimension, int targetDimension,
                                               String evaluatorMethod, Integer sampleCount, Integer bitsPerSample,
                                               int convertedType2Count, int convertedType3Count, int convertedType4Count,
                                               int type4EvalByITextCount, int type4EvalByGhostscriptCount,
                                               int type4EvalBySimplifiedCount, int type4EvalFailedCount,
                                               String failureReason) {
            return new ConversionResult(Status.SUCCESS, message, sourceDimension, targetDimension,
                functionType, evaluatorMethod, sampleCount, bitsPerSample, failureReason,
                convertedType2Count, convertedType3Count, convertedType4Count,
                type4EvalByITextCount, type4EvalByGhostscriptCount, type4EvalBySimplifiedCount, type4EvalFailedCount);
        }

        public static ConversionResult skipped(String message) {
            return skipped(-1, message);
        }

        public static ConversionResult skipped(int functionType, String message) {
            return new ConversionResult(Status.SKIPPED, message, -1, -1,
                functionType, EVALUATOR_NONE, null, null, null,
                0, 0, 0, 0, 0, 0, 0);
        }

        public static ConversionResult unsupported(String message) {
            return unsupported(-1, message);
        }

        public static ConversionResult unsupported(int functionType, String message) {
            return new ConversionResult(Status.UNSUPPORTED, message, -1, -1,
                functionType, EVALUATOR_NONE, null, null, null,
                0, 0, 0, 0, 0, 0, 0);
        }

        public static ConversionResult error(String message) {
            return error(-1, message);
        }

        public static ConversionResult error(int functionType, String message) {
            return new ConversionResult(Status.ERROR, message, -1, -1,
                functionType, EVALUATOR_NONE, null, null, message,
                0, 0, 0, 0, 0, 0, 0);
        }

        public static ConversionResult error(int functionType, String message,
                                             int convertedType2Count, int convertedType3Count, int convertedType4Count,
                                             int type4EvalByITextCount, int type4EvalByGhostscriptCount,
                                             int type4EvalBySimplifiedCount, int type4EvalFailedCount,
                                             String failureReason) {
            return new ConversionResult(Status.ERROR, message, -1, -1,
                functionType, EVALUATOR_NONE, null, null, failureReason,
                convertedType2Count, convertedType3Count, convertedType4Count,
                type4EvalByITextCount, type4EvalByGhostscriptCount, type4EvalBySimplifiedCount, type4EvalFailedCount);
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

        public int getSourceDimension() {
            return sourceDimension;
        }

        public int getTargetDimension() {
            return targetDimension;
        }

        public int getFunctionType() {
            return functionType;
        }

        public String getEvaluatorMethod() {
            return evaluatorMethod;
        }

        public Integer getSampleCount() {
            return sampleCount;
        }

        public Integer getBitsPerSample() {
            return bitsPerSample;
        }

        public String getFailureReason() {
            return failureReason;
        }

        public int getConvertedType2Count() {
            return convertedType2Count;
        }

        public int getConvertedType3Count() {
            return convertedType3Count;
        }

        public int getConvertedType4Count() {
            return convertedType4Count;
        }

        public int getType4EvalByITextCount() {
            return type4EvalByITextCount;
        }

        public int getType4EvalByGhostscriptCount() {
            return type4EvalByGhostscriptCount;
        }

        public int getType4EvalBySimplifiedCount() {
            return type4EvalBySimplifiedCount;
        }

        public int getType4EvalFailedCount() {
            return type4EvalFailedCount;
        }

        @Override
        public String toString() {
            return String.format("%s: %s", status, message);
        }
    }

    private static void logType4Success(String evaluatorMethod, int sampleCount, int bitsPerSample) {
        if (EVALUATOR_ITEXT_REFLECTION.equals(evaluatorMethod)) {
            log.info("[STAGE0_TYPE4_EVAL_ITEXT_OK] sampleCount={}, bitsPerSample={}", sampleCount, bitsPerSample);
        } else if (EVALUATOR_GHOSTSCRIPT.equals(evaluatorMethod)) {
            log.info("[STAGE0_TYPE4_EVAL_GS_OK] sampleCount={}, bitsPerSample={}", sampleCount, bitsPerSample);
        } else if (EVALUATOR_SIMPLIFIED.equals(evaluatorMethod)) {
            log.info("[STAGE0_TYPE4_EVAL_SIMPLIFIED_OK] sampleCount={}, bitsPerSample={}", sampleCount, bitsPerSample);
        }
    }

    private static class SampleResult {
        private final boolean success;
        private final float[][] samples;
        private final String evaluatorMethod;
        private final String failureReason;

        private SampleResult(boolean success, float[][] samples, String evaluatorMethod, String failureReason) {
            this.success = success;
            this.samples = samples;
            this.evaluatorMethod = evaluatorMethod;
            this.failureReason = failureReason;
        }

        private static SampleResult success(float[][] samples, String evaluatorMethod) {
            return new SampleResult(true, samples, evaluatorMethod, null);
        }

        private static SampleResult failure(String failureReason) {
            return new SampleResult(false, null, EVALUATOR_NONE, failureReason);
        }
    }

    // 🔍 调试帮助方法
    private static String formatArray(float[] arr) {
        if (arr == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(String.format("%.4f", arr[i]));
        }
        sb.append("]");
        return sb.toString();
    }
}
