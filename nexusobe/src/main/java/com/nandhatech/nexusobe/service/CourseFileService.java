package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.*;
import com.nandhatech.nexusobe.service.AttainmentService.AttainmentReportDto;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;

@Service
public class CourseFileService {

    public static final long MAX_TOTAL_MERGE_BYTES = 40L * 1024L * 1024L; // 40 MB cap

    public static class CourseFileSectionDto {
        public String id;
        public String title;
        public boolean required;
        public boolean complete;
        public String summary;
        public String fixTab;
    }

    public static class CoursePaperSummaryDto {
        public Long id;
        public String paperCode;
        public String title;
        public String examDate;
        public String session;
        public String status;
        public String approvalStatus;
        public String approvalFooter;
        public String htmlContent;
        public boolean hasAnswerKey;
    }

    public static class CourseFileManifestDto {
        public String courseId;
        public String courseName;
        public String collegeName;
        public String semester;
        public int requiredCompleteCount;
        public int requiredTotalCount;
        public List<CourseFileSectionDto> sections = new ArrayList<>();
        public List<CoursePaperSummaryDto> papers = new ArrayList<>();
        public List<SyllabusUnit> units = new ArrayList<>();
        public Map<String, Object> coPoMatrix;
        public AttainmentReportDto attainmentReport;
    }

    private final CourseRepository courseRepository;
    private final CoPoMappingRepository coPoMappingRepository;
    private final ExamRepository examRepository;
    private final AnswerKeyItemRepository answerKeyRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentScoreRepository assessmentScoreRepository;
    private final AttainmentService attainmentService;
    private final CallerIdentityService callerIdentityService;

    @Autowired
    public CourseFileService(CourseRepository courseRepository,
                             CoPoMappingRepository coPoMappingRepository,
                             ExamRepository examRepository,
                             AnswerKeyItemRepository answerKeyRepository,
                             AssessmentRepository assessmentRepository,
                             AssessmentScoreRepository assessmentScoreRepository,
                             AttainmentService attainmentService,
                             CallerIdentityService callerIdentityService) {
        this.courseRepository = courseRepository;
        this.coPoMappingRepository = coPoMappingRepository;
        this.examRepository = examRepository;
        this.answerKeyRepository = answerKeyRepository;
        this.assessmentRepository = assessmentRepository;
        this.assessmentScoreRepository = assessmentScoreRepository;
        this.attainmentService = attainmentService;
        this.callerIdentityService = callerIdentityService;
    }

