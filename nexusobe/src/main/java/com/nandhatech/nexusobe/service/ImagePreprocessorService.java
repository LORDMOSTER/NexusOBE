package com.nandhatech.nexusobe.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
public class ImagePreprocessorService {

    private static final Logger logger = LoggerFactory.getLogger(ImagePreprocessorService.class);

    public static final int RENDER_DPI = 200;
    public static final double BACKGROUND_BLUR_SIGMA = 25.0;
    private static final double DESKEW_MIN_DEG = -3.0;
    private static final double DESKEW_MAX_DEG = 3.0;
    private static final double DESKEW_STEP_DEG = 0.1;

    /**
     * Converts a PDF or image file into raw grayscale page images at the given DPI
     * (used at low DPI e.g. 110 for fast Phase 1 structure detection, or 200 DPI for Phase 2).
     */
    public List<BufferedImage> renderRawPages(File inputFile, int dpi) throws IOException {
        String name = inputFile.getName().toLowerCase();
        List<BufferedImage> rawPages = new ArrayList<>();
        if (name.endsWith(".pdf")) {
            try (PDDocument document = Loader.loadPDF(inputFile)) {
                PDFRenderer renderer = new PDFRenderer(document);
                int pageCount = document.getNumberOfPages();
                for (int p = 0; p < pageCount; p++) {
                    rawPages.add(renderer.renderImageWithDPI(p, dpi, ImageType.GRAY));
                }
            }
        } else {
            BufferedImage singleImage = ImageIO.read(inputFile);
            if (singleImage != null) {
                rawPages.add(toGrayscale(singleImage));
            }
        }
        return rawPages;
    }

    /**
     * Runs Gaussian background normalization + deskewing on a single grayscale page image
     * (safe to invoke concurrently across a bounded thread pool).
     */
    public BufferedImage preprocessSinglePage(BufferedImage rawGrayPage, int pageNumberOneBased) {
        BufferedImage normalized = normalizeBackground(rawGrayPage, BACKGROUND_BLUR_SIGMA);
        double angle = detectSkewAngle(normalized);
        BufferedImage deskewed = Math.abs(angle) >= 0.05 ? rotateGrayscale(normalized, angle) : normalized;
        logger.debug("Page {} deskew angle: {} deg", pageNumberOneBased, String.format("%.1f", angle));
        return deskewed;
    }

    /**
     * Converts a PDF or image file into 200 DPI grayscale images,
     * normalizes background illumination by dividing by a Gaussian-blurred background (sigma = 25),
     * and deskews each page using row-projection profile variance (-3 to +3 deg, 0.1 deg step).
     */
    public List<BufferedImage> processDocument(File inputFile) throws IOException {
        List<BufferedImage> rawPages = renderRawPages(inputFile, RENDER_DPI);
        List<BufferedImage> cleanedPages = new ArrayList<>(rawPages.size());
        for (int i = 0; i < rawPages.size(); i++) {
            cleanedPages.add(preprocessSinglePage(rawPages.get(i), i + 1));
        }
        return cleanedPages;
    }

