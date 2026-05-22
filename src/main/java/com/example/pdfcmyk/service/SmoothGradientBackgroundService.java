package com.example.pdfcmyk.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfArray;
import com.itextpdf.kernel.pdf.PdfDictionary;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfIndirectReference;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfObject;
import com.itextpdf.kernel.pdf.PdfPage;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfResources;
import com.itextpdf.kernel.pdf.PdfStream;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Generates a print-safe raster gradient background and merges it under a foreground PDF.
 */
@Service
public class SmoothGradientBackgroundService {

    private static final Logger log = LoggerFactory.getLogger(SmoothGradientBackgroundService.class);

    private static final int DEFAULT_DPI = 600;
    private static final int MIN_DPI = 72;
    private static final int MAX_DPI = 600;
    private static final double DEFAULT_NOISE_AMOUNT = 0.018;
    private static final double MAX_NOISE_AMOUNT = 0.05;
    private static final int DEFAULT_SEED = 12345;
    private static final long MAX_PIXELS = 50_000_000L;
    private static final double FULL_PAGE_MIN_SCALE = 0.95;
    private static final double FULL_PAGE_SCALE_TOLERANCE = 0.02;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public MergeResult generateAndMerge(byte[] foregroundPdfBytes, String smoothGradientBackgroundJson) {
        long startTime = System.currentTimeMillis();
        GradientConfig config = parseConfig(smoothGradientBackgroundJson);

        PdfDocument document = null;
        BufferedImage image = null;

        try {
            ByteArrayOutputStream mergedOutput = new ByteArrayOutputStream();
            document = new PdfDocument(
                new PdfReader(new ByteArrayInputStream(foregroundPdfBytes)),
                new PdfWriter(mergedOutput));

            int pageCount = document.getNumberOfPages();
            if (pageCount != 1) {
                throw new IllegalArgumentException("Smooth gradient background MVP only supports single-page PDFs");
            }

            PdfPage foregroundPage = document.getPage(1);
            Rectangle pageSize = foregroundPage.getPageSize();
            int pixelWidth = Math.max(1, (int) Math.round(pageSize.getWidth() / 72.0 * config.dpi));
            int pixelHeight = Math.max(1, (int) Math.round(pageSize.getHeight() / 72.0 * config.dpi));
            long totalPixels = (long) pixelWidth * (long) pixelHeight;

            if (totalPixels > MAX_PIXELS) {
                throw new IllegalArgumentException(
                    "Smooth gradient background exceeds max raster size: " + pixelWidth + "x" + pixelHeight);
            }

            log.info("Generating smooth gradient background: {}x{}px, dpi={}, noise={}, stops={}",
                pixelWidth, pixelHeight, config.dpi, config.noiseAmount, config.stops.size());

            image = renderGradientImage(pixelWidth, pixelHeight, config);
            byte[] backgroundPngBytes = encodePng(image);

            ImageData bgImage = ImageDataFactory.create(backgroundPngBytes);
            BackgroundInjectionResult injectionResult =
                injectBackgroundIntoSoftLightForm(foregroundPage, bgImage, document, pageSize);
            if (!injectionResult.injected) {
                addBackgroundToPage(foregroundPage, bgImage, document, pageSize);
                log.info("Smooth gradient background added at page level (no SoftLight Form XObject found)");
                injectionResult = BackgroundInjectionResult.pageFallback();
            } else if (!injectionResult.coversFullPage) {
                addBackgroundToPage(foregroundPage, bgImage, document, pageSize);
                log.info("Smooth gradient background also added at page level because SoftLight Form is not page-sized: {}",
                    injectionResult.targetPath);
                injectionResult = injectionResult.withPageBackground();
            }

            document.close();
            document = null;

            long elapsedMs = System.currentTimeMillis() - startTime;
            log.info("Smooth gradient background merge complete: {} bytes, {}ms", mergedOutput.size(), elapsedMs);

            return new MergeResult(
                mergedOutput.toByteArray(),
                config.dpi,
                config.noiseAmount,
                config.type,
                config.stops.size(),
                pixelWidth,
                pixelHeight,
                elapsedMs,
                injectionResult.mode,
                injectionResult.targetPath
            );
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate smooth gradient background: " + e.getMessage(), e);
        } finally {
            image = null;
            closeQuietly(document);
        }
    }