    @Transactional(readOnly = true)
    public CourseFileManifestDto buildManifest(String courseId,
                                             String semester,
                                             Long callerUserId,
                                             String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        attainmentService.assertCourseAccess(courseId, caller);

        String cleanCourseId = courseId.trim();
        Course course = courseRepository.findById(cleanCourseId).orElseThrow();
        List<SyllabusUnit> units = course.getSyllabusUnits() != null
                ? course.getSyllabusUnits().stream()
                        .sorted(Comparator.comparing(SyllabusUnit::getUnitNumber, Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList()
                : Collections.emptyList();
        boolean allUnitsFilled = units.size() == 5
                && units.stream().allMatch(u -> u.getContent() != null && !u.getContent().isBlank());

        long nonZeroMappings = coPoMappingRepository.countByCourseIdAndLevelGreaterThan(cleanCourseId, 0);

        List<Exam> courseExams = examRepository.findAllByOrderByUpdatedAtDesc().stream()
                .filter(e -> cleanCourseId.equalsIgnoreCase(e.getCourseId())
                        && ("COMPLETED".equalsIgnoreCase(e.getStatus())
                        || e.getApprovalStatus() == ApprovalStatus.APPROVED))
                .toList();

        List<CoursePaperSummaryDto> paperDtos = new ArrayList<>();
        int answerKeyCount = 0;
        for (Exam e : courseExams) {
            CoursePaperSummaryDto pd = new CoursePaperSummaryDto();
            pd.id = e.getId();
            pd.paperCode = e.getPaperCode();
            pd.title = e.getTitle();
            pd.examDate = e.getExamDate() != null ? e.getExamDate().toString() : null;
            pd.session = e.getSession();
            pd.status = e.getStatus();
            pd.approvalStatus = e.getApprovalStatus().name();
            pd.approvalFooter = ApprovalService.formatApprovalFooter(e);
            pd.htmlContent = e.getHtmlContent();
            boolean hasAk = !answerKeyRepository.findByExamIdOrderByIdAsc(e.getId()).isEmpty();
            pd.hasAnswerKey = hasAk;
            if (hasAk) answerKeyCount++;
            paperDtos.add(pd);
        }

        List<Assessment> assessments = (semester != null && !semester.isBlank())
                ? assessmentRepository.findByCourseIdAndSemesterIgnoreCaseOrderByCreatedAtDescIdDesc(cleanCourseId, semester.trim())
                : assessmentRepository.findByCourseIdOrderByCreatedAtDescIdDesc(cleanCourseId);
        boolean hasScores = assessments.stream()
                .anyMatch(a -> assessmentScoreRepository.countByAssessmentId(a.getId()) > 0);

        List<CourseFileSectionDto> sections = new ArrayList<>();
        sections.add(section("COVER_DETAILS", "Cover & Course Details", true,
                course.getCourseName() != null && !course.getCourseName().isBlank(),
                course.getCourseId() + " — " + course.getCourseName(), "courses"));
        sections.add(section("SYLLABUS_COS", "Syllabus & Course Outcomes", true,
                allUnitsFilled,
                allUnitsFilled ? "All 5 syllabus units populated" : "Complete all 5 syllabus units in Curriculum",
                "courses"));
        sections.add(section("CO_PO_MATRIX", "CO-PO Mapping Matrix", true,
                nonZeroMappings > 0,
                nonZeroMappings > 0 ? (nonZeroMappings + " active CO-PO mappings") : "Define CO-PO mapping weights",
                "attainment"));
        sections.add(section("QUESTION_PAPERS", "Question Papers", true,
                !paperDtos.isEmpty(),
                !paperDtos.isEmpty() ? (paperDtos.size() + " completed/approved paper(s)") : "Complete at least one exam paper",
                "generate"));
        sections.add(section("ANSWER_KEYS", "Answer Keys & Marking Schemes (Optional)", false,
                answerKeyCount > 0,
                answerKeyCount > 0 ? (answerKeyCount + " paper answer key(s) ready") : "Optional — generate answer keys in Review Studio",
                "generate"));
        sections.add(section("ATTAINMENT_REPORT", "CO-PO Attainment Report", true,
                hasScores,
                hasScores ? (assessments.size() + " assessment(s) with imported scores") : "Import assessment CSV marks in Attainment",
                "attainment"));

        int reqTotal = 0;
        int reqDone = 0;
        for (CourseFileSectionDto s : sections) {
            if (s.required) {
                reqTotal++;
                if (s.complete) reqDone++;
            }
        }

        CourseFileManifestDto dto = new CourseFileManifestDto();
        dto.courseId = cleanCourseId;
        dto.courseName = course.getCourseName();
        dto.collegeName = course.getCollege() != null ? course.getCollege().getCollegeName() : "";
        dto.semester = semester != null && !semester.isBlank() ? semester.trim() : "Current Academic Session";
        dto.requiredCompleteCount = reqDone;
        dto.requiredTotalCount = reqTotal;
        dto.sections = sections;
        dto.papers = paperDtos;
        dto.units = units;
        dto.coPoMatrix = attainmentService.getCoPoMatrix(cleanCourseId, callerUserId, callerFacultyId);
        dto.attainmentReport = attainmentService.computeReport(cleanCourseId, semester, callerUserId, callerFacultyId);
        return dto;
    }

    public byte[] mergeSectionPdfs(String courseId,
                                   List<MultipartFile> files,
                                   List<String> sectionTitles,
                                   Long callerUserId,
                                   String callerFacultyId) throws IOException {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        attainmentService.assertCourseAccess(courseId, caller);

        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("At least one PDF part is required to merge.");
        }

        long totalBytes = 0L;
        List<byte[]> validatedBytes = new ArrayList<>(files.size());
        List<Integer> startPageIndices = new ArrayList<>(files.size());
        List<String> labels = new ArrayList<>(files.size());

        int cumulativePages = 0;
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            if (f == null || f.isEmpty()) {
                throw new IllegalArgumentException("Uploaded PDF part #" + (i + 1) + " is empty.");
            }
            totalBytes += f.getSize();
            if (totalBytes > MAX_TOTAL_MERGE_BYTES) {
                throw new IllegalArgumentException("Total course file size exceeds 40 MB limit.");
            }
            byte[] bytes = f.getBytes();
            if (!isPdfBytes(bytes)) {
                throw new IllegalArgumentException("File '" + f.getOriginalFilename() + "' is not a valid PDF document.");
            }
            try (PDDocument probeDoc = Loader.loadPDF(bytes)) {
                int count = probeDoc.getNumberOfPages();
                if (count <= 0) {
                    throw new IllegalArgumentException("PDF '" + f.getOriginalFilename() + "' contains 0 pages.");
                }
                startPageIndices.add(cumulativePages);
                cumulativePages += count;
            } catch (IOException ex) {
                throw new IllegalArgumentException("Malformed PDF in part '" + f.getOriginalFilename() + "'.");
            }

            validatedBytes.add(bytes);
            String title = (sectionTitles != null && i < sectionTitles.size()
                    && sectionTitles.get(i) != null && !sectionTitles.get(i).isBlank())
                    ? sectionTitles.get(i).trim()
                    : (f.getOriginalFilename() != null ? f.getOriginalFilename() : ("Section " + (i + 1)));
            labels.add(title);
        }

        PDFMergerUtility merger = new PDFMergerUtility();
        ByteArrayOutputStream mergedRaw = new ByteArrayOutputStream();
        merger.setDestinationStream(mergedRaw);
        for (byte[] part : validatedBytes) {
            merger.addSource(new RandomAccessReadBuffer(part));
        }
        merger.mergeDocuments(null);

        try (PDDocument merged = Loader.loadPDF(mergedRaw.toByteArray());
             ByteArrayOutputStream finalOut = new ByteArrayOutputStream()) {

            // Add top-level PDF bookmarks for each section
            PDDocumentOutline outline = new PDDocumentOutline();
            merged.getDocumentCatalog().setDocumentOutline(outline);
            for (int i = 0; i < labels.size(); i++) {
                int pageIdx = startPageIndices.get(i);
                if (pageIdx < merged.getNumberOfPages()) {
                    PDOutlineItem bookmark = new PDOutlineItem();
                    bookmark.setTitle(labels.get(i));
                    PDPageFitWidthDestination dest = new PDPageFitWidthDestination();
                    dest.setPage(merged.getPage(pageIdx));
                    bookmark.setDestination(dest);
                    outline.addLast(bookmark);
                }
            }
            outline.openNode();

            // Stamp unified "Page X of Y" footer on every page
            int totalPages = merged.getNumberOfPages();
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int p = 0; p < totalPages; p++) {
                PDPage page = merged.getPage(p);
                float width = page.getMediaBox().getWidth();
                String text = courseId.trim().toUpperCase(Locale.ROOT) + " Course File - Page " + (p + 1) + " of " + totalPages;
                float fontSize = 9.0f;
                float textWidth = (font.getStringWidth(text) / 1000.0f) * fontSize;
                try (PDPageContentStream cs = new PDPageContentStream(
                        merged, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.beginText();
                    cs.setFont(font, fontSize);
                    cs.newLineAtOffset(Math.max(36f, (width - textWidth) / 2f), 18f);
                    cs.showText(text);
                    cs.endText();
                }
            }

            merged.save(finalOut);
            return finalOut.toByteArray();
        }
    }

    public static boolean isPdfBytes(byte[] bytes) {
        return bytes != null && bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
    }

    private CourseFileSectionDto section(String id, String title, boolean required, boolean complete, String summary, String fixTab) {
        CourseFileSectionDto s = new CourseFileSectionDto();
        s.id = id;
        s.title = title;
        s.required = required;
        s.complete = complete;
        s.summary = summary;
        s.fixTab = fixTab;
        return s;
    }
}
