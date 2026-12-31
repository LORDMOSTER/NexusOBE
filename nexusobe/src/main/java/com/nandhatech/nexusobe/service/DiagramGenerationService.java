package com.nandhatech.nexusobe.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nandhatech.nexusobe.config.DiagramProperties;
import com.nandhatech.nexusobe.config.FigureProperties;
import com.nandhatech.nexusobe.diagram.*;
import com.nandhatech.nexusobe.diagram.DiagramModels.*;
import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.dto.figure.FigureDtos.*;
import com.nandhatech.nexusobe.exception.ApiDomainException;
import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.exception.ResourceNotFoundException;
import com.nandhatech.nexusobe.model.*;
import com.nandhatech.nexusobe.repository.CourseRepository;
import com.nandhatech.nexusobe.repository.ExamRepository;
import com.nandhatech.nexusobe.repository.FigureRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.*;

@Service
public class DiagramGenerationService {

    private static final Logger logger = LoggerFactory.getLogger(DiagramGenerationService.class);

    private final DiagramProperties diagramProperties;
    private final FigureProperties figureProperties;
    private final DiagramGeneratorRegistry generatorRegistry;
    private final DiagramBuildValidator buildValidator;
    private final SvgRenderer svgRenderer;
    private final PngRenderer pngRenderer;
    private final DrawioXmlRenderer drawioXmlRenderer;
    private final FigureRepository figureRepository;
    private final ExamRepository examRepository;
    private final CourseRepository courseRepository;
    private final CallerIdentityService callerIdentityService;
    private final ExamSlotValidatorService validatorService;
    private final ExamTemplateBuilder templateBuilder;
    private final AnswerKeyService answerKeyService;
    private final ActivityLogger activityLogger;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public DiagramGenerationService(DiagramProperties diagramProperties,
                                    FigureProperties figureProperties,
                                    DiagramGeneratorRegistry generatorRegistry,
                                    DiagramBuildValidator buildValidator,
                                    SvgRenderer svgRenderer,
                                    PngRenderer pngRenderer,
                                    DrawioXmlRenderer drawioXmlRenderer,
                                    FigureRepository figureRepository,
                                    ExamRepository examRepository,
                                    CourseRepository courseRepository,
                                    CallerIdentityService callerIdentityService,
                                    ExamSlotValidatorService validatorService,
                                    ExamTemplateBuilder templateBuilder,
                                    @Autowired(required = false) AnswerKeyService answerKeyService,
                                    @Autowired(required = false) ActivityLogger activityLogger) {
        this.diagramProperties = diagramProperties;
        this.figureProperties = figureProperties;
        this.generatorRegistry = generatorRegistry;
        this.buildValidator = buildValidator;
        this.svgRenderer = svgRenderer;
        this.pngRenderer = pngRenderer;
        this.drawioXmlRenderer = drawioXmlRenderer;
        this.figureRepository = figureRepository;
        this.examRepository = examRepository;
        this.courseRepository = courseRepository;
        this.callerIdentityService = callerIdentityService;
        this.validatorService = validatorService;
        this.templateBuilder = templateBuilder;
        this.answerKeyService = answerKeyService;
        this.activityLogger = activityLogger;
    }

    @Transactional
    public Map<String, Object> generateForExamSlot(Long examId,
                                                   String slotId,
                                                   GenerateDiagramRequest req,
                                                   Long callerUserId,
                                                   String callerFacultyId) {
        if (!diagramProperties.isEnabled()) {
            throw new ApiDomainException(400, "DIAGRAMS_DISABLED", "Diagram generator is disabled in configuration.");
        }
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResourceNotFoundException("Exam not found: " + examId));
        String courseId = exam.getCourseId();
        Course course = resolveAuthorizedCourse(courseId, caller);

        ExamPlan plan = parsePlan(exam.getPlanJson());
        PlannedSlot targetSlot = findSlot(plan, slotId);
        if (targetSlot == null) {
            throw new ResourceNotFoundException("Question slot not found: " + slotId);
        }

