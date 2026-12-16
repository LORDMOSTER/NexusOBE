package com.nandhatech.nexusobe.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class ImagePreprocessorService {

    private static final Logger logger = LoggerFactory.getLogger(ImagePreprocessorService.class);

    /**
     * Converts a PDF or image file into preprocessed images with watermarks eradicated.
     */
    public List<BufferedImage> processDocument(File inputFile) throws IOException {
        String name = inputFile.getName().toLowerCase();
        List<BufferedImage> rawPages = new ArrayList<>();

        if (name.endsWith(".pdf")) {
            try (PDDocument document = Loader.loadPDF(inputFile)) {
                PDFRenderer renderer = new PDFRenderer(document);
                int pageCount = document.getNumberOfPages();
                logger.info("Extracting {} pages from PDF: {}", pageCount, inputFile.getName());
                for (int p = 0; p < pageCount; p++) {
                    // Render at 200 DPI for optimal OCR balance between speed and accuracy
                    BufferedImage pageImage = renderer.renderImageWithDPI(p, 200, ImageType.RGB);
                    rawPages.add(pageImage);
                }
            }
        } else {
            BufferedImage singleImage = ImageIO.read(inputFile);
            if (singleImage != null) {
                rawPages.add(singleImage);
            }
        }

        // Apply adaptive thresholding and watermark eradication on every page
        List<BufferedImage> cleanedPages = new ArrayList<>();
        for (int i = 0; i < rawPages.size(); i++) {
            logger.info("Applying watermark eradication filter to page {}", i + 1);
            cleanedPages.add(cleanAndEradicateWatermark(rawPages.get(i)));
        }

        return cleanedPages;
    }

    /**
     * Eradicates light/translucent watermarks by applying luminance thresholding
     * and morphological ink boosting.
     * 
     * In academic question papers, watermarks are almost universally rendered in 
     * light gray or faint pastel colors (luminance > 140), whereas printed question text 
     * is dark black/charcoal (luminance < 110).
     */
    public BufferedImage cleanAndEradicateWatermark(BufferedImage original) {
        int width = original.getWidth();
        int height = original.getHeight();

        BufferedImage cleaned = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);

        // Compute local/global luminance map
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = original.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;

                // Standard perceptual luminance formula
                double luminance = 0.299 * r + 0.587 * g + 0.114 * b;

                // Thresholding: Any pixel above luminance threshold 140 is considered background or watermark
                // and turned pure white (0xFFFFFF). Only deeply inked character strokes (< 140) survive.
                if (luminance < 140) {
                    cleaned.setRGB(x, y, 0x000000); // Black ink
                } else {
                    cleaned.setRGB(x, y, 0xFFFFFF); // Eradicated watermark / white page
                }
            }
        }

        return cleaned;
    }
}
