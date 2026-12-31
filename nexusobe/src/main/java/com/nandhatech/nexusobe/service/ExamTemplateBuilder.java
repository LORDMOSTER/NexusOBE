package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.dto.exam.ExamPlanModels.*;
import com.nandhatech.nexusobe.model.InstitutionSettings;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExamTemplateBuilder {

    public String buildExamHeaderHtml(InstitutionSettings settings, String examType, String department, String subject, String academicYear, String date, String qpCode, String yearSem, String maxMarks, String duration) {
        return buildExamHeaderHtml(settings, null, examType, department, subject, academicYear, date, qpCode, yearSem, maxMarks, duration, null);
    }

    public String buildExamHeaderHtml(InstitutionSettings settings, String degreeExamTitle, String examType, String department, String subject, String academicYear, String date, String qpCode, String yearSem, String maxMarks, String duration) {
        return buildExamHeaderHtml(settings, degreeExamTitle, examType, department, subject, academicYear, date, qpCode, yearSem, maxMarks, duration, null);
    }

    public String buildExamHeaderHtml(InstitutionSettings settings, String degreeExamTitle, String examType, String department, String subject, String academicYear, String date, String qpCode, String yearSem, String maxMarks, String duration, String session) {
        String instName = (settings != null && settings.getInstitutionName() != null && !settings.getInstitutionName().trim().isEmpty())
                ? settings.getInstitutionName().trim() : "NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)";
        String affText = (settings != null && settings.getAffiliationText() != null && !settings.getAffiliationText().trim().isEmpty())
                ? settings.getAffiliationText().trim() : "(Approved by AICTE, New Delhi | Affiliated to Anna University)";
        String logoUrl = (settings != null && settings.getLogoUrl() != null) ? settings.getLogoUrl().trim() : "";
        int rollBoxes = (settings != null && settings.getRollNoBoxes() != null) ? Math.max(1, Math.min(15, settings.getRollNoBoxes())) : 13;
        int qpBoxes = (settings != null && settings.getQpCodeBoxes() != null) ? Math.max(1, Math.min(7, settings.getQpCodeBoxes())) : 5;
        String degTitle = (degreeExamTitle != null && !degreeExamTitle.trim().isEmpty()) ? degreeExamTitle.trim() : "B.E. / B.Tech. DEGREE EXAMINATIONS";
        String cleanExamType = cleanText(examType);
        String cleanQp = cleanText(qpCode);
        String cleanDept = cleanText(department);
        String cleanYearSem = cleanText(yearSem);
        String cleanSubject = cleanText(subject);
        String cleanAcademicYear = cleanText(academicYear);
        String cleanDuration = cleanText(duration);
        String cleanMaxMarks = cleanText(maxMarks);
        String formattedDate = formatDisplayDate(date);
        String cleanSession = cleanText(session);

        String deptSemLine = "";
        if (!cleanDept.isEmpty() && !cleanYearSem.isEmpty()) {
            deptSemLine = cleanDept + " — " + cleanYearSem;
        } else if (!cleanDept.isEmpty()) {
            deptSemLine = cleanDept;
        } else if (!cleanYearSem.isEmpty()) {
            deptSemLine = cleanYearSem;
        }

        String dateValue = !formattedDate.isEmpty()
                ? (cleanSession.isEmpty() ? formattedDate : formattedDate + " (" + cleanSession + ")")
                : (!cleanSession.isEmpty() ? cleanSession : "—");

        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"nx-paper-header\" data-block=\"header\" spellcheck=\"false\">");

        // Top-left corner: 26mm logo aligned flush with table left edge & top of Reg. No.
        if (!logoUrl.isEmpty()) {
            sb.append("<div class=\"nx-hdr-logo-corner\">")
                    .append("<img class=\"nx-hdr-logo\" src=\"").append(escapeHtml(logoUrl)).append("\" alt=\"Institution Logo\" />")
                    .append("</div>");
        }

        // Top right: Reg. No. boxes & single bordered Question Paper Code box
        sb.append("<div class=\"nx-hdr-top-meta\">");
        sb.append("<div class=\"nx-hdr-boxes-col\">");
        sb.append("<div class=\"nx-hdr-box-row\"><span class=\"nx-hdr-box-lbl\">Reg. No. :</span><span class=\"nx-hdr-boxes\">");
        for (int i = 0; i < rollBoxes; i++) {
            sb.append("<span class=\"nx-char-box\"></span>");
        }
        sb.append("</span></div>");

        if (!cleanQp.isEmpty()) {
            sb.append("<div class=\"nx-hdr-box-row\"><span class=\"nx-hdr-box-lbl\">Question Paper Code :</span><span class=\"nx-hdr-qp-box\">")
                    .append(escapeHtml(cleanQp))
                    .append("</span></div>");
        }
        sb.append("</div></div>");

        // Centered full-width college block (with symmetric side clearance so it never overlaps top-left logo)
        sb.append("<div class=\"nx-hdr-center\">");
        sb.append("<div class=\"nx-hdr-inst\">").append(escapeHtml(instName)).append("</div>");
        if (!affText.isEmpty()) {
            sb.append("<div class=\"nx-hdr-aff\">").append(escapeHtml(affText)).append("</div>");
        }
        sb.append("<div class=\"nx-hdr-exam\">").append(escapeHtml(degTitle))
                .append(!cleanExamType.isEmpty() ? ", " + escapeHtml(cleanExamType) : "")
                .append("</div>");
        if (!deptSemLine.isEmpty()) {
            sb.append("<div class=\"nx-hdr-dept\">").append(escapeHtml(deptSemLine)).append("</div>");
        }
        if (!cleanSubject.isEmpty()) {
            sb.append("<div class=\"nx-hdr-subj\">").append(escapeHtml(cleanSubject)).append("</div>");
        }
        sb.append("<div class=\"nx-hdr-reg\">(Regulations 2021)")
                .append(!cleanAcademicYear.isEmpty() ? " · Academic Year " + escapeHtml(cleanAcademicYear) : "")
                .append("</div>");
        sb.append("</div>");

        // Three-column bar: Date (left), Time (center), Maximum (right)
        sb.append("<div class=\"nx-hdr-meta-line\">");
        sb.append("<span class=\"nx-hdr-meta-left\">Date : ").append(escapeHtml(dateValue)).append("</span>");
        sb.append("<span class=\"nx-hdr-meta-center\">Time : ").append(!cleanDuration.isEmpty() ? escapeHtml(cleanDuration) : "Three Hours").append("</span>");
        sb.append("<span class=\"nx-hdr-meta-right\">Maximum : ").append(!cleanMaxMarks.isEmpty() ? escapeHtml(cleanMaxMarks) : "100").append(" Marks</span>");
        sb.append("</div>");
        sb.append("<div class=\"nx-hdr-ans-all\">Answer ALL questions.</div>");
        sb.append("</div>");

        return sb.toString();
    }

    private String cleanText(String val) {
        if (val == null) return "";
        String t = val.trim();
        if (t.isEmpty() || "null".equalsIgnoreCase(t) || "undefined".equalsIgnoreCase(t)) {
            return "";
        }
        return t;
    }

    private String formatDisplayDate(String rawDate) {
        String clean = cleanText(rawDate);
        if (clean.isEmpty()) return "";
        Matcher iso = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$").matcher(clean);
        if (iso.matches()) {
            return iso.group(3) + "-" + iso.group(2) + "-" + iso.group(1);
        }
        return clean;
    }

    /**
     * Renders a single part ("A", "B", or "C") from validated GeneratedSlotResult items.
     * Every table row carries data-slot="<id>" and data-slot-group="Q<num>".
     */
    public String renderPartHtmlFromSlots(ExamPlan plan, List<GeneratedSlotResult> slotResults, String part) {
        StringBuilder html = new StringBuilder();
        html.append("<table class=\"nx-exam-table\" border=\"1\" cellpadding=\"5\" cellspacing=\"0\">");
        html.append("<colgroup>")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:64%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("</colgroup>");
        html.append("<tbody>");

        if ("A".equalsIgnoreCase(part) || "Q".equalsIgnoreCase(part)) {
            html.append("<tr data-row-kind=\"col-header\">")
                    .append("<th>Q.No</th>")
                    .append("<th>Question</th>")
                    .append("<th>CO</th>")
                    .append("<th>K</th>")
                    .append("<th>Marks</th>")
                    .append("</tr>");
            boolean isQuiz = "Q".equalsIgnoreCase(part);
            long count = slotResults.stream()
                    .filter(r -> r.slot != null && part.equalsIgnoreCase(r.slot.part))
                    .count();
            String headingText = isQuiz
                    ? ("QUIZ (MCQ) - (" + count + " x 1 = " + count + " marks)")
                    : "PART A - (10 x 2 = 20 marks)";
            html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">")
                    .append(headingText)
                    .append("</td></tr>");
            for (GeneratedSlotResult res : slotResults) {
                if (res.slot == null || !part.equalsIgnoreCase(res.slot.part)) continue;
                String grp = resolveSlotGroup(res.slot.id, res.slot.qNo);
                html.append("<tr data-slot=\"").append(escapeHtml(res.slot.id)).append("\" data-slot-group=\"").append(escapeHtml(grp)).append("\">")
                        .append("<td>").append(escapeHtml(res.slot.qNo)).append("</td>")
                        .append("<td>").append(renderSlotQuestionHtml(res.content, res.slot.id, plan != null ? plan.paperLanguage : "EN")).append("</td>")
                        .append("<td>").append(escapeHtml(res.slot.co)).append("</td>")
                        .append("<td>").append(escapeHtml(res.slot.bloomLevel)).append("</td>")
                        .append("<td>").append(res.slot.marks).append("</td>")
                        .append("</tr>");
            }
        } else {
            int pMarks = (plan != null && plan.pattern == 1 && "B".equalsIgnoreCase(part)) ? 16 : ("C".equalsIgnoreCase(part) ? 15 : 13);
            if ("B".equalsIgnoreCase(part)) {
                html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">PART B - (5 x ")
                        .append(pMarks).append(" = ").append(5 * pMarks).append(" marks)</td></tr>");
            } else if ("C".equalsIgnoreCase(part)) {
                html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">PART C - (1 x 15 = 15 marks)</td></tr>");
            }
            // Note: "MAIN" (Engineering Graphics 5x20) has NO Part A/B/C heading rows per blueprint rules.

            Map<String, List<GeneratedSlotResult>> byPair = new LinkedHashMap<>();
            for (GeneratedSlotResult res : slotResults) {
                if (res.slot == null || !part.equalsIgnoreCase(res.slot.part)) continue;
                String key = res.slot.pairId != null ? res.slot.pairId : res.slot.id;
                byPair.computeIfAbsent(key, k -> new ArrayList<>()).add(res);
            }

            for (Map.Entry<String, List<GeneratedSlotResult>> entry : byPair.entrySet()) {
                List<GeneratedSlotResult> pair = entry.getValue();
                GeneratedSlotResult aRes = pair.stream().filter(r -> "a".equalsIgnoreCase(r.slot.choice)).findFirst().orElse(pair.get(0));
                GeneratedSlotResult bRes = pair.stream().filter(r -> "b".equalsIgnoreCase(r.slot.choice)).findFirst().orElse(null);
                String grp = resolveSlotGroup(aRes.slot.id, aRes.slot.qNo);

                if (bRes != null) {
                    String langCode = plan != null ? plan.paperLanguage : "EN";
                    boolean isMainEg = "MAIN".equalsIgnoreCase(part);
                    String aMarksOpt = isMainEg && (aRes.content == null || aRes.content.subparts == null || aRes.content.subparts.isEmpty())
                            ? (" <span class=\"nx-eg-choice-marks\">(" + aRes.slot.marks + ")</span>") : "";
                    String bMarksOpt = isMainEg && (bRes.content == null || bRes.content.subparts == null || bRes.content.subparts.isEmpty())
                            ? (" <span class=\"nx-eg-choice-marks\">(" + bRes.slot.marks + ")</span>") : "";
                    String aCellHtml = renderSlotQuestionHtml(aRes.content, aRes.slot.id, langCode) + aMarksOpt;
                    String bCellHtml = renderSlotQuestionHtml(bRes.content, bRes.slot.id, langCode) + bMarksOpt;
                    if (isMainEg && !aMarksOpt.isEmpty()) {
                        aCellHtml = "<div class=\"nx-eg-choice-wrap\">" + renderSlotQuestionHtml(aRes.content, aRes.slot.id, langCode)
                                + "<span class=\"nx-eg-choice-marks\" aria-hidden=\"true\">(" + aRes.slot.marks + ")</span></div>";
                    }
                    if (isMainEg && !bMarksOpt.isEmpty()) {
                        bCellHtml = "<div class=\"nx-eg-choice-wrap\">" + renderSlotQuestionHtml(bRes.content, bRes.slot.id, langCode)
                                + "<span class=\"nx-eg-choice-marks\" aria-hidden=\"true\">(" + bRes.slot.marks + ")</span></div>";
                    }
                    html.append("<tr data-slot=\"").append(escapeHtml(aRes.slot.id)).append("\" data-slot-group=\"").append(escapeHtml(grp)).append("\" data-slot-role=\"a\">")
                            .append("<td>").append(escapeHtml(aRes.slot.qNo)).append("</td>")
                            .append("<td>").append(aCellHtml).append("</td>")
                            .append("<td rowspan=\"3\">").append(escapeHtml(aRes.slot.co)).append("</td>")
                            .append("<td rowspan=\"3\">").append(escapeHtml(aRes.slot.bloomLevel)).append("</td>")
                            .append("<td rowspan=\"3\">").append(aRes.slot.marks).append("</td>")
                            .append("</tr>");

                    html.append("<tr data-slot=\"").append(escapeHtml(entry.getKey())).append("-or\" data-slot-group=\"").append(escapeHtml(grp)).append("\" data-slot-role=\"or\">")
                            .append("<td colspan=\"2\" class=\"nx-or-cell\">Or</td>")
                            .append("</tr>");

                    html.append("<tr data-slot=\"").append(escapeHtml(bRes.slot.id)).append("\" data-slot-group=\"").append(escapeHtml(grp)).append("\" data-slot-role=\"b\">")
                            .append("<td>(b)</td>")
                            .append("<td>").append(bCellHtml).append("</td>")
                            .append("</tr>");
                } else {
                    String langCode = plan != null ? plan.paperLanguage : "EN";
                    html.append("<tr data-slot=\"").append(escapeHtml(aRes.slot.id)).append("\" data-slot-group=\"").append(escapeHtml(grp)).append("\">")
                            .append("<td>").append(escapeHtml(aRes.slot.qNo)).append("</td>")
                            .append("<td>").append(renderSlotQuestionHtml(aRes.content, aRes.slot.id, langCode)).append("</td>")
                            .append("<td>").append(escapeHtml(aRes.slot.co)).append("</td>")
                            .append("<td>").append(escapeHtml(aRes.slot.bloomLevel)).append("</td>")
                            .append("<td>").append(aRes.slot.marks).append("</td>")
                            .append("</tr>");
                }
            }
        }

        html.append("</tbody></table>");
        return html.toString();
    }

    /**
     * Renders a complete question paper body table across Parts A, B, and (for Pattern 2) C.
     */
    public String renderPaperHtmlFromSlots(ExamPlan plan, List<GeneratedSlotResult> allResults) {
        StringBuilder body = new StringBuilder();
        body.append("<table class=\"nx-exam-table\" border=\"1\" cellpadding=\"5\" cellspacing=\"0\">");
        body.append("<colgroup>")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:64%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("<col style=\"width:9%;\" />")
                .append("</colgroup><tbody>");
        body.append("<tr data-row-kind=\"col-header\" spellcheck=\"false\">")
                .append("<th>Q.No</th>")
                .append("<th>Question</th>")
                .append("<th>CO</th>")
                .append("<th>K</th>")
                .append("<th>Marks</th>")
                .append("</tr>");

        for (String p : List.of("Q", "MAIN", "A", "B", "C")) {
            List<GeneratedSlotResult> partItems = allResults.stream()
                    .filter(r -> r.slot != null && p.equalsIgnoreCase(r.slot.part))
                    .toList();
            if (partItems.isEmpty()) continue;

            String partHtml = renderPartHtmlFromSlots(plan, partItems, p);
            String inner = partHtml
                    .replaceFirst("(?s)^.*?<tbody>", "")
                    .replaceFirst("(?s)</tbody>\\s*</table>\\s*$", "")
                    .replaceFirst("(?s)<tr[^>]*data-row-kind=\"col-header\"[^>]*>.*?</tr>", "");
            body.append(inner);
        }

        body.append("</tbody></table>");
        return body.toString();
    }

    private String resolveSlotGroup(String slotId, String qNo) {
        if (slotId != null) {
            Matcher m = Pattern.compile("^[ABCQM](\\d+)", Pattern.CASE_INSENSITIVE).matcher(slotId.trim());
            if (m.find()) return "Q" + m.group(1);
        }
        if (qNo != null) {
            Matcher m = Pattern.compile("(\\d+)").matcher(qNo);
            if (m.find()) return "Q" + m.group(1);
        }
        return slotId != null ? slotId : "Q";
    }

    public String renderSlotQuestionHtml(SlotContent content) {
        return renderSlotQuestionHtml(content, "", "EN");
    }

    public String renderSlotQuestionHtml(SlotContent content, String slotId) {
        return renderSlotQuestionHtml(content, slotId, "EN");
    }

    public String renderSlotQuestionHtml(SlotContent content, String slotId, String paperLanguage) {
        if (content == null) return "";
        String lang = paperLanguage != null ? paperLanguage.trim().toUpperCase(Locale.ROOT) : "EN";
        boolean isTaOnly = "TA".equals(lang);
        boolean isBilingual = "BILINGUAL".equals(lang);
        StringBuilder sb = new StringBuilder();

        if (content.options != null && !content.options.isEmpty()) {
            String optsJson = serializeOptionsJson(content.options);
            String displayStem = isTaOnly && content.stemTa != null && !content.stemTa.isBlank()
                    ? content.stemTa.trim()
                    : (content.stem != null ? content.stem.trim() : "");
            sb.append("<div class=\"nx-mcq-block\" data-type=\"mcq-block\"")
                    .append(" data-slot=\"").append(escapeHtml(slotId != null ? slotId : "")).append("\"")
                    .append(" data-stem=\"").append(escapeHtml(displayStem)).append("\"")
                    .append(" data-en-stem=\"").append(escapeHtml(content.stem != null ? content.stem.trim() : "")).append("\"")
                    .append(" data-ta-stem=\"").append(escapeHtml(content.stemTa != null ? content.stemTa.trim() : "")).append("\"")
                    .append(" data-paper-language=\"").append(escapeHtml(lang)).append("\"")
                    .append(" data-correct-label=\"").append(escapeHtml(content.correctLabel != null ? content.correctLabel : "")).append("\"")
                    .append(" data-explanation=\"").append(escapeHtml(content.explanation != null ? content.explanation : "")).append("\"")
                    .append(" data-options-json=\"").append(escapeHtml(optsJson)).append("\">");
            sb.append("<div class=\"nx-mcq-stem").append(isTaOnly ? " nx-ta-text" : "").append("\"")
                    .append(isTaOnly ? " lang=\"ta\"" : "").append(">")
                    .append(escapeHtml(displayStem)).append("</div>");
            if (isBilingual && content.stemTa != null && !content.stemTa.isBlank()) {
                sb.append("<div class=\"nx-ta-line\" lang=\"ta\">").append(escapeHtml(content.stemTa.trim())).append("</div>");
            }
            sb.append("<div class=\"nx-mcq-options\">");
            for (McqOption opt : content.options) {
                if (opt == null) continue;
                String optText = isTaOnly && opt.textTa != null && !opt.textTa.isBlank()
                        ? opt.textTa.trim()
                        : (opt.text != null ? opt.text.trim() : "");
                sb.append("<div class=\"nx-mcq-option\" data-label=\"").append(escapeHtml(opt.label)).append("\">")
                        .append("<span class=\"nx-mcq-opt-label\">(").append(escapeHtml(opt.label)).append(")</span> ")
                        .append("<span class=\"nx-mcq-opt-text").append(isTaOnly ? " nx-ta-text" : "").append("\"")
                        .append(isTaOnly ? " lang=\"ta\"" : "").append(">").append(escapeHtml(optText)).append("</span>");
                if (isBilingual && opt.textTa != null && !opt.textTa.isBlank()) {
                    sb.append("<div class=\"nx-ta-line\" lang=\"ta\">").append(escapeHtml(opt.textTa.trim())).append("</div>");
                }
                sb.append("</div>");
            }
            sb.append("</div></div>");
            return sb.toString();
        }
        boolean hasSubparts = content.subparts != null && !content.subparts.isEmpty();

        if (!hasSubparts && content.stem != null && !content.stem.isBlank()) {
            String stemEn = content.stem.trim();
            String stemTa = content.stemTa != null ? content.stemTa.trim() : "";
            if (isTaOnly && !stemTa.isBlank()) {
                sb.append("<p class=\"nx-ta-text\" lang=\"ta\" data-en-text=\"").append(escapeHtml(stemEn)).append("\">")
                        .append(escapeHtml(stemTa)).append("</p>");
            } else {
                sb.append("<p>").append(escapeHtml(stemEn)).append("</p>");
                if (isBilingual && !stemTa.isBlank()) {
                    sb.append("<p class=\"nx-ta-line\" lang=\"ta\">").append(escapeHtml(stemTa)).append("</p>");
                }
            }
        }
        if (content.templateId != null && !content.templateId.isBlank()) {
            sb.append("<div class=\"nx-editor-only nx-template-tag\" data-editor-only=\"true\" contenteditable=\"false\">")
                    .append("Template: ").append(escapeHtml(content.templateId))
                    .append(content.problemType != null ? (" · " + escapeHtml(content.problemType)) : "")
                    .append(content.seed != null ? (" · Seed " + content.seed) : "")
                    .append("</div>");
        }
        if (content.figure != null && content.figure.figureId != null) {
            String fId = String.valueOf(content.figure.figureId);
            String fSrc = "http://localhost:8080/api/figures/" + fId + "/image";
            String fCap = content.figure.caption != null ? content.figure.caption.trim() : "";
            String fSize = content.figure.widthSize != null ? content.figure.widthSize : "M";
            int fPct = content.figure.widthPercent != null ? content.figure.widthPercent : 65;
            String fAlign = content.figure.alignment != null ? content.figure.alignment : "center";
            sb.append("<figure class=\"nx-figure-block\" data-type=\"figure-block\"")
                    .append(" data-figure-id=\"").append(escapeHtml(fId)).append("\"")
                    .append(" data-src=\"/api/figures/").append(escapeHtml(fId)).append("/image\"")
                    .append(" data-caption=\"").append(escapeHtml(fCap)).append("\"")
                    .append(" data-width-size=\"").append(escapeHtml(fSize)).append("\"")
                    .append(" data-width-percent=\"").append(fPct).append("\"")
                    .append(" data-alignment=\"").append(escapeHtml(fAlign)).append("\"")
                    .append(" data-facts-confirmed=\"true\"")
                    .append(" data-generated=\"").append(content.figure.generated ? "true" : "false").append("\"")
                    .append(" data-verified-by-faculty=\"").append(content.figure.verifiedByFaculty ? "true" : "false").append("\"")
                    .append(" style=\"text-align:").append(escapeHtml(fAlign)).append(";\">")
                    .append("<img class=\"nx-figure-img\" src=\"").append(escapeHtml(fSrc))
                    .append("\" alt=\"").append(escapeHtml(fCap.isEmpty() ? "Figure" : fCap))
                    .append("\" style=\"width:auto;max-width:").append(fPct).append("%;max-height:89mm;height:auto;object-fit:contain;background:transparent;\" />")
                    .append("<figcaption class=\"nx-figure-caption\">Fig. 1")
                    .append(fCap.isEmpty() ? "" : (" — " + escapeHtml(fCap)))
                    .append("</figcaption></figure>");
        }
        if (hasSubparts) {
            for (int i = 0; i < content.subparts.size(); i++) {
                SubpartItem sp = content.subparts.get(i);
                String romanCode = roman(i + 1);
                String lbl = "(" + romanCode + ")";
                String txtEn = sp.text != null ? sp.text.trim() : "";
                String txtTa = sp.textTa != null ? sp.textTa.trim() : "";
                String visibleTxt = (isTaOnly && !txtTa.isBlank()) ? txtTa : txtEn;
                sb.append("<div class=\"nx-subpart-row\" data-subpart=\"true\" data-label=\"").append(escapeHtml(romanCode))
                        .append("\" data-marks=\"").append(sp.marks)
                        .append("\" data-en-text=\"").append(escapeHtml(txtEn))
                        .append("\" data-ta-text=\"").append(escapeHtml(txtTa))
                        .append("\" data-text-align=\"left\" style=\"text-align:left;\">")
                        .append("<span class=\"nx-subpart-label\" data-subpart-label=\"true\">").append(escapeHtml(lbl)).append("</span>")
                        .append("<span class=\"nx-subpart-text").append(isTaOnly ? " nx-ta-text" : "").append("\" data-subpart-text=\"true\"")
                        .append(isTaOnly ? " lang=\"ta\"" : "").append(">").append(escapeHtml(visibleTxt)).append("</span>")
                        .append("<span class=\"nx-subpart-marks\" data-subpart-marks=\"true\">(").append(sp.marks).append(")</span>")
                        .append("</div>");
                if (isBilingual && !txtTa.isBlank()) {
                    sb.append("<p class=\"nx-ta-line\" lang=\"ta\">(").append(escapeHtml(romanCode)).append(") ")
                            .append(escapeHtml(txtTa)).append("</p>");
                }
            }
        }
        if (content.table != null && content.table.rows != null && !content.table.rows.isEmpty()) {
            sb.append("<table class=\"nx-slot-subtable\" border=\"1\" cellpadding=\"3\" cellspacing=\"0\"><tbody>");
            if (content.table.headers != null && !content.table.headers.isEmpty()) {
                sb.append("<tr>");
                for (int hIdx = 0; hIdx < content.table.headers.size(); hIdx++) {
                    String hEn = content.table.headers.get(hIdx);
                    String hTa = (content.table.headersTa != null && hIdx < content.table.headersTa.size())
                            ? content.table.headersTa.get(hIdx) : "";
                    sb.append("<th>");
                    if (isTaOnly && hTa != null && !hTa.isBlank()) {
                        sb.append("<span class=\"nx-ta-text\" lang=\"ta\">").append(escapeHtml(hTa)).append("</span>");
                    } else if (isBilingual && hTa != null && !hTa.isBlank()) {
                        sb.append(escapeHtml(hEn)).append("<br/><span class=\"nx-ta-line\" lang=\"ta\">")
                                .append(escapeHtml(hTa)).append("</span>");
                    } else {
                        sb.append(escapeHtml(hEn));
                    }
                    sb.append("</th>");
                }
                sb.append("</tr>");
            }
            for (List<String> row : content.table.rows) {
                sb.append("<tr>");
                for (String cell : row) {
                    sb.append("<td>").append(escapeHtml(cell)).append("</td>");
                }
                sb.append("</tr>");
            }
            sb.append("</tbody></table>");
        }
        return sb.toString();
    }

    private String serializeOptionsJson(List<McqOption> options) {
        if (options == null || options.isEmpty()) return "[]";
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(options);
        } catch (Exception e) {
            return "[]";
        }
    }

    private String roman(int n) {
        return switch (n) {
            case 1 -> "i";
            case 2 -> "ii";
            case 3 -> "iii";
            default -> String.valueOf(n);
        };
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public String buildHtmlTemplate(String examType, int patternType, String unitsStr, String part) {
        StringBuilder html = new StringBuilder();
        
        List<String> dynamicCos = extractCos(unitsStr);
        
        html.append("<table class=\"nx-exam-table\" border=\"1\" cellpadding=\"5\" cellspacing=\"0\">");
        html.append("<colgroup>");
        html.append("<col style=\"width: 9%;\" />");
        html.append("<col style=\"width: 64%;\" />");
        html.append("<col style=\"width: 9%;\" />");
        html.append("<col style=\"width: 9%;\" />");
        html.append("<col style=\"width: 9%;\" />");
        html.append("</colgroup><tbody>");
        
        if ("A".equalsIgnoreCase(part)) {
            html.append("<tr data-row-kind=\"col-header\">");
            html.append("<th>Q.No</th>");
            html.append("<th>Question</th>");
            html.append("<th>CO</th>");
            html.append("<th>K</th>");
            html.append("<th>Marks</th>");
            html.append("</tr>");
        }

        if ("A".equalsIgnoreCase(part)) {
            html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">PART A - (10 x 2 = 20 marks)</td></tr>");
            for (int i = 1; i <= 10; i++) {
                String co = dynamicCos.isEmpty() ? getPartACo(examType, i) : getDynamicCo(dynamicCos, i - 1, 10, "CO-ANY");
                html.append("<tr data-slot=\"A").append(i).append("\" data-slot-group=\"Q").append(i).append("\">");
                html.append("<td>").append(i).append("</td>");
                html.append("<td>[QUESTION_A_").append(i).append("]</td>");
                html.append("<td>").append(co).append("</td>");
                html.append("<td>[K_LEVEL]</td>");
                html.append("<td>2</td>");
                html.append("</tr>");
            }
        } else if ("B".equalsIgnoreCase(part)) {
            int partBTotal = (patternType == 1) ? (5 * 16) : (5 * 13);
            int partBQuestionMarks = (patternType == 1) ? 16 : 13;
            html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">PART B - (5 x ").append(partBQuestionMarks).append(" = ").append(partBTotal).append(" marks)</td></tr>");
            
            for (int i = 11; i <= 15; i++) {
                String co = dynamicCos.isEmpty() ? getPartBCo(examType, i) : getDynamicCo(dynamicCos, i - 11, 5, "CO-ANY");
                
                html.append("<tr data-slot=\"B").append(i).append("a\" data-slot-group=\"Q").append(i).append("\" data-slot-role=\"a\">");
                html.append("<td>").append(i).append(". (a)</td>");
                html.append("<td>[QUESTION_B_").append(i).append("_a]</td>");
                html.append("<td rowspan=\"3\">").append(co).append("</td>");
                html.append("<td rowspan=\"3\">[K_LEVEL]</td>");
                html.append("<td rowspan=\"3\">").append(partBQuestionMarks).append("</td>");
                html.append("</tr>");

                html.append("<tr data-slot=\"B").append(i).append("-or\" data-slot-group=\"Q").append(i).append("\" data-slot-role=\"or\">");
                html.append("<td colspan=\"2\" class=\"nx-or-cell\">Or</td>");
                html.append("</tr>");

                html.append("<tr data-slot=\"B").append(i).append("b\" data-slot-group=\"Q").append(i).append("\" data-slot-role=\"b\">");
                html.append("<td>(b)</td>");
                html.append("<td>[QUESTION_B_").append(i).append("_b]</td>");
                html.append("</tr>");
            }
        } else if ("C".equalsIgnoreCase(part) && patternType == 2) {
            String partCCo = dynamicCos.isEmpty() ? "CO1-CO5" : String.join("-", dynamicCos);
            html.append("<tr data-row-kind=\"part-heading\"><td colspan=\"5\" class=\"nx-part-heading\">PART C - (1 x 15 = 15 marks)</td></tr>");
            html.append("<tr data-slot=\"C16a\" data-slot-group=\"Q16\" data-slot-role=\"a\">");
            html.append("<td>16. (a)</td>");
            html.append("<td>[QUESTION_C_16_a]</td>");
            html.append("<td rowspan=\"3\">").append(partCCo).append("</td>");
            html.append("<td rowspan=\"3\">[K_LEVEL]</td>");
            html.append("<td rowspan=\"3\">15</td>");
            html.append("</tr>");
            html.append("<tr data-slot=\"C16-or\" data-slot-group=\"Q16\" data-slot-role=\"or\">");
            html.append("<td colspan=\"2\" class=\"nx-or-cell\">Or</td>");
            html.append("</tr>");
            html.append("<tr data-slot=\"C16b\" data-slot-group=\"Q16\" data-slot-role=\"b\">");
            html.append("<td>(b)</td>");
            html.append("<td>[QUESTION_C_16_b]</td>");
            html.append("</tr>");
        }

        html.append("</tbody></table>");
        
        return html.toString();
    }
    
    private List<String> extractCos(String unitsStr) {
        List<String> cos = new ArrayList<>();
        if (unitsStr == null || unitsStr.trim().isEmpty()) {
            return cos;
        }
        Matcher matcher = Pattern.compile("\\d+").matcher(unitsStr);
        while (matcher.find()) {
            int unitNum = Integer.parseInt(matcher.group());
            String co = "CO" + unitNum;
            if (!cos.contains(co)) {
                cos.add(co);
            }
        }
        Collections.sort(cos);
        return cos;
    }
    
    private String getDynamicCo(List<String> cos, int questionIndex, int totalQuestions, String fallback) {
        if (cos.isEmpty()) return fallback;
        int bucketSize = (int) Math.ceil((double) totalQuestions / cos.size());
        if (bucketSize == 0) bucketSize = 1;
        int index = questionIndex / bucketSize;
        if (index >= cos.size()) index = cos.size() - 1;
        return cos.get(index);
    }
    
    private String getPartACo(String examType, int questionNo) {
        if ("CAT-1".equalsIgnoreCase(examType)) {
            if (questionNo >= 1 && questionNo <= 4) return "CO1";
            if (questionNo >= 5 && questionNo <= 8) return "CO2";
            if (questionNo >= 9 && questionNo <= 10) return "CO3";
        } else if ("CAT-2".equalsIgnoreCase(examType)) {
            if (questionNo >= 1 && questionNo <= 4) return "CO3";
            if (questionNo >= 5 && questionNo <= 8) return "CO4";
            if (questionNo >= 9 && questionNo <= 10) return "CO5";
        } else if ("END_SEM".equalsIgnoreCase(examType)) {
            if (questionNo <= 2) return "CO1";
            if (questionNo <= 4) return "CO2";
            if (questionNo <= 6) return "CO3";
            if (questionNo <= 8) return "CO4";
            return "CO5";
        }
        return "CO-ANY";
    }

    private String getPartBCo(String examType, int questionNo) {
        if ("CAT-1".equalsIgnoreCase(examType)) {
            if (questionNo == 11 || questionNo == 12) return "CO1";
            if (questionNo == 13 || questionNo == 14) return "CO2";
            if (questionNo == 15) return "CO3";
        } else if ("CAT-2".equalsIgnoreCase(examType)) {
            if (questionNo == 11 || questionNo == 12) return "CO3";
            if (questionNo == 13 || questionNo == 14) return "CO4";
            if (questionNo == 15) return "CO5";
        } else if ("END_SEM".equalsIgnoreCase(examType)) {
            if (questionNo == 11) return "CO1";
            if (questionNo == 12) return "CO2";
            if (questionNo == 13) return "CO3";
            if (questionNo == 14) return "CO4";
            if (questionNo == 15) return "CO5";
        }
        return "CO-ANY";
    }
}