        DiagramType requestedType = parseRequestedType(req != null ? req.type : null);
        if (requestedType == null) {
            requestedType = generatorRegistry.inferTypeFromText(combineText(
                    req != null ? req.topicHint : null,
                    targetSlot.topic,
                    targetSlot.unitTitle,
                    course.getCourseName(),
                    exam.getTitle()
            )).orElse(null);
        }
        if (requestedType == null) {
            throw new ApiDomainException(422, "TYPE_REQUIRED",
                    "Pick a diagram type to generate for this question.",
                    Map.of(
                            "slotId", targetSlot.id,
                            "choices", List.of("CIRCUIT", "FLOWCHART", "TREE")
                    ));
        }

        DiagramRequest dReq = new DiagramRequest();
        dReq.type = requestedType;
        dReq.courseId = course.getCourseId();
        dReq.examId = exam.getId();
        dReq.slotId = targetSlot.id;
        dReq.templateId = req != null ? req.templateId : null;
        dReq.seed = (req != null && req.seed != null) ? req.seed : System.nanoTime();
        dReq.difficulty = (req != null && req.difficulty != null) ? req.difficulty : 1;
        dReq.topicHint = (req != null && req.topicHint != null && !req.topicHint.isBlank())
                ? req.topicHint.trim() : targetSlot.topic;
        dReq.bloomLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank())
                ? req.bloomLevel.trim() : (targetSlot.bloomLevel != null ? targetSlot.bloomLevel : "K3");
        dReq.marks = (req != null && req.marks != null && req.marks > 0) ? req.marks : targetSlot.marks;
        dReq.subMarks = (req != null && req.subMarks != null && !req.subMarks.isEmpty())
                ? req.subMarks : (targetSlot.subMarks != null ? new ArrayList<>(targetSlot.subMarks) : Collections.emptyList());
        dReq.co = (req != null && req.co != null && !req.co.isBlank()) ? req.co : targetSlot.co;
        dReq.unit = (req != null && req.unit != null) ? req.unit : targetSlot.unit;
        dReq.figureNumber = (req != null && req.figureNumber != null && req.figureNumber > 0) ? req.figureNumber : 1;
        dReq.avoidSignatures = collectCooldownSignatures(course.getCourseId(), null);

        GeneratedDiagramBundle bundle = buildAndValidate(dReq);
        Figure saved = persistGeneratedFigure(bundle, dReq, caller);

        SlotContent proposal = buildProposalWithFigure(bundle, saved);
        List<String> figureErrors = new ArrayList<>();
        List<CheckResult> figChecks = validateGeneratedSlotQuestion(proposal, bundle.facts.toFigureFactsDto(), targetSlot, figureErrors);

        boolean valid = figureErrors.isEmpty();
        if (answerKeyService != null && bundle.questionDraft != null && bundle.questionDraft.answerText != null) {
            try {
                answerKeyService.saveComputedAnswerKeyForSlot(
                        exam.getId(),
                        targetSlot.id,
                        targetSlot.part,
                        dReq.marks,
                        bundle.questionDraft.answerText,
                        bundle.questionDraft.answerScheme,
                        caller
                );
            } catch (Exception akEx) {
                logger.warn("Answer key prefill skipped for exam={} slot={}: {}", exam.getId(), targetSlot.id, akEx.getMessage());
            }
        }

        PaperLanguage lang = exam.getPaperLanguage() != null ? exam.getPaperLanguage() : PaperLanguage.EN;
        String renderedHtml = templateBuilder.renderSlotQuestionHtml(proposal, targetSlot.id, lang.name());

        if (activityLogger != null) {
            activityLogger.log(
                    caller,
                    ActivityAction.FIGURE_QUESTION_GENERATED,
                    "FIGURE",
                    String.valueOf(saved.getId()),
                    saved.getCourseId(),
                    "Generated " + requestedType + " diagram & question for " + targetSlot.id,
                    Map.of("figureId", saved.getId(), "generatorType", requestedType.name(), "seed", bundle.spec.seed)
            );
        }

        return buildGenerateResponseMap(saved, bundle, proposal, renderedHtml, figChecks, figureErrors, valid, targetSlot);
    }

    @Transactional
    public Map<String, Object> generateForCourse(String courseId,
                                                 GenerateDiagramRequest req,
                                                 Long callerUserId,
                                                 String callerFacultyId) {
        if (!diagramProperties.isEnabled()) {
            throw new ApiDomainException(400, "DIAGRAMS_DISABLED", "Diagram generator is disabled in configuration.");
        }
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Course course = resolveAuthorizedCourse(courseId, caller);

        DiagramType requestedType = parseRequestedType(req != null ? req.type : null);
        if (requestedType == null) {
            requestedType = generatorRegistry.inferTypeFromText(combineText(
                    req != null ? req.topicHint : null,
                    course.getCourseName()
            )).orElse(null);
        }
        if (requestedType == null) {
            throw new ApiDomainException(422, "TYPE_REQUIRED",
                    "Pick a diagram type to generate.",
                    Map.of("choices", List.of("CIRCUIT", "FLOWCHART", "TREE")));
        }

        DiagramRequest dReq = new DiagramRequest();
        dReq.type = requestedType;
        dReq.courseId = course.getCourseId();
        dReq.templateId = req != null ? req.templateId : null;
        dReq.seed = (req != null && req.seed != null) ? req.seed : System.nanoTime();
        dReq.difficulty = (req != null && req.difficulty != null) ? req.difficulty : 1;
        dReq.topicHint = req != null ? req.topicHint : course.getCourseName();
        dReq.bloomLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank()) ? req.bloomLevel : "K3";
        dReq.marks = (req != null && req.marks != null && req.marks > 0) ? req.marks : 13;
        dReq.subMarks = (req != null && req.subMarks != null) ? new ArrayList<>(req.subMarks) : Collections.emptyList();
        dReq.co = (req != null && req.co != null && !req.co.isBlank()) ? req.co : "CO1";
        dReq.unit = (req != null && req.unit != null) ? req.unit : 1;
        dReq.figureNumber = (req != null && req.figureNumber != null && req.figureNumber > 0) ? req.figureNumber : 1;
        dReq.avoidSignatures = collectCooldownSignatures(course.getCourseId(), null);

        GeneratedDiagramBundle bundle = buildAndValidate(dReq);
        Figure saved = persistGeneratedFigure(bundle, dReq, caller);

        SlotContent proposal = buildProposalWithFigure(bundle, saved);
        String renderedHtml = templateBuilder.renderSlotQuestionHtml(proposal, req != null ? req.co : "", "EN");

        return buildGenerateResponseMap(saved, bundle, proposal, renderedHtml, Collections.emptyList(), Collections.emptyList(), true, null);
    }

    @Transactional
    public Map<String, Object> regenerateFigure(Long figureId,
                                                RegenerateDiagramRequest req,
                                                Long callerUserId,
                                                String callerFacultyId) {
        if (!diagramProperties.isEnabled()) {
            throw new ApiDomainException(400, "DIAGRAMS_DISABLED", "Diagram generator is disabled in configuration.");
        }
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure orig = figureRepository.findById(figureId)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + figureId));
        Course course = resolveAuthorizedCourse(orig.getCourseId(), caller);

        if (!orig.isGenerated() || orig.getGeneratorType() == null) {
            throw new ApiDomainException(400, "NOT_GENERATED_DIAGRAM", "Only system-generated diagrams can be regenerated with new values.");
        }
        DiagramType type = parseRequestedType(orig.getGeneratorType());
        if (type == null) {
            throw new ApiDomainException(400, "INVALID_GENERATOR_TYPE", "Unsupported generator type: " + orig.getGeneratorType());
        }

        DiagramSpec prevSpec = readSpec(orig.getGeneratorSpec());
        Long nextSeed = (req != null && req.seed != null && !Objects.equals(req.seed, orig.getSeed()))
                ? req.seed
                : (System.nanoTime() ^ ((orig.getSeed() != null ? orig.getSeed() : 17L) * 31L));

        PlannedSlot targetSlot = null;
        Exam exam = null;
        if (req != null && req.examId != null) {
            exam = examRepository.findById(req.examId).orElse(null);
            if (exam != null && req.slotId != null) {
                targetSlot = findSlot(parsePlan(exam.getPlanJson()), req.slotId);
            }
        }

        List<String> coList = readStringList(orig.getCoCodesJson());
        List<String> kList = readStringList(orig.getkLevelsJson());

        DiagramRequest dReq = new DiagramRequest();
        dReq.type = type;
        dReq.courseId = course.getCourseId();
        dReq.examId = req != null ? req.examId : null;
        dReq.slotId = req != null ? req.slotId : null;
        dReq.templateId = prevSpec != null ? prevSpec.templateId : null;
        dReq.seed = nextSeed;
        dReq.difficulty = (req != null && req.difficulty != null)
                ? req.difficulty
                : (prevSpec != null ? prevSpec.difficulty : 1);
        dReq.topicHint = prevSpec != null ? prevSpec.title : orig.getTitle();
        dReq.bloomLevel = (req != null && req.bloomLevel != null && !req.bloomLevel.isBlank())
                ? req.bloomLevel
                : (targetSlot != null ? targetSlot.bloomLevel : (!kList.isEmpty() ? kList.get(0) : "K3"));
        dReq.marks = (req != null && req.marks != null && req.marks > 0)
                ? req.marks
                : (targetSlot != null ? targetSlot.marks : 13);
        dReq.subMarks = (req != null && req.subMarks != null && !req.subMarks.isEmpty())
                ? req.subMarks
                : (targetSlot != null && targetSlot.subMarks != null ? new ArrayList<>(targetSlot.subMarks) : Collections.emptyList());
        dReq.co = targetSlot != null ? targetSlot.co : (!coList.isEmpty() ? coList.get(0) : "CO1");
        dReq.unit = targetSlot != null ? targetSlot.unit : (orig.getUnit() != null ? orig.getUnit() : 1);
        dReq.figureNumber = (req != null && req.figureNumber != null && req.figureNumber > 0) ? req.figureNumber : 1;
        dReq.avoidSignatures = collectCooldownSignatures(course.getCourseId(), orig.getSignature());

        GeneratedDiagramBundle bundle = buildAndValidate(dReq);
        Figure saved = persistGeneratedFigure(bundle, dReq, caller);

        SlotContent proposal = buildProposalWithFigure(bundle, saved);
        List<String> figureErrors = new ArrayList<>();
        List<CheckResult> figChecks = targetSlot != null
                ? validateGeneratedSlotQuestion(proposal, bundle.facts.toFigureFactsDto(), targetSlot, figureErrors)
                : Collections.emptyList();

        if (answerKeyService != null && exam != null && targetSlot != null
                && bundle.questionDraft != null && bundle.questionDraft.answerText != null) {
            try {
                answerKeyService.saveComputedAnswerKeyForSlot(
                        exam.getId(),
                        targetSlot.id,
                        targetSlot.part,
                        dReq.marks,
                        bundle.questionDraft.answerText,
                        bundle.questionDraft.answerScheme,
                        caller
                );
            } catch (Exception ignored) {}
        }

        PaperLanguage lang = (exam != null && exam.getPaperLanguage() != null)
                ? exam.getPaperLanguage()
                : PaperLanguage.EN;
        String renderedHtml = templateBuilder.renderSlotQuestionHtml(proposal, targetSlot != null ? targetSlot.id : "", lang.name());

        return buildGenerateResponseMap(saved, bundle, proposal, renderedHtml, figChecks, figureErrors, figureErrors.isEmpty(), targetSlot);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getDrawioPayload(Long figureId, Long callerUserId, String callerFacultyId) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Figure fig = figureRepository.findById(figureId)
                .orElseThrow(() -> new ResourceNotFoundException("Figure not found: " + figureId));
        resolveAuthorizedCourse(fig.getCourseId(), caller);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", fig.getId());
        out.put("title", fig.getTitle());
        out.put("caption", fig.getCaption());
        out.put("figureType", fig.getFigureType());
        out.put("generated", fig.isGenerated());
        out.put("generatorType", fig.getGeneratorType());
        out.put("drawioXml", fig.getDrawioXml());
        out.put("hasDrawioXml", fig.getDrawioXml() != null && !fig.getDrawioXml().isBlank());
        out.put("editedAfterGeneration", fig.isEditedAfterGeneration());
        out.put("factsConfirmed", fig.isFactsConfirmed());
        out.put("factsSource", fig.getFactsSource());
        out.put("verifiedByFaculty", fig.isVerifiedByFaculty());
        if (fig.isGenerated() && fig.isEditedAfterGeneration() && !fig.isFactsConfirmed()) {
            out.put("warning", "Diagram changed - recheck the facts");
        }
        return out;
    }

    public Map<String, Object> listTemplates() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("circuitTemplates", readResourceList("circuit-templates.json"));
        out.put("flowchartTemplates", readResourceList("flowchart-library.json"));
        out.put("treeModes", List.of(
                Map.of("id", "bst", "title", "Binary Search Tree (BST)", "difficulty", 1),
                Map.of("id", "binary-tree", "title", "General Binary Tree", "difficulty", 2)
        ));
        return out;
    }

    /**
     * Reconstructs the layout from saved generatorSpec and renders a clean headless Java2D PNG
     * on demand for Word (.docx) export. Returns null safely if conversion fails.
     */
    public byte[] renderPngForFigure(Figure fig) {
        if (fig == null || !fig.isGenerated() || fig.getGeneratorSpec() == null || fig.getGeneratorType() == null) {
            return null;
        }
        try {
            DiagramType type = parseRequestedType(fig.getGeneratorType());
            if (type == null) return null;
            DiagramSpec spec = objectMapper.readValue(fig.getGeneratorSpec(), DiagramSpec.class);
            DiagramGenerator gen = generatorRegistry.getRequired(type);
            DiagramLayout layout = gen.buildLayout(spec);
            return pngRenderer.renderPng(layout);
        } catch (Exception ex) {
            logger.warn("Headless PNG conversion failed for figure id={}: {}", fig.getId(), ex.getMessage());
            return null;
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private GeneratedDiagramBundle buildAndValidate(DiagramRequest req) {
        DiagramGenerator gen = generatorRegistry.getRequired(req.type);
        long baseSeed = req.seed != null ? req.seed : System.nanoTime();
        List<String> lastErrors = Collections.emptyList();

        for (int attempt = 0; attempt < 3; attempt++) {
            req.seed = baseSeed + (attempt * 37L);
            DiagramSpec spec = gen.buildSpec(req);
            DiagramLayout layout = gen.buildLayout(spec);
            String svg = svgRenderer.render(layout);
            String xml = drawioXmlRenderer.render(layout, spec.title);

            List<String> errors = buildValidator.validate(layout, xml, svg);
            if (errors == null || errors.isEmpty()) {
                GeneratedDiagramBundle bundle = new GeneratedDiagramBundle();
                bundle.spec = spec;
                bundle.layout = layout;
                bundle.svg = svg;
                bundle.drawioXml = xml;
                bundle.facts = gen.buildFacts(spec);
                bundle.computed = gen.computeAnswers(spec);
                bundle.questionDraft = gen.buildQuestionDraft(spec, bundle.computed, req);
                if (req.avoidSignatures != null && req.avoidSignatures.contains(spec.signature)) {
                    bundle.warnings.add("Cooldown relaxed: repeating a recent diagram configuration because distinct unused combinations were exhausted.");
                }
                return bundle;
            }
            lastErrors = errors;
        }

        throw new ApiDomainException(422, "DIAGRAM_VALIDATION_FAILED",
                "Could not build a clean diagram layout: " + String.join("; ", lastErrors));
    }

    private Figure persistGeneratedFigure(GeneratedDiagramBundle bundle, DiagramRequest dReq, Faculty caller) {
        byte[] svgBytes = bundle.svg.getBytes(StandardCharsets.UTF_8);
        Path target = writeSvgToDisk(dReq.courseId, svgBytes);

        Figure fig = new Figure();
        fig.setCourseId(dReq.courseId);
        fig.setTitle(trimMax(bundle.spec.title, 200));
        // Default printed caption for generated figures is only "Fig. n" (title stays hidden in library)
        fig.setCaption("");
        fig.setFigureType(switch (bundle.spec.type) {
            case CIRCUIT -> "CIRCUIT";
            case FLOWCHART -> "FLOWCHART";
            case TREE -> "DATA_STRUCTURE";
        });
        fig.setSourceType("GENERATED");
        fig.setFileRef(target.toAbsolutePath().toString());
        fig.setMimeType("image/svg+xml");
        fig.setWidthPx((int) Math.round(bundle.layout.canvasWidth));
        fig.setHeightPx((int) Math.round(bundle.layout.canvasHeight));
        fig.setSizeBytes((long) svgBytes.length);
        fig.setSha256(sha256Hex(svgBytes));
        fig.setDrawioXml(bundle.drawioXml);

        fig.setGenerated(true);
        fig.setGeneratorType(bundle.spec.type.name());
        fig.setGeneratorSpec(writeJson(bundle.spec));
        fig.setSeed(bundle.spec.seed);
        fig.setSignature(bundle.spec.signature);
        fig.setFactsSource("GENERATOR");
        fig.setEditedAfterGeneration(false);
        fig.setVerifiedByFaculty(false);
        fig.setComputedJson(writeJson(bundle.computed));

        fig.setFactsJson(writeJson(bundle.facts.toFigureFactsDto()));
        fig.setFactsConfirmed(true);
        fig.setUnit(dReq.unit != null ? dReq.unit : 1);
        fig.setCoCodesJson(writeJson(dReq.co != null ? List.of(dReq.co) : Collections.emptyList()));
        fig.setkLevelsJson(writeJson(dReq.bloomLevel != null ? List.of(dReq.bloomLevel) : Collections.emptyList()));
        fig.setSuggestedAsksJson(writeJson(bundle.spec.suggestedAsks));
        fig.setStatus("READY");
        fig.setUsableManually(true);
        fig.setCreatedBy(caller.getFacultyId());
        return figureRepository.save(fig);
    }

    private SlotContent buildProposalWithFigure(GeneratedDiagramBundle bundle, Figure saved) {
        SlotContent content = (bundle.questionDraft != null && bundle.questionDraft.content != null)
                ? bundle.questionDraft.content
                : new SlotContent();
        SlotFigureRef figRef = new SlotFigureRef();
        figRef.figureId = saved.getId();
        figRef.caption = (saved.getCaption() != null && !saved.getCaption().isBlank()) ? saved.getCaption().trim() : "";
        figRef.widthSize = "M";
        figRef.widthPercent = 65;
        figRef.alignment = "center";
        figRef.generated = true;
        figRef.verifiedByFaculty = false;
        content.figure = figRef;
        return content;
    }

    private List<CheckResult> validateGeneratedSlotQuestion(SlotContent proposal,
                                                            FigureFactsDto facts,
                                                            PlannedSlot slot,
                                                            List<String> outErrors) {
        List<CheckResult> checks = new ArrayList<>();
        boolean referenced = hasFigureReference(proposal);
        checks.add(new CheckResult(
                "FIGURE_REFERENCED",
                "Question references diagram",
                referenced,
                referenced ? "Stem or sub-part refers to the accompanying figure." : "Question must mention the attached diagram."
        ));
        if (!referenced) outErrors.add("FIGURE_REFERENCED: Question text does not reference the accompanying diagram.");

        boolean factsOnly = validatorService == null
                || validatorService.validateFigureFactsOnly(proposal, facts, outErrors);
        checks.add(new CheckResult(
                "FIGURE_FACTS_ONLY",
                "Values match confirmed facts",
                factsOnly,
                factsOnly ? "Numeric values align with confirmed diagram facts." : "Question contains numbers missing from diagram facts."
        ));
        return checks;
    }

    private boolean hasFigureReference(SlotContent content) {
        if (content == null) return false;
        StringBuilder sb = new StringBuilder();
        if (content.stem != null) sb.append(content.stem).append(' ');
        if (content.subparts != null) {
            for (SubpartItem sp : content.subparts) {
                if (sp != null && sp.text != null) sb.append(sp.text).append(' ');
            }
        }
        String text = sb.toString().toLowerCase(Locale.ROOT);
        return text.matches(".*\\b(figure|fig\\.?|diagram|circuit|flowchart|tree|shown|below|above)\\b.*");
    }

    private Map<String, Object> buildGenerateResponseMap(Figure saved,
                                                       GeneratedDiagramBundle bundle,
                                                       SlotContent proposal,
                                                       String renderedHtml,
                                                       List<CheckResult> checks,
                                                       List<String> errors,
                                                       boolean valid,
                                                       PlannedSlot slot) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", valid ? "VALID" : "RULE_WARNING");
        out.put("valid", valid);
        out.put("action", "GENERATE_DIAGRAM");
        out.put("slotId", slot != null ? slot.id : null);
        out.put("figureId", saved.getId());
        out.put("imageUrl", "/api/figures/" + saved.getId() + "/image");
        out.put("svg", bundle.svg);
        out.put("drawioXml", bundle.drawioXml);
        out.put("generatorType", saved.getGeneratorType());
        out.put("templateId", bundle.spec.templateId);
        out.put("seed", saved.getSeed());
        out.put("signature", saved.getSignature());
        out.put("generated", true);
        out.put("verifiedByFaculty", saved.isVerifiedByFaculty());
        out.put("facts", bundle.facts.toFigureFactsDto());
        out.put("computed", bundle.computed);
        out.put("answerText", bundle.questionDraft != null ? bundle.questionDraft.answerText : null);
        out.put("answerKeyPrefilled", bundle.questionDraft != null && bundle.questionDraft.answerText != null);
        out.put("proposal", proposal);
        out.put("renderedHtml", renderedHtml);
        out.put("checks", checks);
        out.put("violations", errors);
        out.put("warnings", bundle.warnings);
        if (slot != null) {
            out.put("effectiveBloom", slot.bloomLevel);
            out.put("effectiveMarks", slot.marks);
            out.put("effectiveSubMarks", slot.subMarks);
        }
        return out;
    }

    private Set<String> collectCooldownSignatures(String courseId, String extraExclude) {
        Set<String> out = new LinkedHashSet<>();
        if (extraExclude != null && !extraExclude.isBlank()) out.add(extraExclude);
        if (courseId == null || courseId.isBlank()) return out;
        int limit = Math.max(1, diagramProperties.getCooldownExams()) * 6;
        List<Figure> recent = figureRepository.findByCourseIdAndGeneratedTrueAndStatusNotOrderByCreatedAtDesc(courseId, "RETIRED");
        for (int i = 0; i < recent.size() && i < limit; i++) {
            String sig = recent.get(i).getSignature();
            if (sig != null && !sig.isBlank()) out.add(sig);
        }
        return out;
    }

    private Course resolveAuthorizedCourse(String courseId, Faculty caller) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID is required.");
        }
        Course course = courseRepository.findById(courseId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found: " + courseId));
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

    private static String combineText(String... parts) {
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private ExamPlan parsePlan(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, ExamPlan.class);
        } catch (Exception e) {
            return null;
        }
    }

    private PlannedSlot findSlot(ExamPlan plan, String slotId) {
        if (plan == null || plan.slots == null || slotId == null) return null;
        for (PlannedSlot s : plan.slots) {
            if (s != null && slotId.trim().equalsIgnoreCase(s.id)) return s;
        }
        return null;
    }

    private DiagramType parseRequestedType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        DiagramType parsed = DiagramType.parseNullable(raw);
        if (parsed == null) {
            throw new ApiDomainException(400, "INVALID_DIAGRAM_TYPE",
                    "Diagram type must be one of CIRCUIT, FLOWCHART, or TREE.");
        }
        return parsed;
    }

    private DiagramSpec readSpec(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, DiagramSpec.class);
        } catch (Exception e) {
            return null;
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

    private List<Map<String, Object>> readResourceList(String classpathFile) {
        try {
            ClassPathResource res = new ClassPathResource(classpathFile);
            if (!res.exists()) return Collections.emptyList();
            try (InputStream in = res.getInputStream()) {
                return objectMapper.readValue(in, new TypeReference<List<Map<String, Object>>>() {});
            }
        } catch (Exception e) {
            logger.warn("Could not read diagram templates from {}: {}", classpathFile, e.getMessage());
            return Collections.emptyList();
        }
    }

    private Path writeSvgToDisk(String courseId, byte[] bytes) {
        Path root = Paths.get(figureProperties.getStoragePath()).toAbsolutePath().normalize();
        String safeCourse = courseId.replaceAll("[^a-zA-Z0-9_-]", "_");
        Path dir = root.resolve(safeCourse).normalize();
        if (!dir.startsWith(root)) throw new SecurityException("Invalid figure directory.");
        try {
            Files.createDirectories(dir);
            String filename = "diag_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8) + ".svg";
            Path target = dir.resolve(filename).normalize();
            if (!target.startsWith(root)) throw new SecurityException("Invalid diagram path.");
            Files.write(target, bytes);
            return target;
        } catch (IOException ex) {
            throw new ApiDomainException(500, "STORAGE_ERROR", "Could not write generated SVG diagram.");
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(bytes);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }

    private static String trimMax(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
