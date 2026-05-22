package com.example.pdfcmyk.service;

import com.example.pdfcmyk.dto.PdfBoxes;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfPage;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * PDF Box设置服务
 *
 * 用于设置PDF的MediaBox, TrimBox, BleedBox, CropBox
 * 所有坐标值均为PDF标准坐标系（原点在左下角，Y轴向上）
 *
 * @author Claude Code
 * @version 2.0
 */
@Service
public class PdfBoxService {

    private static final Logger log = LoggerFactory.getLogger(PdfBoxService.class);

    // 容差值，用于浮点数比较
    private static final double EPSILON = 0.01;

    /**
     * 设置PDF的各种Box
     *
     * 注意：这是可选功能，任何错误都不会抛出异常
     * - 输入验证失败：返回原始PDF
     * - 页面验证失败：跳过该页，继续处理其他页
     * - PDF处理失败：返回原始PDF
     *
     * @param pdfBytes 输入PDF字节数组
     * @param boxes Box定义
     * @return 设置Box后的PDF字节数组，如果失败返回原始PDF
     */
    public byte[] setPdfBoxes(byte[] pdfBytes, PdfBoxes boxes) {
        log.info("📦 开始设置PDF Boxes (可选功能，错误不中断)");

        // 1. 验证输入 - 不抛异常，记录日志并返回原始PDF
        if (pdfBytes == null || pdfBytes.length == 0) {
            log.warn("⚠️ PDF字节数组为空，跳过Box设置");
            return pdfBytes;
        }
        if (boxes == null) {
            log.warn("⚠️ PdfBoxes对象为空，跳过Box设置");
            return pdfBytes;
        }
        if (!boxes.isValid()) {
            log.warn("⚠️ PdfBoxes包含无效数据，跳过Box设置");
            return pdfBytes;
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        try {
            PdfReader reader = new PdfReader(new ByteArrayInputStream(pdfBytes));
            PdfWriter writer = new PdfWriter(baos);
            PdfDocument pdfDoc = new PdfDocument(reader, writer);

            // 2. 为每一页设置Box (每页单独验证,因为 MediaBox 可能不同)
            int totalPages = pdfDoc.getNumberOfPages();
            log.info("PDF总页数: {}", totalPages);

            int successCount = 0;
            int skipCount = 0;

            for (int i = 1; i <= totalPages; i++) {
                PdfPage page = pdfDoc.getPage(i);
                boolean success = setPageBoxes(page, boxes, i);
                if (success) {
                    successCount++;
                } else {
                    skipCount++;
                }
            }

            // ⚠️ 关键: 必须先关闭 PdfDocument,让 iText 完整写入 PDF
            pdfDoc.close();

            if (successCount > 0) {
                log.info("✅ PDF Boxes设置完成: 成功{}页, 跳过{}页", successCount, skipCount);
            } else {
                log.warn("⚠️ 所有页面Box设置均失败，返回原始PDF");
                return pdfBytes;
            }

            // 现在可以安全获取完整的 PDF 字节数组
            return baos.toByteArray();

        } catch (Exception e) {
            log.error("❌ PDF Boxes处理异常，返回原始PDF: {}", e.getMessage());
            log.debug("PDF Boxes处理异常详情", e);
            return pdfBytes;  // 返回原始PDF，不抛异常
        }
    }

    /**
     * 为单个页面设置Box
     *
     * @return true 如果设置成功，false 如果验证失败（页面跳过）
     */
    private boolean setPageBoxes(PdfPage page, PdfBoxes boxes, int pageNum) {
        try {
            log.debug("设置第 {} 页的Boxes", pageNum);

            // ✅ 使用PDF原始的 MediaBox (不使用插件传入的)
            Rectangle mediaBox = page.getMediaBox();
            log.debug("  MediaBox: {}", formatRectangle(mediaBox));

            // TrimBox
            Rectangle trimBox = arrayToRectangle(boxes.getTrimBox());
            page.setTrimBox(trimBox);
            log.debug("  TrimBox: {}", formatRectangle(trimBox));

            // BleedBox
            Rectangle bleedBox = arrayToRectangle(boxes.getBleedBox());
            page.setBleedBox(bleedBox);
            log.debug("  BleedBox: {}", formatRectangle(bleedBox));

            // CropBox (optional, defaults to MediaBox if not provided)
            Rectangle cropBox;
            if (boxes.getCropBox() != null) {
                cropBox = arrayToRectangle(boxes.getCropBox());
                page.setCropBox(cropBox);
                log.debug("  CropBox: {}", formatRectangle(cropBox));
            } else {
                cropBox = mediaBox;
                page.setCropBox(cropBox);
                log.debug("  CropBox: 使用MediaBox (未提供)");
            }

            // 验证当前页的Box层次关系: MediaBox ⊇ CropBox ⊇ BleedBox ⊇ TrimBox
            boolean valid = validatePageBoxHierarchy(mediaBox, cropBox, bleedBox, trimBox, pageNum);
            if (!valid) {
                log.warn("⚠️ 第 {} 页Box验证失败，跳过该页（可能是页面大小不一致）", pageNum);
                return false;
            }

            return true;

        } catch (Exception e) {
            log.warn("⚠️ 第 {} 页Box设置失败: {}，跳过该页", pageNum, e.getMessage());
            return false;
        }
    }

    /**
     * 将数组 [x, y, width, height] 转换为 iText Rectangle
     */
    private Rectangle arrayToRectangle(double[] box) {
        // box format: [x, y, width, height]
        // Rectangle constructor: Rectangle(float x, float y, float width, float height)
        return new Rectangle(
            (float) box[0],  // x
            (float) box[1],  // y
            (float) box[2],  // width
            (float) box[3]   // height
        );
    }

    /**
     * 验证单页的Box层次关系
     * 标准关系: MediaBox ⊇ CropBox ⊇ BleedBox ⊇ TrimBox
     *
     * @return true 如果验证通过，false 如果验证失败
     */
    private boolean validatePageBoxHierarchy(Rectangle mediaBox, Rectangle cropBox,
                                             Rectangle bleedBox, Rectangle trimBox,
                                             int pageNum) {
        log.debug("验证第 {} 页的Box层次关系", pageNum);

        // 验证: MediaBox ⊇ CropBox
        if (!contains(mediaBox, cropBox)) {
            log.warn("第{}页: MediaBox必须包含CropBox. MediaBox: {}, CropBox: {}",
                pageNum, formatRectangle(mediaBox), formatRectangle(cropBox));
            return false;
        }

        // 验证: CropBox ⊇ BleedBox
        if (!contains(cropBox, bleedBox)) {
            log.warn("第{}页: CropBox必须包含BleedBox. CropBox: {}, BleedBox: {}",
                pageNum, formatRectangle(cropBox), formatRectangle(bleedBox));
            return false;
        }

        // 验证: BleedBox ⊇ TrimBox
        if (!contains(bleedBox, trimBox)) {
            log.warn("第{}页: BleedBox必须包含TrimBox. BleedBox: {}, TrimBox: {}",
                pageNum, formatRectangle(bleedBox), formatRectangle(trimBox));
            return false;
        }

        log.debug("  ✅ 第 {} 页Box层次关系验证通过", pageNum);
        return true;
    }

    /**
     * 检查outer是否包含inner（带容差）
     */
    private boolean contains(Rectangle outer, Rectangle inner) {
        double outerLeft = outer.getLeft();
        double outerBottom = outer.getBottom();
        double outerRight = outer.getRight();
        double outerTop = outer.getTop();

        double innerLeft = inner.getLeft();
        double innerBottom = inner.getBottom();
        double innerRight = inner.getRight();
        double innerTop = inner.getTop();

        // 允许容差
        return (outerLeft <= innerLeft + EPSILON) &&
               (outerBottom <= innerBottom + EPSILON) &&
               (outerRight >= innerRight - EPSILON) &&
               (outerTop >= innerTop - EPSILON);
    }

    /**
     * 格式化Rectangle用于日志输出
     */
    private String formatRectangle(Rectangle rect) {
        return String.format("[x:%.2f, y:%.2f, w:%.2f, h:%.2f]",
            rect.getX(), rect.getY(), rect.getWidth(), rect.getHeight());
    }
}
