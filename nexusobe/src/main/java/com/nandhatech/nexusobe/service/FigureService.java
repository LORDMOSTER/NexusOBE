package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.FigureProperties;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.*;
import com.nandhatech.nexusobe.exception.ApiDomainException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.Figure;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.FigureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import org.xml.sax.InputSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class FigureService {

    private static final Logger logger = LoggerFactory.getLogger(FigureService.class);
    private static final Set<String> VALID_TYPES = Set.of(
            "CIRCUIT", "GRAPH_PLOT", "FLOWCHART", "UML", "NETWORK",
            "DATA_STRUCTURE", "ENGINEERING_DRAWING", "OTHER"
    );

    private static final Pattern SVG_DANGEROUS_BLOCKS = Pattern.compile(
            "(?is)<\\s*(script|foreignObject|iframe|object|embed)\\b[^>]*>.*?</\\s*\\1\\s*>|<\\s*(script|foreignObject|iframe|object|embed)\\b[^>]*/>"
    );
    private static final Pattern SVG_EVENT_ATTRS = Pattern.compile("(?is)\\s+on[a-z]+\\s*=\\s*([\"']).*?\\1");
    private static final Pattern SVG_JS_URI = Pattern.compile("(?is)javascript\\s*:");

    public static class ImageResource {
        public byte[] bytes;
        public String mimeType;
        public String fileName;
    }

    private final FigureRepository figureRepository;
    private final CourseRepository courseRepository;
    private final CallerIdentityService callerIdentityService;
    private final FigureProperties figureProperties;
    private final ExamSlotGeneratorService slotGeneratorService;
    private final ExamSlotValidatorService validatorService;
    private final ExamTemplateBuilder templateBuilder;
    private final ActivityLogger activityLogger;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private NemotronService nemotronService;

    @Autowired
    public FigureService(FigureRepository figureRepository,
                         CourseRepository courseRepository,
                         CallerIdentityService callerIdentityService,
                         FigureProperties figureProperties,
                         ExamSlotGeneratorService slotGeneratorService,
                         ExamSlotValidatorService validatorService,
                         ExamTemplateBuilder templateBuilder,
                         @Autowired(required = false) ActivityLogger activityLogger) {
        this.figureRepository = figureRepository;
        this.courseRepository = courseRepository;
        this.callerIdentityService = callerIdentityService;
        this.figureProperties = figureProperties;
        this.slotGeneratorService = slotGeneratorService;
        this.validatorService = validatorService;
        this.templateBuilder = templateBuilder;
        this.activityLogger = activityLogger;
    }

    @Transactional(readOnly = true)
    public CourseFigureListResponse listCourseFigures(String courseId,
                                                      Integer filterUnit,
                                                      String filterType,
                                                      String filterStatus,
                                                      String matchCo,
                                                      String matchKLevel,
                                                      Long callerUserId,
                                                      String callerFacultyId) {
        Course course = resolveAuthorizedCourse(courseId, callerUserId, callerFacultyId);
        List<Figure> raw = figureRepository.findByCourseIdAndStatusNotOrderByUpdatedAtDesc(course.getCourseId(), "RETIRED");

        CourseFigureListResponse resp = new CourseFigureListResponse();
        resp.courseId = course.getCourseId();
        resp.figurePolicy = course.getFigurePolicy();
        resp.courseCap = course.getFigureMaxPerPaper() != null
                ? course.getFigureMaxPerPaper()
                : figureProperties.getCourseCapDefault();

        String normType = filterType != null && !filterType.isBlank() && !"ALL".equalsIgnoreCase(filterType)
                ? filterType.trim().toUpperCase(Locale.ROOT)
                : null;
        String normStatus = filterStatus != null && !filterStatus.isBlank() && !"ALL".equalsIgnoreCase(filterStatus)
                ? filterStatus.trim().toUpperCase(Locale.ROOT)
                : null;

        List<FigureSummaryDto> items = new ArrayList<>();
        for (Figure fig : raw) {
            if (filterUnit != null && filterUnit > 0 && !Objects.equals(fig.getUnit(), filterUnit)) continue;
            if (normType != null && !normType.equalsIgnoreCase(fig.getFigureType())) continue;
            if (normStatus != null && !normStatus.equalsIgnoreCase(fig.getStatus())) continue;

            FigureSummaryDto dto = toDto(fig, false);
            applyMatchScoring(dto, filterUnit, matchCo, matchKLevel);
            items.add(dto);
        }

        items.sort((a, b) -> {
            int cmpScore = Integer.compare(b.matchScore, a.matchScore);
            if (cmpScore != 0) return cmpScore;
            int cmpReady = Boolean.compare("READY".equals(b.status), "READY".equals(a.status));
            if (cmpReady != 0) return cmpReady;
            return String.valueOf(b.updatedAt).compareTo(String.valueOf(a.updatedAt));
        });

        resp.items = items;
        return resp;
    }

    @Transactional(readOnly = true)
    public FigureSummaryDto getFigure(Long id, Long callerUserId, String callerFacultyId) {
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        resolveAuthorizedCourse(fig.getCourseId(), callerUserId, callerFacultyId);
        return toDto(fig, true);
    }

    @Transactional(readOnly = true)
    public ImageResource loadImageBytes(Long id) {
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        if ("RETIRED".equalsIgnoreCase(fig.getStatus())) {
            throw new ResourceNotFoundException("Figure #" + id + " has been retired.");
        }
        Path root = getStorageRoot();
        Path resolved = Paths.get(fig.getFileRef()).toAbsolutePath().normalize();
        if (!resolved.startsWith(root) || !Files.isRegularFile(resolved)) {
            throw new ResourceNotFoundException("Figure image file is unavailable on disk.");
        }
        try {
            ImageResource res = new ImageResource();
            res.bytes = Files.readAllBytes(resolved);
            res.mimeType = fig.getMimeType() != null ? fig.getMimeType() : "image/png";
            res.fileName = resolved.getFileName().toString();
            return res;
        } catch (IOException ex) {
            throw new ApiDomainException(500, "IO_ERROR", "Could not read stored figure image.");
        }
    }

    @Transactional
    public FigureSummaryDto uploadFigure(MultipartFile file,
                                         String courseId,
                                         String title,
                                         String caption,
                                         String figureType,
                                         Integer unit,
                                         List<String> coCodes,
                                         List<String> kLevels,
                                         Long callerUserId,
                                         String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Course course = resolveAuthorizedCourse(courseId, callerUserId, callerFacultyId);
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Figure title is required.");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an image file (PNG, JPEG, WebP, or SVG).");
        }

        byte[] rawBytes;
        try {
            rawBytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not read uploaded file.");
        }

        return storeFigureAsset(
                course.getCourseId(),
                title.trim(),
                caption != null ? caption.trim() : "",
                normalizeType(figureType),
                "UPLOADED",
                rawBytes,
                null,
                unit,
                coCodes,
                null,
                kLevels,
                null,
                null,
                false,
                caller
        );
    }

    @Transactional
    public FigureSummaryDto createDrawioFigure(CreateDrawioFigureRequest req,
                                               Long callerUserId,
                                               String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Course course = resolveAuthorizedCourse(req.courseId, callerUserId, callerFacultyId);

        byte[] pngBytes = decodePngBase64(req.pngBase64);
        boolean confirmFacts = Boolean.TRUE.equals(req.factsConfirmed);
        return storeFigureAsset(
                course.getCourseId(),
                req.title.trim(),
                req.caption != null ? req.caption.trim() : "",
                normalizeType(req.figureType),
                "DRAWIO",
                pngBytes,
                req.drawioXml,
                req.unit,
                req.coCodes,
                req.poCodes,
                req.kLevels,
                req.suggestedAsks,
                req.facts,
                confirmFacts,
                caller
        );
    }

    @Transactional
    public FigureSummaryDto updateDrawioFigure(Long id,
                                               UpdateDrawioFigureRequest req,
                                               Long callerUserId,
                                               String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        resolveAuthorizedCourse(fig.getCourseId(), callerUserId, callerFacultyId);

        byte[] pngBytes = decodePngBase64(req.pngBase64);
        ValidatedImage vi = validateAndNormalizeImage(pngBytes);
        Path target = writeToDisk(fig.getCourseId(), vi.bytes, vi.extension);

        fig.setTitle(req.title.trim());
        if (req.caption != null) fig.setCaption(req.caption.trim());
        if (req.figureType != null && !req.figureType.isBlank()) {
            fig.setFigureType(normalizeType(req.figureType));
        }
        fig.setSourceType("DRAWIO");
        fig.setFileRef(target.toAbsolutePath().toString());
        fig.setMimeType(vi.mimeType);
        fig.setWidthPx(vi.width);
        fig.setHeightPx(vi.height);
        fig.setSizeBytes((long) vi.bytes.length);
        fig.setSha256(vi.sha256);
        fig.setDrawioXml(req.drawioXml);

        if (fig.isGenerated()) {
            fig.setEditedAfterGeneration(true);
            fig.setFactsConfirmed(false);
            fig.setFactsSource("HUMAN");
            fig.setVerifiedByFaculty(false);
            fig.setStatus("DRAFT");
            FigureFactsDto reparsed = extractSuggestedFactsFromDrawioXml(req.drawioXml, readFacts(fig.getFactsJson()), fig.getTitle());
            fig.setFactsJson(writeJson(reparsed));
        }

        Figure saved = figureRepository.save(fig);
        logger.info("Updated draw.io figure id={} course={} bytes={} editedGen={}",
                saved.getId(), saved.getCourseId(), saved.getSizeBytes(), saved.isEditedAfterGeneration());
        logActivity(caller, ActivityAction.FIGURE_UPDATED, saved, "Updated draw.io diagram " + saved.getTitle());
        return toDto(saved, true);
    }

    @Transactional
    public FigureSummaryDto verifyGeneratedFigure(Long id,
                                                  boolean verified,
                                                  Long callerUserId,
                                                  String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        resolveAuthorizedCourse(fig.getCourseId(), callerUserId, callerFacultyId);
        fig.setVerifiedByFaculty(verified);
        Figure saved = figureRepository.save(fig);
        logActivity(caller, ActivityAction.FIGURE_UPDATED, saved,
                (verified ? "Verified generated diagram " : "Cleared verification on diagram ") + saved.getTitle());
        return toDto(saved, false);
    }

    private FigureFactsDto extractSuggestedFactsFromDrawioXml(String xml, FigureFactsDto existing, String title) {
        FigureFactsDto out = new FigureFactsDto();
        out.structure = (existing != null && existing.structure != null && !existing.structure.isBlank())
                ? existing.structure
                : ("Manually updated diagram: " + (title != null ? title : ""));
        out.values = existing != null && existing.values != null ? new ArrayList<>(existing.values) : new ArrayList<>();
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        if (xml != null && !xml.isBlank()) {
            try {
                DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
                dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
                dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                dbf.setXIncludeAware(false);
                dbf.setExpandEntityReferences(false);
                var doc = dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
                var cells = doc.getElementsByTagName("mxCell");
                for (int i = 0; i < cells.getLength(); i++) {
                    var node = cells.item(i);
                    if (node.getAttributes() == null) continue;
                    var valAttr = node.getAttributes().getNamedItem("value");
                    if (valAttr != null && valAttr.getNodeValue() != null) {
                        String cleaned = valAttr.getNodeValue().replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
                        if (!cleaned.isBlank() && cleaned.length() <= 80) {
                            labels.add(cleaned);
                        }
                    }
                }
            } catch (Exception ex) {
                logger.warn("Could not reparse draw.io XML labels on edit: {}", ex.getMessage());
            }
        }
        if (labels.isEmpty() && existing != null && existing.labels != null) {
            labels.addAll(existing.labels);
        }
        out.labels = new ArrayList<>(labels);
        return out;
    }

    @Transactional
    public FigureSummaryDto updateFacts(Long id,
                                        UpdateFigureFactsRequest req,
                                        Long callerUserId,
                                        String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        resolveAuthorizedCourse(fig.getCourseId(), callerUserId, callerFacultyId);

        if (req.title != null && !req.title.isBlank()) fig.setTitle(req.title.trim());
        if (req.caption != null) fig.setCaption(req.caption.trim());
        if (req.figureType != null && !req.figureType.isBlank()) fig.setFigureType(normalizeType(req.figureType));
        if (req.unit != null) fig.setUnit(req.unit);
        if (req.coCodes != null) fig.setCoCodesJson(writeJson(cleanList(req.coCodes)));
        if (req.poCodes != null) fig.setPoCodesJson(writeJson(cleanList(req.poCodes)));
        if (req.kLevels != null) fig.setkLevelsJson(writeJson(cleanList(req.kLevels)));
        if (req.suggestedAsks != null) fig.setSuggestedAsksJson(writeJson(cleanList(req.suggestedAsks)));
        if (req.facts != null) fig.setFactsJson(writeJson(req.facts));

        if (req.factsConfirmed != null) {
            fig.setFactsConfirmed(req.factsConfirmed);
        }

        List<String> cos = readStringList(fig.getCoCodesJson());
        List<String> ks = readStringList(fig.getkLevelsJson());
        boolean ready = fig.isFactsConfirmed() && fig.getUnit() != null && !cos.isEmpty() && !ks.isEmpty();
        if (!"RETIRED".equalsIgnoreCase(fig.getStatus())) {
            fig.setStatus(ready ? "READY" : "DRAFT");
        }

        Figure saved = figureRepository.save(fig);
        logger.info("Updated facts on figure id={} confirmed={} status={}", saved.getId(), saved.isFactsConfirmed(), saved.getStatus());
        if (saved.isFactsConfirmed()) {
            logActivity(caller, ActivityAction.FIGURE_FACTS_CONFIRMED, saved,
                    "Confirmed figure facts for " + saved.getTitle());
        }
        return toDto(saved, true);
    }

    @Transactional
    public void retireFigure(Long id, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        resolveAuthorizedCourse(fig.getCourseId(), callerUserId, callerFacultyId);

        boolean isCreator = fig.getCreatedBy() != null && caller.getFacultyId() != null
                && fig.getCreatedBy().equalsIgnoreCase(caller.getFacultyId());
        if (!callerIdentityService.isAdminOrHod(caller) && !isCreator) {
            throw new ForbiddenException("Only the figure creator, department HOD, or Admin can retire this figure.");
        }
        fig.setStatus("RETIRED");
        fig.setUsableManually(false);
        figureRepository.save(fig);
        logger.info("Retired figure id={} course={}", fig.getId(), fig.getCourseId());
        logActivity(caller, ActivityAction.FIGURE_RETIRED, fig, "Retired figure " + fig.getTitle());
    }

    /**
     * Generates a single question proposal strictly from CONFIRMED figure facts (text-only Ollama).
     * Never sends raw image bytes or unconfirmed diagrams to the AI.
     */
    public Map<String, Object> generateQuestionFromFigure(Long id,
                                                          GenerateFromFigureRequest req,
                                                          Long callerUserId,
                                                          String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + id));
        Course course = resolveAuthorizedCourse(
                req.courseId != null && !req.courseId.isBlank() ? req.courseId : fig.getCourseId(),
                callerUserId,
                callerFacultyId
        );

        if (!fig.isFactsConfirmed()) {
            throw new ApiDomainException(400, "FACTS_NOT_CONFIRMED",
                    "Facts not confirmed - confirm labels and values before generating a question for this figure.",
                    Map.of("figureId", fig.getId()));
        }

        FigureFactsDto facts = readFacts(fig.getFactsJson());
        String factsSummary = buildFactsPromptSummary(fig, facts);
        if (factsSummary.isBlank()) {
            throw new ApiDomainException(400, "FACTS_EMPTY",
                    "Add at least a structure description, label, or value before generating from this figure.",
                    Map.of("figureId", fig.getId()));
        }

        List<String> cos = readStringList(fig.getCoCodesJson());
        List<String> ks = readStringList(fig.getkLevelsJson());
        String part = (req.part != null && !req.part.isBlank())
                ? req.part.trim().toUpperCase(Locale.ROOT)
                : (req.slotId.toUpperCase(Locale.ROOT).startsWith("A") ? "A"
                : (req.slotId.toUpperCase(Locale.ROOT).startsWith("C") ? "C" : "B"));

        int marks = req.marks != null && req.marks > 0 ? req.marks : ("A".equals(part) ? 2 : ("C".equals(part) ? 15 : 13));
        String co = (req.co != null && !req.co.isBlank()) ? req.co.trim().toUpperCase(Locale.ROOT)
                : (!cos.isEmpty() ? cos.get(0) : "CO1");
        String bloom = (req.bloomLevel != null && !req.bloomLevel.isBlank()) ? req.bloomLevel.trim().toUpperCase(Locale.ROOT)
                : (!ks.isEmpty() ? ks.get(0) : ("A".equals(part) ? "K2" : "K3"));

        PlannedSlot slot = new PlannedSlot();
        slot.id = req.slotId;
        slot.part = part;
        slot.qNo = req.slotId;
        slot.marks = marks;
        slot.unit = fig.getUnit() != null ? fig.getUnit() : 1;
        slot.co = co;
        slot.bloomLevel = bloom;
        slot.unitTitle = course.getCourseName();
        slot.topic = fig.getTitle();
        slot.allowedKLevels = ks.isEmpty() ? List.of(bloom) : ks;

        String askPart = (req.ask != null && !req.ask.isBlank()) ? ("Ask focus: " + req.ask.trim() + ". ") : "";
        String extraPart = (req.additionalInstruction != null && !req.additionalInstruction.isBlank())
                ? ("Faculty note: " + req.additionalInstruction.trim() + ". ")
                : "";
        String instruction = askPart + extraPart
                + "Write a concise " + marks + "-mark " + bloom + " university exam question referencing the accompanying diagram ("
                + fig.getTitle() + "). Use ONLY these verified diagram facts without inventing unlisted numbers: "
                + factsSummary;

        GeneratedSlotResult res = slotGeneratorService.generateSingleSlotWithRetries(
                course.getCourseName(),
                slot,
                Collections.emptyList(),
                Collections.emptyList(),
                null,
                instruction,
                null,
                null,
                Collections.emptyList()
        );

        SlotContent content = res.content != null ? res.content : new SlotContent();
        SlotFigureRef figRef = new SlotFigureRef();
        figRef.figureId = fig.getId();
        figRef.caption = (fig.getCaption() != null && !fig.getCaption().isBlank())
                ? fig.getCaption().trim()
                : (fig.isGenerated() ? "" : fig.getTitle());
        figRef.widthSize = "M";
        figRef.widthPercent = 65;
        figRef.alignment = "center";
        figRef.generated = fig.isGenerated();
        figRef.verifiedByFaculty = fig.isVerifiedByFaculty();
        content.figure = figRef;

        String renderedHtml = templateBuilder.renderSlotQuestionHtml(content, req.slotId, "EN");
        logActivity(caller, ActivityAction.FIGURE_QUESTION_GENERATED, fig,
                "Generated question proposal for " + req.slotId + " from figure " + fig.getTitle());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("slotId", req.slotId);
        out.put("figureId", fig.getId());
        out.put("status", res.finalValid ? "VALID" : "RULE_WARNING");
        out.put("valid", res.finalValid);
        out.put("proposal", content);
        out.put("renderedHtml", renderedHtml);
        out.put("modelUsed", res.modelUsed);
        out.put("violations", res.reviewReason != null ? List.of(res.reviewReason) : Collections.emptyList());
        return out;
    }

    /**
     * Finds up to {@code limit} matching usable figures for a specific exam slot
     * based on unit, CO, K level, and topic keyword alignment.
     */
    @Transactional(readOnly = true)
    public List<FigureSummaryDto> findCandidateFiguresForSlot(String courseId,
                                                              PlannedSlot slot,
                                                              boolean requireConfirmedFacts,
                                                              int limit) {
        if (courseId == null || courseId.isBlank()) {
            return Collections.emptyList();
        }
        List<Figure> raw = figureRepository.findByCourseIdAndStatusNotOrderByUpdatedAtDesc(
                courseId.trim(), "RETIRED");
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }

        String topic = slot != null && slot.topic != null ? slot.topic : "";
        List<String> topicKeywords = extractSignificantKeywords(topic);
        if (slot != null && slot.unitTitle != null && !slot.unitTitle.isBlank()) {
            for (String kw : extractSignificantKeywords(slot.unitTitle)) {
                if (!topicKeywords.contains(kw)) topicKeywords.add(kw);
            }
        }

        List<FigureSummaryDto> matches = new ArrayList<>();
        for (Figure fig : raw) {
            if (requireConfirmedFacts) {
                if (!fig.isFactsConfirmed() || "DRAFT".equalsIgnoreCase(fig.getStatus())) {
                    continue;
                }
            } else if (!fig.isUsableManually()) {
                continue;
            }

            FigureSummaryDto dto = toDto(fig, false);
            applyMatchScoring(dto,
                    slot != null ? slot.unit : null,
                    slot != null ? slot.co : null,
                    slot != null ? slot.bloomLevel : null);

            // Boost score for topic keyword overlap with figure title, labels, or structure
            if (!topicKeywords.isEmpty()) {
                String haystack = (
                        (dto.title != null ? dto.title : "") + " "
                        + (dto.caption != null ? dto.caption : "") + " "
                        + (dto.facts != null && dto.facts.structure != null ? dto.facts.structure : "") + " "
                        + (dto.facts != null && dto.facts.labels != null ? String.join(" ", dto.facts.labels) : "")
                ).toLowerCase(Locale.ROOT);
                int hits = 0;
                for (String kw : topicKeywords) {
                    if (haystack.contains(kw)) hits++;
                }
                if (hits > 0) {
                    dto.matchScore += Math.min(4, hits * 2);
                    dto.matchReason = (dto.matchReason != null && !dto.matchReason.isBlank())
                            ? (dto.matchReason + " · Topic match")
                            : "Topic match";
                    dto.recommended = dto.matchScore >= 3 || (dto.matchScore >= 2 && "READY".equals(dto.status));
                }
            }

            if (dto.matchScore > 0) {
                matches.add(dto);
            }
        }

        matches.sort((a, b) -> {
            int cmp = Integer.compare(b.matchScore, a.matchScore);
            if (cmp != 0) return cmp;
            int fc = Boolean.compare(b.factsConfirmed, a.factsConfirmed);
            if (fc != 0) return fc;
            return Long.compare(b.id != null ? b.id : 0L, a.id != null ? a.id : 0L);
        });
        int cap = Math.max(1, limit);
        return matches.size() > cap ? new ArrayList<>(matches.subList(0, cap)) : matches;
    }

    /**
     * Proposes attaching a chosen figure to the target slot while keeping or lightly clarifying the question stem.
     */
    @Transactional(readOnly = true)
    public GeneratedSlotResult proposeAttachmentForSlot(Long figureId,
                                                        PlannedSlot slot,
                                                        SlotContent currentSlot,
                                                        String rawInstruction) {
        Figure fig = figureRepository.findById(figureId)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + figureId));

        SlotContent proposed = new SlotContent();
        if (currentSlot != null) {
            proposed.stem = currentSlot.stem != null ? currentSlot.stem : "";
            if (currentSlot.subparts != null && !currentSlot.subparts.isEmpty()) {
                for (SubpartItem sp : currentSlot.subparts) {
                    if (sp == null) continue;
                    SubpartItem copy = new SubpartItem();
                    copy.text = sp.text;
                    copy.marks = sp.marks;
                    proposed.subparts.add(copy);
                }
            }
            proposed.table = currentSlot.table;
        } else {
            String verb = "Explain";
            if (slot != null && slot.bloomLevel != null) {
                List<String> permitted = validatorService.getPermittedVerbs(slot.bloomLevel);
                if (!permitted.isEmpty()) {
                    verb = Character.toUpperCase(permitted.get(0).charAt(0)) + permitted.get(0).substring(1);
                }
            }
            proposed.stem = verb + " the system shown in the accompanying figure (" + fig.getTitle() + ").";
        }

        if ((proposed.stem != null && !proposed.stem.isBlank())
                && !proposed.stem.toLowerCase(Locale.ROOT).matches(".*\\b(figure|diagram|shown|circuit|graph|flowchart)\\b.*")) {
            proposed.stem = proposed.stem.replaceFirst("\\.?\\s*$", " using the accompanying figure.");
        } else if ((proposed.stem == null || proposed.stem.isBlank()) && !proposed.subparts.isEmpty()) {
            SubpartItem first = proposed.subparts.get(0);
            if (first.text != null && !first.text.isBlank()
                    && !first.text.toLowerCase(Locale.ROOT).matches(".*\\b(figure|diagram|shown|circuit|graph|flowchart)\\b.*")) {
                first.text = first.text.replaceFirst("\\.?\\s*$", " with reference to the figure.");
            }
        }

        SlotFigureRef figRef = new SlotFigureRef();
        figRef.figureId = fig.getId();
        figRef.caption = (fig.getCaption() != null && !fig.getCaption().isBlank())
                ? fig.getCaption().trim()
                : (fig.isGenerated() ? "" : fig.getTitle());
        figRef.widthSize = "M";
        figRef.widthPercent = 65;
        figRef.alignment = "center";
        figRef.generated = fig.isGenerated();
        figRef.verifiedByFaculty = fig.isVerifiedByFaculty();
        proposed.figure = figRef;

        GeneratedSlotResult res = new GeneratedSlotResult();
        res.content = proposed;
        res.finalValid = true;
        res.needsReview = false;
        res.status = "VALID";
        res.totalAttempts = 1;
        res.checks = List.of(new CheckResult("FIGURE_ATTACHED", "Figure attached", true,
                "Attached '" + fig.getTitle() + "' cleanly."));
        res.failedCheckCodes = Collections.emptyList();
        return res;
    }

    /**
     * Chat-oriented question generation from a facts-confirmed figure preserving the target slot's CO, K level, and marks.
     */
    @Transactional(readOnly = true)
    public GeneratedSlotResult generateChatQuestionFromFigure(String courseName,
                                                            Long figureId,
                                                            PlannedSlot slot,
                                                            String additionalInstruction) {
        Figure fig = figureRepository.findById(figureId)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + figureId));
        if (!fig.isFactsConfirmed()) {
            throw new ApiDomainException(400, "FACTS_NOT_CONFIRMED",
                    "Please confirm this diagram's facts before letting AI write a question from it.",
                    Map.of("figureId", fig.getId()));
        }
        FigureFactsDto facts = readFacts(fig.getFactsJson());
        String factsSummary = buildFactsPromptSummary(fig, facts);
        if (factsSummary.isBlank()) {
            throw new ApiDomainException(400, "FACTS_EMPTY",
                    "Add at least a structure description, label, or value before generating from this diagram.",
                    Map.of("figureId", fig.getId()));
        }

        PlannedSlot eff = new PlannedSlot();
        eff.id = slot.id;
        eff.part = slot.part;
        eff.qNo = slot.qNo;
        eff.marks = slot.marks;
        eff.unit = slot.unit;
        eff.unitHalf = slot.unitHalf;
        eff.co = slot.co;
        eff.pairId = slot.pairId;
        eff.choice = slot.choice;
        eff.bloomLevel = slot.bloomLevel;
        eff.subMarks = slot.subMarks != null ? new ArrayList<>(slot.subMarks) : Collections.emptyList();
        eff.topic = (slot.topic != null && !slot.topic.isBlank()) ? slot.topic : fig.getTitle();
        eff.unitTitle = slot.unitTitle != null ? slot.unitTitle : courseName;

        String extra = (additionalInstruction != null && !additionalInstruction.isBlank())
                ? ("Faculty request: " + additionalInstruction.trim() + ". ")
                : "";
        String instruction = extra
                + "Write a concise " + eff.marks + "-mark " + eff.bloomLevel + " university exam question referencing the attached diagram ("
                + fig.getTitle() + "). Use ONLY these confirmed diagram facts without inventing unlisted values: "
                + factsSummary;

        GeneratedSlotResult res = slotGeneratorService.generateSingleSlotWithRetries(
                courseName != null ? courseName : eff.unitTitle,
                eff,
                Collections.emptyList(),
                Collections.emptyList(),
                null,
                instruction,
                null,
                null,
                Collections.emptyList()
        );

        SlotContent content = res.content != null ? res.content : new SlotContent();
        SlotFigureRef figRef = new SlotFigureRef();
        figRef.figureId = fig.getId();
        figRef.caption = (fig.getCaption() != null && !fig.getCaption().isBlank())
                ? fig.getCaption().trim()
                : (fig.isGenerated() ? "" : fig.getTitle());
        figRef.widthSize = "M";
        figRef.widthPercent = 65;
        figRef.alignment = "center";
        figRef.generated = fig.isGenerated();
        figRef.verifiedByFaculty = fig.isVerifiedByFaculty();
        content.figure = figRef;
        res.content = content;
        res.status = res.finalValid ? "VALID" : "FAILED";
        return res;
    }

    /**
     * Produces a concrete structured diagram idea (title, figureType, componentsOrNodes, values, whatToAsk)
     * in a single AI call so the faculty member knows what to draw and can pre-fill facts on save.
     */
    @Transactional(readOnly = true)
    public DiagramIdeaDto suggestDiagramIdea(DiagramIdeaRequest req, Long callerUserId, String callerFacultyId) {
        if (callerUserId != null || (callerFacultyId != null && !callerFacultyId.isBlank())) {
            resolveAuthorizedCourse(req != null ? req.courseId : null, callerUserId, callerFacultyId);
        }
        String courseName = req != null && req.courseId != null ? req.courseId : "Course";
        if (req != null && req.courseId != null && !req.courseId.isBlank()) {
            Course c = courseRepository.findById(req.courseId.trim()).orElse(null);
            if (c != null && c.getCourseName() != null) {
                courseName = c.getCourseId() + " " + c.getCourseName();
            }
        }
        String topic = (req != null && req.topic != null && !req.topic.isBlank()) ? req.topic.trim() : "Course core architecture";
        int unit = (req != null && req.unit != null && req.unit > 0) ? req.unit : 1;
        String co = (req != null && req.co != null && !req.co.isBlank()) ? req.co.trim() : "CO" + unit;
        String kLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank()) ? req.bloomLevel.trim() : "K3";
        int marks = (req != null && req.marks != null && req.marks > 0) ? req.marks : 13;

        DiagramIdeaDto idea = new DiagramIdeaDto();
        if (nemotronService != null) {
            try {
                Map<String, Object> schema = Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "title", Map.of("type", "string"),
                                "figureType", Map.of("type", "string", "enum", new ArrayList<>(VALID_TYPES)),
                                "componentsOrNodes", Map.of("type", "array", "items", Map.of("type", "string")),
                                "values", Map.of(
                                        "type", "array",
                                        "items", Map.of(
                                                "type", "object",
                                                "properties", Map.of(
                                                        "name", Map.of("type", "string"),
                                                        "value", Map.of("type", "string"),
                                                        "unit", Map.of("type", "string")
                                                ),
                                                "required", List.of("name", "value", "unit")
                                        )
                                ),
                                "whatToAsk", Map.of("type", "string")
                        ),
                        "required", List.of("title", "figureType", "componentsOrNodes", "values", "whatToAsk")
                );
                String sys = "You design practical university exam diagrams that a faculty member can draw quickly in draw.io. "
                        + "Return ONLY JSON matching the schema.";
                String usr = "Course: " + courseName
                        + "\nSlot: " + (req != null && req.slotId != null ? req.slotId : "Question")
                        + " | Unit " + unit + " | " + co + " | " + kLevel + " | " + marks + " marks"
                        + "\nTopic: " + topic
                        + (req != null && req.instruction != null && !req.instruction.isBlank()
                            ? ("\nFaculty note: " + req.instruction.trim()) : "")
                        + "\nSuggest ONE clear diagram idea with concise labels/components, 2-4 realistic labelled parameter values with units, and one clear exam question focus ('whatToAsk').";
                String raw = nemotronService.generateStructuredJson(sys, usr, schema, null, 0.35, 320);
                if (raw != null && !raw.isBlank()) {
                    int s = raw.indexOf('{');
                    int e = raw.lastIndexOf('}');
                    if (s != -1 && e > s) {
                        JsonNode n = objectMapper.readTree(raw.substring(s, e + 1));
                        idea.title = n.path("title").asText("").trim();
                        idea.figureType = normalizeType(n.path("figureType").asText("OTHER"));
                        if (n.has("componentsOrNodes") && n.get("componentsOrNodes").isArray()) {
                            for (JsonNode item : n.get("componentsOrNodes")) {
                                String lbl = item.asText("").trim();
                                if (!lbl.isBlank()) idea.componentsOrNodes.add(lbl);
                            }
                        }
                        if (n.has("values") && n.get("values").isArray()) {
                            for (JsonNode item : n.get("values")) {
                                FactValueItem fv = new FactValueItem();
                                fv.name = item.path("name").asText("").trim();
                                fv.value = item.path("value").asText("").trim();
                                fv.unit = item.path("unit").asText("").trim();
                                if (!fv.name.isBlank()) idea.values.add(fv);
                            }
                        }
                        idea.whatToAsk = n.path("whatToAsk").asText("").trim();
                    }
                }
            } catch (Exception e) {
                logger.warn("Suggest diagram idea fell back to template: {}", e.getMessage());
            }
        }

        if (idea.title == null || idea.title.isBlank()) {
            idea.title = topic + " Architecture & Data Flow Diagram";
            idea.figureType = "FLOWCHART";
            if (idea.componentsOrNodes.isEmpty()) {
                idea.componentsOrNodes.addAll(List.of("Input Stage", "Processing Core", "Control Unit", "Output Interface"));
            }
            if (idea.whatToAsk == null || idea.whatToAsk.isBlank()) {
                idea.whatToAsk = "Analyze the signal/data flow across each labelled block for " + topic + " and justify key design trade-offs.";
            }
        }
        return idea;
    }

    private List<String> extractSignificantKeywords(String text) {
        if (text == null || text.isBlank()) return Collections.emptyList();
        Set<String> stop = Set.of("and", "or", "the", "of", "in", "for", "with", "to", "a", "an", "on", "by", "unit", "using");
        List<String> out = new ArrayList<>();
        for (String tok : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (tok.length() >= 3 && !stop.contains(tok) && !out.contains(tok)) {
                out.add(tok);
            }
        }
        return out;
    }

    private FigureSummaryDto storeFigureAsset(String courseId,
                                            String title,
                                            String caption,
                                            String figureType,
                                            String sourceType,
                                            byte[] rawBytes,
                                            String drawioXml,
                                            Integer unit,
                                            List<String> coCodes,
                                            List<String> poCodes,
                                            List<String> kLevels,
                                            List<String> suggestedAsks,
                                            FigureFactsDto facts,
                                            boolean factsConfirmed,
                                            Faculty caller) {
        ValidatedImage vi = validateAndNormalizeImage(rawBytes);

        Optional<Figure> dup = figureRepository.findFirstByCourseIdAndSha256AndStatusNot(courseId, vi.sha256, "RETIRED");
        if (dup.isPresent()) {
            Figure existing = dup.get();
            throw new ApiDomainException(
                    409,
                    "DUPLICATE_FIGURE",
                    "This exact image is already in " + courseId + "'s figure library (" + existing.getTitle() + ").",
                    Map.of("existingFigureId", existing.getId(), "existingTitle", existing.getTitle())
            );
        }

        Path diskPath = writeToDisk(courseId, vi.bytes, vi.extension);

        Figure fig = new Figure();
        fig.setCourseId(courseId);
        fig.setTitle(title);
        fig.setCaption(caption != null && !caption.isBlank() ? caption : title);
        fig.setFigureType(figureType);
        fig.setSourceType(sourceType);
        fig.setFileRef(diskPath.toAbsolutePath().toString());
        fig.setMimeType(vi.mimeType);
        fig.setWidthPx(vi.width);
        fig.setHeightPx(vi.height);
        fig.setSizeBytes((long) vi.bytes.length);
        fig.setSha256(vi.sha256);
        fig.setDrawioXml("DRAWIO".equals(sourceType) ? drawioXml : null);
        fig.setUnit(unit);
        fig.setCoCodesJson(writeJson(cleanList(coCodes)));
        fig.setPoCodesJson(writeJson(cleanList(poCodes)));
        fig.setkLevelsJson(writeJson(cleanList(kLevels)));
        fig.setSuggestedAsksJson(writeJson(cleanList(suggestedAsks)));
        fig.setFactsJson(facts != null ? writeJson(facts) : writeJson(new FigureFactsDto()));
        fig.setFactsConfirmed(factsConfirmed);

        List<String> cleanCos = cleanList(coCodes);
        List<String> cleanKs = cleanList(kLevels);
        boolean ready = factsConfirmed && unit != null && !cleanCos.isEmpty() && !cleanKs.isEmpty();
        fig.setStatus(ready ? "READY" : "DRAFT");
        fig.setUsableManually(true);
        fig.setCreatedBy(caller != null ? caller.getFacultyId() : "system");

        Figure saved = figureRepository.save(fig);
        logger.info("Stored figure id={} course={} source={} type={} bytes={}",
                saved.getId(), saved.getCourseId(), saved.getSourceType(), saved.getFigureType(), saved.getSizeBytes());
        logActivity(caller, ActivityAction.FIGURE_CREATED, saved, "Added figure " + saved.getTitle());
        return toDto(saved, false);
    }

    private Course resolveAuthorizedCourse(String courseId, Long callerUserId, String callerFacultyId) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID is required.");
        }
        Course course = courseRepository.findById(courseId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
        Faculty caller = callerIdentityService.resolveOptionalCaller(callerUserId, callerFacultyId);
        if (caller != null) {
            if (!caller.isActive()) {
                throw new ForbiddenException("Your account is deactivated.");
            }
            if (!callerIdentityService.isAdmin(caller)
                    && course.getCollege() != null
                    && caller.getCollege() != null
                    && !Objects.equals(course.getCollege().getCollegeCode(), caller.getCollege().getCollegeCode())) {
                throw new ForbiddenException("Course does not belong to your college.");
            }
        }
        return course;
    }

    private byte[] decodePngBase64(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Diagram PNG data is required.");
        }
        String clean = raw.trim();
        int comma = clean.indexOf(',');
        if (clean.startsWith("data:") && comma > 0) {
            clean = clean.substring(comma + 1);
        }
        try {
            return Base64.getDecoder().decode(clean);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid base64 image payload from diagram editor.");
        }
    }

    private static class ValidatedImage {
        byte[] bytes;
        String mimeType;
        String extension;
        Integer width;
        Integer height;
        String sha256;
    }

    private ValidatedImage validateAndNormalizeImage(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new IllegalArgumentException("Image file cannot be empty.");
        }
        if (rawBytes.length > figureProperties.getMaxBytes()) {
            long mb = Math.max(1L, figureProperties.getMaxBytes() / (1024L * 1024L));
            throw new ApiDomainException(400, "FILE_TOO_LARGE",
                    "Image exceeds the maximum allowed size (" + mb + " MB).", Map.of("maxBytes", figureProperties.getMaxBytes()));
        }

        ValidatedImage vi = new ValidatedImage();
        if (isPng(rawBytes)) {
            vi.mimeType = "image/png";
            vi.extension = "png";
            vi.bytes = rawBytes;
        } else if (isJpeg(rawBytes)) {
            vi.mimeType = "image/jpeg";
            vi.extension = "jpg";
            vi.bytes = rawBytes;
        } else if (isWebp(rawBytes)) {
            vi.mimeType = "image/webp";
            vi.extension = "webp";
            vi.bytes = rawBytes;
        } else if (isSvg(rawBytes)) {
            vi.mimeType = "image/svg+xml";
            vi.extension = "svg";
            vi.bytes = sanitizeSvg(rawBytes);
        } else {
            throw new ApiDomainException(400, "UNSUPPORTED_MEDIA",
                    "Unsupported file format. Upload a real PNG, JPEG, WebP, or SVG image.", Map.of());
        }

        if (!"svg".equals(vi.extension)) {
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(vi.bytes));
                if (img != null) {
                    vi.width = img.getWidth();
                    vi.height = img.getHeight();
                    int maxDim = figureProperties.getMaxDimensionPx();
                    if (vi.width > maxDim || vi.height > maxDim) {
                        throw new ApiDomainException(400, "IMAGE_TOO_LARGE_DIMENSION",
                                "Image dimensions exceed " + maxDim + "px limit (" + vi.width + "x" + vi.height + ").",
                                Map.of("width", vi.width, "height", vi.height));
                    }
                }
            } catch (ApiDomainException ex) {
                throw ex;
            } catch (Exception ignored) {
                // WebP without ImageIO plugin falls back cleanly with null dimensions
            }
        }
        vi.sha256 = sha256Hex(vi.bytes);
        return vi;
    }

    private byte[] sanitizeSvg(byte[] raw) {
        String text = new String(raw, StandardCharsets.UTF_8);
        String cleaned = SVG_DANGEROUS_BLOCKS.matcher(text).replaceAll("");
        cleaned = SVG_EVENT_ATTRS.matcher(cleaned).replaceAll("");
        cleaned = SVG_JS_URI.matcher(cleaned).replaceAll("blocked:");
        return cleaned.getBytes(StandardCharsets.UTF_8);
    }

    private Path writeToDisk(String courseId, byte[] bytes, String ext) {
        Path root = getStorageRoot();
        String safeCourse = courseId.replaceAll("[^a-zA-Z0-9_-]", "_");
        Path courseDir = root.resolve(safeCourse).normalize();
        if (!courseDir.startsWith(root)) {
            throw new SecurityException("Invalid figure storage path.");
        }
        try {
            Files.createDirectories(courseDir);
            String filename = "fig_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8) + "." + ext;
            Path target = courseDir.resolve(filename).normalize();
            if (!target.startsWith(root)) {
                throw new SecurityException("Invalid figure target path.");
            }
            Files.write(target, bytes);
            return target;
        } catch (IOException e) {
            throw new ApiDomainException(500, "STORAGE_ERROR", "Could not persist figure image to storage.");
        }
    }

    private Path getStorageRoot() {
        return Paths.get(figureProperties.getStoragePath()).toAbsolutePath().normalize();
    }

    private void applyMatchScoring(FigureSummaryDto dto, Integer unit, String co, String kLevel) {
        int score = 0;
        List<String> reasons = new ArrayList<>();
        if (unit != null && unit > 0 && Objects.equals(dto.unit, unit)) {
            score += 3;
            reasons.add("Unit " + unit);
        }
        if (co != null && !co.isBlank() && dto.coCodes.stream().anyMatch(c -> c.equalsIgnoreCase(co.trim()))) {
            score += 2;
            reasons.add(co.trim().toUpperCase(Locale.ROOT));
        }
        if (kLevel != null && !kLevel.isBlank() && dto.kLevels.stream().anyMatch(k -> k.equalsIgnoreCase(kLevel.trim()))) {
            score += 1;
            reasons.add(kLevel.trim().toUpperCase(Locale.ROOT));
        }
        dto.matchScore = score;
        dto.recommended = score >= 3 || (score >= 2 && "READY".equals(dto.status));
        dto.matchReason = reasons.isEmpty() ? "" : ("Best match · " + String.join(" · ", reasons));
    }

    private String buildFactsPromptSummary(Figure fig, FigureFactsDto facts) {
        StringBuilder sb = new StringBuilder();
        if (facts.structure != null && !facts.structure.isBlank()) {
            sb.append("Structure: ").append(facts.structure.trim()).append(". ");
        }
        if (facts.labels != null && !facts.labels.isEmpty()) {
            sb.append("Labels: ").append(String.join(", ", facts.labels)).append(". ");
        }
        if (facts.values != null && !facts.values.isEmpty()) {
            List<String> vals = new ArrayList<>();
            for (FactValueItem v : facts.values) {
                if (v == null || v.name == null || v.name.isBlank()) continue;
                vals.add(v.name.trim() + "=" + (v.value != null ? v.value.trim() : "")
                        + (v.unit != null && !v.unit.isBlank() ? (" " + v.unit.trim()) : ""));
            }
            if (!vals.isEmpty()) {
                sb.append("Values: ").append(String.join("; ", vals)).append(". ");
            }
        }
        return sb.toString().trim();
    }

    private FigureSummaryDto toDto(Figure fig, boolean includeXml) {
        FigureSummaryDto dto = new FigureSummaryDto();
        dto.id = fig.getId();
        dto.courseId = fig.getCourseId();
        dto.title = fig.getTitle();
        dto.caption = fig.getCaption();
        dto.figureType = fig.getFigureType();
        dto.sourceType = fig.getSourceType();
        dto.mimeType = fig.getMimeType();
        dto.imageUrl = "/api/figures/" + fig.getId() + "/image";
        dto.widthPx = fig.getWidthPx();
        dto.heightPx = fig.getHeightPx();
        dto.sizeBytes = fig.getSizeBytes();
        dto.hasDrawioXml = fig.getDrawioXml() != null && !fig.getDrawioXml().isBlank();
        if (includeXml) dto.drawioXml = fig.getDrawioXml();
        dto.facts = readFacts(fig.getFactsJson());
        dto.factsConfirmed = fig.isFactsConfirmed();
        dto.unit = fig.getUnit();
        dto.coCodes = readStringList(fig.getCoCodesJson());
        dto.poCodes = readStringList(fig.getPoCodesJson());
        dto.kLevels = readStringList(fig.getkLevelsJson());
        dto.suggestedAsks = readStringList(fig.getSuggestedAsksJson());
        dto.status = fig.getStatus();
        dto.usableManually = fig.isUsableManually();
        dto.recommended = false;
        dto.generated = fig.isGenerated();
        dto.generatorType = fig.getGeneratorType();
        dto.seed = fig.getSeed();
        dto.signature = fig.getSignature();
        dto.factsSource = fig.getFactsSource();
        dto.editedAfterGeneration = fig.isEditedAfterGeneration();
        dto.verifiedByFaculty = fig.isVerifiedByFaculty();
        if (fig.getComputedJson() != null && !fig.getComputedJson().isBlank()) {
            try {
                dto.computed = objectMapper.readValue(fig.getComputedJson(), Object.class);
            } catch (Exception ignored) {}
        }
        dto.createdBy = fig.getCreatedBy();
        dto.createdAt = fig.getCreatedAt() != null ? fig.getCreatedAt().toString() : null;
        dto.updatedAt = fig.getUpdatedAt() != null ? fig.getUpdatedAt().toString() : null;
        return dto;
    }

    private String normalizeType(String raw) {
        if (raw == null || raw.isBlank()) return "OTHER";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return VALID_TYPES.contains(up) ? up : "OTHER";
    }

    private List<String> cleanList(List<String> src) {
        if (src == null) return Collections.emptyList();
        return src.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private FigureFactsDto readFacts(String json) {
        if (json == null || json.isBlank()) return new FigureFactsDto();
        try {
            FigureFactsDto f = objectMapper.readValue(json, FigureFactsDto.class);
            if (f.labels == null) f.labels = new ArrayList<>();
            if (f.values == null) f.values = new ArrayList<>();
            if (f.structure == null) f.structure = "";
            return f;
        } catch (Exception e) {
            return new FigureFactsDto();
        }
    }

    private void logActivity(Faculty actor, ActivityAction action, Figure fig, String summary) {
        if (activityLogger == null || actor == null) return;
        activityLogger.log(
                actor,
                action,
                "FIGURE",
                String.valueOf(fig.getId()),
                fig.getCourseId(),
                summary,
                Map.of("figureId", fig.getId(), "sourceType", fig.getSourceType())
        );
    }

    private static boolean isPng(byte[] b) {
        return b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
    }

    private static boolean isJpeg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static boolean isWebp(byte[] b) {
        return b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean isSvg(byte[] b) {
        String head = new String(b, 0, Math.min(b.length, 512), StandardCharsets.UTF_8)
                .trim()
                .toLowerCase(Locale.ROOT);
        return head.contains("<svg");
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(bytes);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte x : dig) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}