    private BackgroundInjectionResult injectBackgroundIntoSoftLightForm(PdfPage page,
                                                                        ImageData bgImage,
                                                                        PdfDocument document,
                                                                        Rectangle pageSize) {
        PdfResources pageResources = page.getResources();
        if (pageResources == null || pageResources.getPdfObject() == null) {
            return BackgroundInjectionResult.notInjected();
        }

        List<FormCandidate> candidates = new ArrayList<>();
        collectSoftLightFormCandidates(
            pageResources.getPdfObject(),
            candidates,
            new HashSet<>(),
            0,
            "page");

        if (candidates.isEmpty()) {
            return BackgroundInjectionResult.notInjected();
        }

        candidates.sort(Comparator
            .comparingDouble(FormCandidate::getArea).reversed()
            .thenComparingInt(candidate -> candidate.depth));

        FormCandidate target = candidates.get(0);
        prependBackgroundToForm(target.stream, bgImage, document, pageSize);
        boolean coversFullPage = target.coversPage(pageSize);
        log.info("Smooth gradient background injected into SoftLight Form XObject: path={}, area={}, depth={}, coversFullPage={}",
            target.path, target.getArea(), target.depth, coversFullPage);
        return BackgroundInjectionResult.softLightForm(target.path, coversFullPage);
    }

    private void collectSoftLightFormCandidates(PdfDictionary resources,
                                                List<FormCandidate> candidates,
                                                Set<String> visitedForms,
                                                int depth,
                                                String ownerPath) {
        if (resources == null) {
            return;
        }

        PdfDictionary xobjects = resources.getAsDictionary(PdfName.XObject);
        if (xobjects == null) {
            return;
        }

        for (PdfName xObjectName : xobjects.keySet()) {
            PdfStream xObjectStream = resolveToStream(xobjects.get(xObjectName));
            if (xObjectStream == null || !PdfName.Form.equals(xObjectStream.getAsName(PdfName.Subtype))) {
                continue;
            }

            String formKey = buildObjectKey(xObjectStream);
            if (!visitedForms.add(formKey)) {
                continue;
            }

            String formPath = ownerPath + "/" + xObjectName.getValue();
            PdfDictionary formResources = xObjectStream.getAsDictionary(PdfName.Resources);
            if (usesSoftLightGraphicsState(xObjectStream, formResources)) {
                candidates.add(new FormCandidate(xObjectStream, formPath, depth));
            }

            collectSoftLightFormCandidates(formResources, candidates, visitedForms, depth + 1, formPath);
        }
    }

    private boolean usesSoftLightGraphicsState(PdfStream formStream, PdfDictionary resources) {
        if (resources == null) {
            return false;
        }

        PdfDictionary extGStates = resources.getAsDictionary(PdfName.ExtGState);
        if (extGStates == null || extGStates.isEmpty()) {
            return false;
        }

        byte[] contentBytes = formStream.getBytes();
        String content = new String(contentBytes, StandardCharsets.ISO_8859_1);

        for (PdfName stateName : extGStates.keySet()) {
            PdfDictionary state = resolveToDictionary(extGStates.get(stateName));
            if (state == null || !isSoftLightBlendMode(state.get(PdfName.BM))) {
                continue;
            }

            if (contentUsesGraphicsState(content, stateName)) {
                return true;
            }
        }

        return false;
    }

