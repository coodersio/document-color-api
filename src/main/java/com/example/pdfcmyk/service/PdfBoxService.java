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










@Service
public class PdfBoxService {

    private static final Logger log = LoggerFactory.getLogger(PdfBoxService.class);

    
    private static final double EPSILON = 0.01;

    











    public byte[] setPdfBoxes(byte[] pdfBytes, PdfBoxes boxes) {
        log.info("📦 开始设置PDF Boxes (可选功能，错误不中断)");

        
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

            
            pdfDoc.close();

            if (successCount > 0) {
                log.info("✅ PDF Boxes设置完成: 成功{}页, 跳过{}页", successCount, skipCount);
            } else {
                log.warn("⚠️ 所有页面Box设置均失败，返回原始PDF");
                return pdfBytes;
            }

            
            return baos.toByteArray();

        } catch (Exception e) {
            log.error("❌ PDF Boxes处理异常，返回原始PDF: {}", e.getMessage());
            log.debug("PDF Boxes处理异常详情", e);
            return pdfBytes;  
        }
    }

    




    private boolean setPageBoxes(PdfPage page, PdfBoxes boxes, int pageNum) {
        try {
            log.debug("设置第 {} 页的Boxes", pageNum);

            
            Rectangle mediaBox = page.getMediaBox();
            log.debug("  MediaBox: {}", formatRectangle(mediaBox));

            
            Rectangle trimBox = arrayToRectangle(boxes.getTrimBox());
            page.setTrimBox(trimBox);
            log.debug("  TrimBox: {}", formatRectangle(trimBox));

            
            Rectangle bleedBox = arrayToRectangle(boxes.getBleedBox());
            page.setBleedBox(bleedBox);
            log.debug("  BleedBox: {}", formatRectangle(bleedBox));

            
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

    


    private Rectangle arrayToRectangle(double[] box) {
        
        
        return new Rectangle(
            (float) box[0],  
            (float) box[1],  
            (float) box[2],  
            (float) box[3]   
        );
    }

    





    private boolean validatePageBoxHierarchy(Rectangle mediaBox, Rectangle cropBox,
                                             Rectangle bleedBox, Rectangle trimBox,
                                             int pageNum) {
        log.debug("验证第 {} 页的Box层次关系", pageNum);

        
        if (!contains(mediaBox, cropBox)) {
            log.warn("第{}页: MediaBox必须包含CropBox. MediaBox: {}, CropBox: {}",
                pageNum, formatRectangle(mediaBox), formatRectangle(cropBox));
            return false;
        }

        
        if (!contains(cropBox, bleedBox)) {
            log.warn("第{}页: CropBox必须包含BleedBox. CropBox: {}, BleedBox: {}",
                pageNum, formatRectangle(cropBox), formatRectangle(bleedBox));
            return false;
        }

        
        if (!contains(bleedBox, trimBox)) {
            log.warn("第{}页: BleedBox必须包含TrimBox. BleedBox: {}, TrimBox: {}",
                pageNum, formatRectangle(bleedBox), formatRectangle(trimBox));
            return false;
        }

        log.debug("  ✅ 第 {} 页Box层次关系验证通过", pageNum);
        return true;
    }

    


    private boolean contains(Rectangle outer, Rectangle inner) {
        double outerLeft = outer.getLeft();
        double outerBottom = outer.getBottom();
        double outerRight = outer.getRight();
        double outerTop = outer.getTop();

        double innerLeft = inner.getLeft();
        double innerBottom = inner.getBottom();
        double innerRight = inner.getRight();
        double innerTop = inner.getTop();

        
        return (outerLeft <= innerLeft + EPSILON) &&
               (outerBottom <= innerBottom + EPSILON) &&
               (outerRight >= innerRight - EPSILON) &&
               (outerTop >= innerTop - EPSILON);
    }

    


    private String formatRectangle(Rectangle rect) {
        return String.format("[x:%.2f, y:%.2f, w:%.2f, h:%.2f]",
            rect.getX(), rect.getY(), rect.getWidth(), rect.getHeight());
    }
}