    /**
     * Converts any BufferedImage to TYPE_BYTE_GRAY.
     */
    public BufferedImage toGrayscale(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_BYTE_GRAY) {
            return src;
        }
        BufferedImage gray = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return gray;
    }

    /**
     * Divides each pixel by a Gaussian-blurred estimate of the page background (sigma = 25).
     * Because sigma=25 is strictly low-frequency, we downsample by 4x, apply a separable 1D Gaussian,
     * and bilinearly upsample back to full resolution for high speed with negligible approximation error.
     */
    public BufferedImage normalizeBackground(BufferedImage grayInput, double sigma) {
        BufferedImage gray = toGrayscale(grayInput);
        int width = gray.getWidth();
        int height = gray.getHeight();

        byte[] srcPixels = new byte[width * height];
        gray.getRaster().getDataElements(0, 0, width, height, srcPixels);

        int scale = 4;
        int sw = Math.max(1, (width + scale - 1) / scale);
        int sh = Math.max(1, (height + scale - 1) / scale);
        float[] small = new float[sw * sh];
        int[] counts = new int[sw * sh];

        for (int y = 0; y < height; y++) {
            int sy = y / scale;
            int rowOff = y * width;
            int sRowOff = sy * sw;
            for (int x = 0; x < width; x++) {
                int sx = x / scale;
                small[sRowOff + sx] += (srcPixels[rowOff + x] & 0xFF);
                counts[sRowOff + sx]++;
            }
        }
        for (int i = 0; i < small.length; i++) {
            if (counts[i] > 0) {
                small[i] /= counts[i];
            }
        }

        double smallSigma = Math.max(1.0, sigma / scale);
        float[] blurredSmall = separableGaussianBlur(small, sw, sh, smallSigma);

        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        byte[] dstPixels = new byte[width * height];

        for (int y = 0; y < height; y++) {
            float fy = (y + 0.5f) / scale - 0.5f;
            int y0 = Math.max(0, Math.min(sh - 1, (int) Math.floor(fy)));
            int y1 = Math.max(0, Math.min(sh - 1, y0 + 1));
            float wy = Math.max(0f, Math.min(1f, fy - y0));

            int rowOff = y * width;
            for (int x = 0; x < width; x++) {
                float fx = (x + 0.5f) / scale - 0.5f;
                int x0 = Math.max(0, Math.min(sw - 1, (int) Math.floor(fx)));
                int x1 = Math.max(0, Math.min(sw - 1, x0 + 1));
                float wx = Math.max(0f, Math.min(1f, fx - x0));

                float top = blurredSmall[y0 * sw + x0] * (1f - wx) + blurredSmall[y0 * sw + x1] * wx;
                float bot = blurredSmall[y1 * sw + x0] * (1f - wx) + blurredSmall[y1 * sw + x1] * wx;
                float bg = top * (1f - wy) + bot * wy;

                float val = (srcPixels[rowOff + x] & 0xFF);
                float normalized = (bg > 1f) ? (val / bg) * 255f : val;
                int outVal = Math.max(0, Math.min(255, Math.round(normalized)));
                dstPixels[rowOff + x] = (byte) outVal;
            }
        }

        WritableRaster dstRaster = output.getRaster();
        dstRaster.setDataElements(0, 0, width, height, dstPixels);
        return output;
    }

    private float[] separableGaussianBlur(float[] src, int w, int h, double sigma) {
        int radius = Math.max(1, (int) Math.ceil(sigma * 3.0));
        int size = radius * 2 + 1;
        float[] kernel = new float[size];
        double sum = 0.0;
        double twoSigmaSq = 2.0 * sigma * sigma;
        for (int i = -radius; i <= radius; i++) {
            double v = Math.exp(-(i * i) / twoSigmaSq);
            kernel[i + radius] = (float) v;
            sum += v;
        }
        for (int i = 0; i < size; i++) {
            kernel[i] /= (float) sum;
        }

        float[] temp = new float[w * h];
        // Horizontal pass
        for (int y = 0; y < h; y++) {
            int rowOff = y * w;
            for (int x = 0; x < w; x++) {
                float acc = 0f;
                for (int k = -radius; k <= radius; k++) {
                    int sx = Math.max(0, Math.min(w - 1, x + k));
                    acc += src[rowOff + sx] * kernel[k + radius];
                }
                temp[rowOff + x] = acc;
            }
        }

        float[] dst = new float[w * h];
        // Vertical pass
        for (int y = 0; y < h; y++) {
            int rowOff = y * w;
            for (int x = 0; x < w; x++) {
                float acc = 0f;
                for (int k = -radius; k <= radius; k++) {
                    int sy = Math.max(0, Math.min(h - 1, y + k));
                    acc += temp[sy * w + x] * kernel[k + radius];
                }
                dst[rowOff + x] = acc;
            }
        }
        return dst;
    }

    /**
     * Searches skew angles from -3.0 to +3.0 degrees in 0.1 degree steps.
     * Picks the angle that maximizes the variance of the horizontal row projection profile
     * (sharpest peaks for text lines, deepest troughs for whitespace gaps).
     */
    public double detectSkewAngle(BufferedImage gray) {
        int origW = gray.getWidth();
        int origH = gray.getHeight();
        int targetW = Math.min(600, origW);
        double ratio = (double) targetW / origW;
        int targetH = Math.max(1, (int) Math.round(origH * ratio));

        BufferedImage small = new BufferedImage(targetW, targetH, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(gray, 0, 0, targetW, targetH, null);
        g.dispose();

        byte[] px = new byte[targetW * targetH];
        small.getRaster().getDataElements(0, 0, targetW, targetH, px);

        // Precompute coordinates of dark ink pixels (< 180)
        int inkCount = 0;
        for (byte b : px) {
            if ((b & 0xFF) < 180) inkCount++;
        }
        if (inkCount < 50) {
            return 0.0;
        }

        // Subsample ink pixels if extremely dense for speed
        int stride = inkCount > 40000 ? (inkCount / 40000) : 1;
        int[] xs = new int[inkCount / stride + 1];
        int[] ys = new int[inkCount / stride + 1];
        int n = 0;
        int seen = 0;
        double cx = targetW / 2.0;
        double cy = targetH / 2.0;
        for (int y = 0; y < targetH; y++) {
            int rowOff = y * targetW;
            for (int x = 0; x < targetW; x++) {
                if ((px[rowOff + x] & 0xFF) < 180) {
                    if (seen % stride == 0 && n < xs.length) {
                        xs[n] = x;
                        ys[n] = y;
                        n++;
                    }
                    seen++;
                }
            }
        }

        double bestAngle = 0.0;
        double bestScore = -1.0;
        double[] rowCounts = new double[targetH];

        for (int step = (int) Math.round(DESKEW_MIN_DEG / DESKEW_STEP_DEG);
             step <= (int) Math.round(DESKEW_MAX_DEG / DESKEW_STEP_DEG);
             step++) {
            double deg = step * DESKEW_STEP_DEG;
            double rad = Math.toRadians(deg);
            double sin = Math.sin(rad);
            double cos = Math.cos(rad);

            java.util.Arrays.fill(rowCounts, 0.0);
            for (int i = 0; i < n; i++) {
                double dx = xs[i] - cx;
                double dy = ys[i] - cy;
                int ry = (int) Math.round(dx * sin + dy * cos + cy);
                if (ry >= 0 && ry < targetH) {
                    rowCounts[ry]++;
                }
            }

            // Variance of row projection profile (higher = straighter horizontal lines)
            double mean = 0.0;
            for (int y = 0; y < targetH; y++) mean += rowCounts[y];
            mean /= targetH;

            double var = 0.0;
            for (int y = 0; y < targetH; y++) {
                double d = rowCounts[y] - mean;
                var += d * d;
            }
            if (var > bestScore) {
                bestScore = var;
                bestAngle = deg;
            }
        }

        return bestAngle;
    }

    /**
     * Rotates a grayscale image around its center by angleDeg degrees with white fill.
     */
    public BufferedImage rotateGrayscale(BufferedImage src, double angleDeg) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = dst.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        AffineTransform at = AffineTransform.getRotateInstance(Math.toRadians(angleDeg), w / 2.0, h / 2.0);
        g.drawImage(src, at, null);
        g.dispose();
        return dst;
    }

    public void savePng(BufferedImage img, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        ImageIO.write(img, "png", target.toFile());
    }

    public BufferedImage loadPng(Path source) throws IOException {
        BufferedImage img = ImageIO.read(source.toFile());
        return img != null ? toGrayscale(img) : null;
    }
}