    private boolean isSoftLightBlendMode(PdfObject blendMode) {
        if (blendMode == null) {
            return false;
        }

        if (blendMode.isName()) {
            return PdfName.SoftLight.equals(blendMode);
        }

        if (blendMode.isArray()) {
            PdfArray blendModes = (PdfArray) blendMode;
            for (PdfObject value : blendModes) {
                if (PdfName.SoftLight.equals(value)) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean contentUsesGraphicsState(String content, PdfName stateName) {
        String escapedName = Pattern.quote(stateName.toString());
        return Pattern.compile(escapedName + "\\s+gs(?![A-Za-z0-9_])").matcher(content).find();
    }

    private void prependBackgroundToForm(PdfStream formStream,
                                         ImageData bgImage,
                                         PdfDocument document,
                                         Rectangle fallbackSize) {
        PdfDictionary resourcesDictionary = formStream.getAsDictionary(PdfName.Resources);
        if (resourcesDictionary == null) {
            resourcesDictionary = new PdfDictionary();
            formStream.put(PdfName.Resources, resourcesDictionary);
        }

        PdfResources resources = new PdfResources(resourcesDictionary);
        Rectangle bbox = getFormBBox(formStream, fallbackSize);

        PdfStream backgroundStream = new PdfStream();
        PdfCanvas backgroundCanvas = new PdfCanvas(backgroundStream, resources, document);
        backgroundCanvas.saveState();
        backgroundCanvas.addImageFittedIntoRectangle(bgImage, bbox, false);
        backgroundCanvas.restoreState();
        backgroundCanvas.release();

        byte[] backgroundBytes = backgroundStream.getBytes();
        byte[] foregroundBytes = formStream.getBytes();
        byte[] separator = "\n".getBytes(StandardCharsets.US_ASCII);
        byte[] mergedBytes = new byte[backgroundBytes.length + separator.length + foregroundBytes.length];
        System.arraycopy(backgroundBytes, 0, mergedBytes, 0, backgroundBytes.length);
        System.arraycopy(separator, 0, mergedBytes, backgroundBytes.length, separator.length);
        System.arraycopy(foregroundBytes, 0, mergedBytes, backgroundBytes.length + separator.length, foregroundBytes.length);

        formStream.setData(mergedBytes);
        formStream.setModified();
        resources.getPdfObject().setModified();
    }

    private Rectangle getFormBBox(PdfStream formStream, Rectangle fallbackSize) {
        PdfArray bbox = formStream.getAsArray(PdfName.BBox);
        if (bbox == null || bbox.size() < 4) {
            return fallbackSize;
        }

        try {
            return bbox.toRectangle();
        } catch (Exception e) {
            log.warn("Invalid Form XObject BBox, falling back to page size: {}", e.getMessage());
            return fallbackSize;
        }
    }

    private void addBackgroundToPage(PdfPage page, ImageData bgImage, PdfDocument document, Rectangle pageSize) {
        PdfCanvas canvas = new PdfCanvas(
            page.newContentStreamBefore(),
            page.getResources(),
            document);
        canvas.saveState();
        canvas.addImageFittedIntoRectangle(bgImage, pageSize, false);
        canvas.restoreState();
        canvas.release();
    }

    private PdfStream resolveToStream(PdfObject obj) {
        if (obj == null) {
            return null;
        }

        if (obj.isStream()) {
            return (PdfStream) obj;
        }

        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isStream()) {
                return (PdfStream) resolved;
            }
        }

        return null;
    }

    private PdfDictionary resolveToDictionary(PdfObject obj) {
        if (obj == null) {
            return null;
        }

        if (obj.isDictionary()) {
            return (PdfDictionary) obj;
        }

        if (obj.isIndirectReference()) {
            PdfObject resolved = ((PdfIndirectReference) obj).getRefersTo();
            if (resolved != null && resolved.isDictionary()) {
                return (PdfDictionary) resolved;
            }
        }

        return null;
    }

    private String buildObjectKey(PdfObject obj) {
        if (obj == null) {
            return "null";
        }

        PdfIndirectReference reference = obj.getIndirectReference();
        if (reference != null) {
            return reference.getObjNumber() + " " + reference.getGenNumber();
        }

        return "direct-" + System.identityHashCode(obj);
    }

    private static class FormCandidate {
        private final PdfStream stream;
        private final String path;
        private final int depth;

        private FormCandidate(PdfStream stream, String path, int depth) {
            this.stream = stream;
            this.path = path;
            this.depth = depth;
        }

        private double getArea() {
            PdfArray bbox = stream.getAsArray(PdfName.BBox);
            if (bbox == null || bbox.size() < 4) {
                return 0;
            }

            try {
                Rectangle rectangle = bbox.toRectangle();
                return Math.max(0, rectangle.getWidth()) * Math.max(0, rectangle.getHeight());
            } catch (Exception ignored) {
                return 0;
            }
        }

        private boolean coversPage(Rectangle pageSize) {
            if (pageSize == null || pageSize.getWidth() <= 0 || pageSize.getHeight() <= 0) {
                return false;
            }

            PdfArray bbox = stream.getAsArray(PdfName.BBox);
            if (bbox == null || bbox.size() < 4) {
                return false;
            }

            try {
                Rectangle rectangle = bbox.toRectangle();
                double widthScale = rectangle.getWidth() / pageSize.getWidth();
                double heightScale = rectangle.getHeight() / pageSize.getHeight();
                double maxScale = Math.max(widthScale, heightScale);

                if (widthScale < FULL_PAGE_MIN_SCALE || heightScale < FULL_PAGE_MIN_SCALE || maxScale <= 0) {
                    return false;
                }

                return Math.abs(widthScale - heightScale) / maxScale <= FULL_PAGE_SCALE_TOLERANCE;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    private static class BackgroundInjectionResult {
        private final boolean injected;
        private final boolean coversFullPage;
        private final String mode;
        private final String targetPath;

        private BackgroundInjectionResult(boolean injected, boolean coversFullPage, String mode, String targetPath) {
            this.injected = injected;
            this.coversFullPage = coversFullPage;
            this.mode = mode;
            this.targetPath = targetPath;
        }

        private static BackgroundInjectionResult softLightForm(String targetPath, boolean coversFullPage) {
            return new BackgroundInjectionResult(true, coversFullPage, "softlight-form", targetPath);
        }

        private static BackgroundInjectionResult pageFallback() {
            return new BackgroundInjectionResult(true, true, "page-fallback", "page");
        }

        private static BackgroundInjectionResult notInjected() {
            return new BackgroundInjectionResult(false, false, "none", "");
        }

        private BackgroundInjectionResult withPageBackground() {
            return new BackgroundInjectionResult(true, coversFullPage, "softlight-form+page", targetPath);
        }
    }

    private GradientConfig parseConfig(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("smoothGradientBackground is required");
        }

        try {
            JsonNode root = objectMapper.readTree(json);
            boolean enabled = !root.has("enabled") || root.get("enabled").asBoolean(true);
            if (!enabled) {
                throw new IllegalArgumentException("smoothGradientBackground.enabled must be true");
            }

            String type = textOrDefault(root.get("type"), "linear");
            if (!"linear".equalsIgnoreCase(type)) {
                throw new IllegalArgumentException("Only linear gradient is supported in MVP");
            }

            List<ColorStop> stops = parseStops(root.get("stops"));
            if (stops.size() < 2) {
                throw new IllegalArgumentException("Gradient stops must contain at least two valid colors");
            }

            JsonNode antiBanding = root.get("antiBanding");
            boolean antiBandingEnabled = antiBanding == null || !antiBanding.has("enabled")
                || antiBanding.get("enabled").asBoolean(true);
            int dpi = antiBanding != null && antiBanding.has("dpi")
                ? antiBanding.get("dpi").asInt(DEFAULT_DPI)
                : DEFAULT_DPI;
            if (dpi < MIN_DPI || dpi > MAX_DPI) {
                throw new IllegalArgumentException("antiBanding.dpi must be between 72 and 600");
            }

            double noiseAmount = antiBandingEnabled ? DEFAULT_NOISE_AMOUNT : 0.0;
            if (antiBandingEnabled && antiBanding != null && antiBanding.has("noiseAmount")) {
                noiseAmount = antiBanding.get("noiseAmount").asDouble(DEFAULT_NOISE_AMOUNT);
            }
            if (noiseAmount < 0 || noiseAmount > MAX_NOISE_AMOUNT) {
                throw new IllegalArgumentException("antiBanding.noiseAmount must be between 0 and 0.05");
            }

            int seed = antiBanding != null && antiBanding.has("seed")
                ? antiBanding.get("seed").asInt(DEFAULT_SEED)
                : DEFAULT_SEED;
            String direction = textOrDefault(root.get("direction"), "");
            Double angle = root.has("angle") && root.get("angle").isNumber()
                ? root.get("angle").asDouble()
                : null;

            return new GradientConfig("linear", direction, angle, dpi, noiseAmount, seed, stops);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid smoothGradientBackground JSON: " + e.getMessage(), e);
        }
    }

    private List<ColorStop> parseStops(JsonNode stopsNode) {
        List<ColorStop> stops = new ArrayList<>();
        if (stopsNode == null || !stopsNode.isArray()) {
            return stops;
        }

        for (JsonNode stopNode : stopsNode) {
            if (stopNode == null || !stopNode.has("color")) {
                continue;
            }
            double opacity = stopNode.has("opacity") ? stopNode.get("opacity").asDouble(1.0) : 1.0;
            if (Math.abs(opacity - 1.0) > 0.0001) {
                throw new IllegalArgumentException("Only opacity=1 gradient stops are supported in MVP");
            }

            int[] rgb = parseHexColor(stopNode.get("color").asText());
            if (rgb == null) {
                continue;
            }
            double offset = stopNode.has("offset") ? stopNode.get("offset").asDouble(0.0) : 0.0;
            stops.add(new ColorStop(clamp01(offset), rgb[0] / 255.0, rgb[1] / 255.0, rgb[2] / 255.0));
        }

        stops.sort(Comparator.comparingDouble(stop -> stop.offset));
        return stops;
    }

    private BufferedImage renderGradientImage(int width, int height, GradientConfig config) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Axis axis = resolveAxis(width, height, config);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double t = resolveT(x, y, width, height, axis, config);
                ColorStopPair pair = findStopPair(config.stops, t);
                double localT = pair.end.offset == pair.start.offset
                    ? 0.0
                    : (t - pair.start.offset) / (pair.end.offset - pair.start.offset);

                double r = interpolate(pair.start.r, pair.end.r, localT);
                double g = interpolate(pair.start.g, pair.end.g, localT);
                double b = interpolate(pair.start.b, pair.end.b, localT);

                if (config.noiseAmount > 0) {
                    r += noise(x, y, 0, config.seed) * config.noiseAmount;
                    g += noise(x, y, 1, config.seed) * config.noiseAmount;
                    b += noise(x, y, 2, config.seed) * config.noiseAmount;
                }

                int rgb = (toByte(r) << 16) | (toByte(g) << 8) | toByte(b);
                image.setRGB(x, y, rgb);
            }
        }

        return image;
    }

