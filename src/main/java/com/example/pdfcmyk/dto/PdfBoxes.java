package com.example.pdfcmyk.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;










public class PdfBoxes {

    



    @NotNull(message = "MediaBox is required")
    @Size(min = 4, max = 4, message = "MediaBox must have exactly 4 values: [x, y, width, height]")
    private double[] mediaBox;

    



    @NotNull(message = "TrimBox is required")
    @Size(min = 4, max = 4, message = "TrimBox must have exactly 4 values: [x, y, width, height]")
    private double[] trimBox;

    



    @NotNull(message = "BleedBox is required")
    @Size(min = 4, max = 4, message = "BleedBox must have exactly 4 values: [x, y, width, height]")
    private double[] bleedBox;

    




    @Size(min = 4, max = 4, message = "CropBox must have exactly 4 values: [x, y, width, height]")
    private double[] cropBox;

    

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

    

    



    public boolean isValid() {
        return validateBox(mediaBox) &&
               validateBox(trimBox) &&
               validateBox(bleedBox) &&
               (cropBox == null || validateBox(cropBox));
    }

    




    private boolean validateBox(double[] box) {
        if (box == null || box.length != 4) {
            return false;
        }
        double width = box[2];
        double height = box[3];
        return width > 0 && height > 0;
    }

    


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
