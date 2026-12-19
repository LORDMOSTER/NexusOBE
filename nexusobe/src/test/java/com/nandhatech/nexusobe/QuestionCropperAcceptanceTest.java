package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.service.ImagePreprocessorService;
import com.nandhatech.nexusobe.service.QuestionCropperService;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropBox;
import com.nandhatech.nexusobe.service.QuestionCropperService.CropResult;
import com.nandhatech.nexusobe.service.QuestionCropperService.CroppedQuestion;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class QuestionCropperAcceptanceTest {

    @Test
    void testCropperOnCs3352Pdf() throws Exception {
        File pdf = new File("../Question Paper/CS3352 - FDS/STUCOR_QP-CS3352-ND2023-AC.pdf");
        assertTrue(pdf.exists(), "Test PDF not found at: " + pdf.getAbsolutePath());

        ImagePreprocessorService preprocessor = new ImagePreprocessorService();
        QuestionCropperService cropper = new QuestionCropperService();

        long t0 = System.currentTimeMillis();
        List<BufferedImage> pages = preprocessor.processDocument(pdf);
        long t1 = System.currentTimeMillis();
        System.out.println("Preprocessed " + pages.size() + " pages in " + (t1 - t0) + " ms");

        assertTrue(pages.size() >= 2, "Expected multi-page PDF");

        Path outDir = Path.of("build/crop-test-output");
        Files.createDirectories(outDir);
        for (int p = 0; p < pages.size(); p++) {
            preprocessor.savePng(pages.get(p), outDir.resolve("page_" + (p + 1) + ".png"));
        }

        CropResult result = cropper.detectAndCrop(pages, "src/main/resources/tessdata");
        long t2 = System.currentTimeMillis();
        System.out.println("Cropped in " + (t2 - t1) + " ms");
        System.out.println("=== HEADER OCR ===\n" + result.headerText);
        System.out.println("=== NEEDS REVIEW: " + result.needsReview + " ===");
        result.reviewReasons.forEach(r -> System.out.println("  REVIEW: " + r));
        System.out.println("=== QUESTIONS (" + result.questions.size() + ") ===");

        for (int i = 0; i < result.questions.size(); i++) {
            CroppedQuestion q = result.questions.get(i);
            StringBuilder boxInfo = new StringBuilder();
            for (int c = 0; c < q.crops.size(); c++) {
                CropBox b = q.crops.get(c);
                BufferedImage sub = cropper.cropImage(pages.get(b.page - 1), b);
                String fname = "q_" + q.questionNumber.replaceAll("[^a-zA-Z0-9]", "_") + "_" + c + ".png";
                preprocessor.savePng(sub, outDir.resolve(fname));
                boxInfo.append(String.format(" [p%d %dx%d+%d+%d -> %s]", b.page, b.w, b.h, b.x, b.y, fname));
            }
            System.out.printf("%2d. Q%-6s Part=%s Marks=%s Review=%s%s%n",
                    i + 1, q.questionNumber, q.part, q.marks, q.needsReview, boxInfo);
        }

        List<CroppedQuestion> partA = result.questions.stream().filter(q -> "A".equals(q.part)).collect(Collectors.toList());
        List<CroppedQuestion> partB = result.questions.stream().filter(q -> "B".equals(q.part)).collect(Collectors.toList());
        List<CroppedQuestion> partC = result.questions.stream().filter(q -> "C".equals(q.part)).collect(Collectors.toList());

        Map<String, CroppedQuestion> byNum = result.questions.stream()
                .collect(Collectors.toMap(q -> q.questionNumber, q -> q, (a, b) -> a));

        assertEquals(10, partA.size(), "Part A should have 10 questions");
        assertEquals(10, partB.size(), "Part B should have 10 sub-questions (11-15 a/b)");
        assertEquals(2, partC.size(), "Part C should have 2 sub-questions (16 a/b)");

        for (int n = 1; n <= 10; n++) {
            assertTrue(byNum.containsKey(String.valueOf(n)), "Missing Part A Q" + n);
        }
        for (int n = 11; n <= 16; n++) {
            assertTrue(byNum.containsKey(n + "(a)"), "Missing Q" + n + "(a)");
            assertTrue(byNum.containsKey(n + "(b)"), "Missing Q" + n + "(b)");
        }

        // Verify marks parsed from PART headings
        assertEquals(2, byNum.get("1").marks, "Part A marks should be 2");
        assertEquals(13, byNum.get("11(a)").marks, "Part B marks should be 13");
        assertEquals(15, byNum.get("16(a)").marks, "Part C marks should be 15");

        // Verify 12(b) crop is tall enough to hold the whole frequency table
        CroppedQuestion q12b = byNum.get("12(b)");
        assertNotNull(q12b);
        assertFalse(q12b.crops.isEmpty());
        assertTrue(q12b.crops.get(0).h >= 180, "12(b) crop should include the full table (height=" + q12b.crops.get(0).h + ")");
    }
}