    private Axis resolveAxis(int width, int height, GradientConfig config) {
        String direction = config.direction == null ? "" : config.direction.trim().toLowerCase();
        if ("vertical".equals(direction)) {
            return Axis.vertical();
        }
        if ("horizontal".equals(direction)) {
            return Axis.horizontal();
        }
        if ("diagonal".equals(direction) || "diagonal-down".equals(direction)) {
            return Axis.angle(1, 1, width, height);
        }
        if ("diagonal-up".equals(direction)) {
            return Axis.angle(1, -1, width, height);
        }
        if (config.angle != null) {
            double radians = Math.toRadians(config.angle);
            return Axis.angle(Math.cos(radians), Math.sin(radians), width, height);
        }
        return Axis.vertical();
    }

    private double resolveT(int x, int y, int width, int height, Axis axis, GradientConfig config) {
        if (axis.mode == AxisMode.VERTICAL) {
            return height <= 1 ? 0.0 : y / (double) (height - 1);
        }
        if (axis.mode == AxisMode.HORIZONTAL) {
            return width <= 1 ? 0.0 : x / (double) (width - 1);
        }

        double projection = x * axis.dx + y * axis.dy;
        if (Math.abs(axis.maxProjection - axis.minProjection) < 0.000001) {
            return 0.0;
        }
        return clamp01((projection - axis.minProjection) / (axis.maxProjection - axis.minProjection));
    }

