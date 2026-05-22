package com.example.pdfcmyk.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * PDF Boxes DTO for defining PDF page boundaries
 *
 * All box values are in PDF points (pt), using format: [x, y, width, height]
 * Origin is bottom-left corner with Y-axis pointing up (PDF coordinate system)
 *
 * @author Claude Code
 * @version 2.0
 */
public class PdfBoxes {

    /**
     * MediaBox: The largest box, defines the physical page size
     * Required, must have exactly 4 values: [x, y, width, height]
     */
    @NotNull(message = "MediaBox is required")
    @Size(min = 4, max = 4, message = "MediaBox must have exactly 4 values: [x, y, width, height]")
    private double[] mediaBox;

    /**
     * TrimBox: Final trim size after cutting
     * Required, must have exactly 4 values: [x, y, width, height]
     */
    @NotNull(message = "TrimBox is required")
    @Size(min = 4, max = 4, message = "TrimBox must have exactly 4 values: [x, y, width, height]")
    private double[] trimBox;

    /**
     * BleedBox: Bleed area (typically 3mm beyond trim)
     * Required, must have exactly 4 values: [x, y, width, height]
     */
    @NotNull(message = "BleedBox is required")
    @Size(min = 4, max = 4, message = "BleedBox must have exactly 4 values: [x, y, width, height]")
    private double[] bleedBox;

    /**
     * CropBox: Display area (optional)
     * If not provided, defaults to MediaBox
     * Must have exactly 4 values: [x, y, width, height]
     */
    @Size(min = 4, max = 4, message = "CropBox must have exactly 4 values: [x, y, width, height]")
    private double[] cropBox;

    // Constructors

    public PdfBoxes() {
    }

    public PdfBoxes(double[] mediaBox, double[] trimBox, double[] bleedBox) {
        this.mediaBox = mediaBox;
        this.trimBox = trimBox;
        this.bleedBox = bleedBox;
    }

    public PdfBoxes(double[] mediaBox, double[] trimBox, double[] bleedBox, double[] cropBox) {
        this.mediaBox = mediaBox;
        this.trimBox = trimBox;
        this.bleedBox = bleedBox;
        this.cropBox = cropBox;
    }

    // Getters and Setters

    public double[] getMediaBox() {
        return mediaBox;
    }

    public void setMediaBox(double[] mediaBox) {
        this.mediaBox = mediaBox;
    }

    public double[] getTrimBox() {
        return trimBox;
    }

    public void setTrimBox(double[] trimBox) {
        this.trimBox = trimBox;
    }

    public double[] getBleedBox() {
        return bleedBox;
    }

    public void setBleedBox(double[] bleedBox) {
        this.bleedBox = bleedBox;
    }

    public double[] getCropBox() {
        return cropBox;
    }

    public void setCropBox(double[] cropBox) {
        this.cropBox = cropBox;
    }

    // Helper methods for validation and debugging

    /**
     * Validates that all required boxes are properly defined
     * @return true if valid, false otherwise
     */
    public boolean isValid() {
        return validateBox(mediaBox) &&
               validateBox(trimBox) &&
               validateBox(bleedBox) &&
               (cropBox == null || validateBox(cropBox));
    }

    /**
     * Validates a single box array
     * @param box the box array to validate
     * @return true if valid (4 values, width > 0, height > 0)
     */
    private boolean validateBox(double[] box) {
        if (box == null || box.length != 4) {
            return false;
        }
        double width = box[2];
        double height = box[3];
        return width > 0 && height > 0;
    }

    /**
     * Returns a string representation for debugging
     */
    @Override
    public String toString() {
        return "PdfBoxes{" +
                "mediaBox=" + formatBox(mediaBox) +
                ", trimBox=" + formatBox(trimBox) +
                ", bleedBox=" + formatBox(bleedBox) +
                ", cropBox=" + formatBox(cropBox) +
                '}';
    }

    private String formatBox(double[] box) {
        if (box == null) return "null";
        return String.format("[%.2f, %.2f, %.2f, %.2f]", box[0], box[1], box[2], box[3]);
    }
}