    private ColorStopPair findStopPair(List<ColorStop> stops, double t) {
        if (t <= stops.get(0).offset) {
            return new ColorStopPair(stops.get(0), stops.get(0));
        }
        for (int i = 0; i < stops.size() - 1; i++) {
            ColorStop start = stops.get(i);
            ColorStop end = stops.get(i + 1);
            if (t >= start.offset && t <= end.offset) {
                return new ColorStopPair(start, end);
            }
        }
        ColorStop last = stops.get(stops.size() - 1);
        return new ColorStopPair(last, last);
    }

    private byte[] encodePng(BufferedImage image) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output)) {
            throw new IllegalStateException("PNG writer is not available");
        }
        return output.toByteArray();
    }

    private int[] parseHexColor(String color) {
        if (color == null) {
            return null;
        }
        String value = color.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value.length() == 3) {
            value = "" + value.charAt(0) + value.charAt(0)
                + value.charAt(1) + value.charAt(1)
                + value.charAt(2) + value.charAt(2);
        }
        if (value.length() != 6 || !value.matches("[0-9a-fA-F]{6}")) {
            return null;
        }
        return new int[] {
            Integer.parseInt(value.substring(0, 2), 16),
            Integer.parseInt(value.substring(2, 4), 16),
            Integer.parseInt(value.substring(4, 6), 16)
        };
    }

    private double noise(int x, int y, int channel, int seed) {
        int hash = seed;
        hash ^= x * 374761393;
        hash ^= y * 668265263;
        hash ^= channel * 1274126177;
        hash = (hash ^ (hash >>> 13)) * 1274126177;
        hash ^= hash >>> 16;
        double unit = (hash & 0xffffffffL) / 4294967295.0;
        return unit * 2.0 - 1.0;
    }

    private double interpolate(double start, double end, double t) {
        return start + (end - start) * clamp01(t);
    }

    private int toByte(double value) {
        return (int) Math.round(clamp01(value) * 255.0);
    }

    private double clamp01(double value) {
        if (value < 0) {
            return 0;
        }
        if (value > 1) {
            return 1;
        }
        return value;
    }

    private String textOrDefault(JsonNode node, String defaultValue) {
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        String value = node.asText(defaultValue);
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }

    private void closeQuietly(PdfDocument document) {
        if (document == null) {
            return;
        }
        try {
            document.close();
        } catch (Exception ignored) {
            // Best-effort cleanup.
        }
    }

    public static class MergeResult {
        private final byte[] mergedPdfBytes;
        private final int dpi;
        private final double noiseAmount;
        private final String type;
        private final int stopCount;
        private final int pixelWidth;
        private final int pixelHeight;
        private final long processingTimeMs;
        private final String mergeMode;
        private final String mergeTarget;

        public MergeResult(byte[] mergedPdfBytes, int dpi, double noiseAmount, String type, int stopCount,
                           int pixelWidth, int pixelHeight, long processingTimeMs,
                           String mergeMode, String mergeTarget) {
            this.mergedPdfBytes = mergedPdfBytes;
            this.dpi = dpi;
            this.noiseAmount = noiseAmount;
            this.type = type;
            this.stopCount = stopCount;
            this.pixelWidth = pixelWidth;
            this.pixelHeight = pixelHeight;
            this.processingTimeMs = processingTimeMs;
            this.mergeMode = mergeMode;
            this.mergeTarget = mergeTarget;
        }

        public byte[] getMergedPdfBytes() { return mergedPdfBytes; }
        public int getDpi() { return dpi; }
        public double getNoiseAmount() { return noiseAmount; }
        public String getType() { return type; }
        public int getStopCount() { return stopCount; }
        public int getPixelWidth() { return pixelWidth; }
        public int getPixelHeight() { return pixelHeight; }
        public long getProcessingTimeMs() { return processingTimeMs; }
        public String getMergeMode() { return mergeMode; }
        public String getMergeTarget() { return mergeTarget; }
    }

    private static class GradientConfig {
        private final String type;
        private final String direction;
        private final Double angle;
        private final int dpi;
        private final double noiseAmount;
        private final int seed;
        private final List<ColorStop> stops;

        private GradientConfig(String type, String direction, Double angle, int dpi, double noiseAmount,
                               int seed, List<ColorStop> stops) {
            this.type = type;
            this.direction = direction;
            this.angle = angle;
            this.dpi = dpi;
            this.noiseAmount = noiseAmount;
            this.seed = seed;
            this.stops = stops;
        }
    }

    private static class ColorStop {
        private final double offset;
        private final double r;
        private final double g;
        private final double b;

        private ColorStop(double offset, double r, double g, double b) {
            this.offset = offset;
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    private static class ColorStopPair {
        private final ColorStop start;
        private final ColorStop end;

        private ColorStopPair(ColorStop start, ColorStop end) {
            this.start = start;
            this.end = end;
        }
    }

    private enum AxisMode {
        VERTICAL,
        HORIZONTAL,
        ANGLE
    }

    private static class Axis {
        private final AxisMode mode;
        private final double dx;
        private final double dy;
        private final double minProjection;
        private final double maxProjection;

        private Axis(AxisMode mode, double dx, double dy, double minProjection, double maxProjection) {
            this.mode = mode;
            this.dx = dx;
            this.dy = dy;
            this.minProjection = minProjection;
            this.maxProjection = maxProjection;
        }

        private static Axis vertical() {
            return new Axis(AxisMode.VERTICAL, 0, 1, 0, 0);
        }

        private static Axis horizontal() {
            return new Axis(AxisMode.HORIZONTAL, 1, 0, 0, 0);
        }

        private static Axis angle(double dx, double dy, int width, int height) {
            double length = Math.sqrt(dx * dx + dy * dy);
            if (length < 0.000001) {
                return vertical();
            }
            double normalizedDx = dx / length;
            double normalizedDy = dy / length;
            double p1 = 0;
            double p2 = (width - 1) * normalizedDx;
            double p3 = (height - 1) * normalizedDy;
            double p4 = (width - 1) * normalizedDx + (height - 1) * normalizedDy;
            double min = Math.min(Math.min(p1, p2), Math.min(p3, p4));
            double max = Math.max(Math.max(p1, p2), Math.max(p3, p4));
            return new Axis(AxisMode.ANGLE, normalizedDx, normalizedDy, min, max);
        }
    }
}
