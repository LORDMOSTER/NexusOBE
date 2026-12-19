package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.InstitutionSettings;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExamTemplateBuilder {

    public String buildExamHeaderHtml(InstitutionSettings settings, String examType, String department, String subject, String academicYear, String date, String qpCode, String yearSem, String maxMarks, String duration) {
        return buildExamHeaderHtml(settings, null, examType, department, subject, academicYear, date, qpCode, yearSem, maxMarks, duration);
    }

    public String buildExamHeaderHtml(InstitutionSettings settings, String degreeExamTitle, String examType, String department, String subject, String academicYear, String date, String qpCode, String yearSem, String maxMarks, String duration) {
        String instName = (settings != null && settings.getInstitutionName() != null && !settings.getInstitutionName().trim().isEmpty())
                ? settings.getInstitutionName().trim() : "NANDHA COLLEGE OF TECHNOLOGY (AUTONOMOUS)";
        String affText = (settings != null && settings.getAffiliationText() != null && !settings.getAffiliationText().trim().isEmpty())
                ? settings.getAffiliationText().trim() : "(Approved by AICTE, New Delhi | Affiliated to Anna University)";
        String logoUrl = (settings != null && settings.getLogoUrl() != null) ? settings.getLogoUrl().trim() : "";
        int rollBoxes = (settings != null && settings.getRollNoBoxes() != null) ? Math.max(1, Math.min(15, settings.getRollNoBoxes())) : 13;
        int qpBoxes = (settings != null && settings.getQpCodeBoxes() != null) ? Math.max(1, Math.min(7, settings.getQpCodeBoxes())) : 5;

        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"border: 1.5px solid black; padding: 24px 28px; background: white; color: black; margin-bottom: 20px; font-family: 'Times New Roman', serif; box-sizing: border-box;\">");
        
        // Top section with logo on absolute left (80px, 80px, object-fit contain) and centered title
        sb.append("<div style=\"position: relative; display: flex; align-items: center; justify-content: center; min-height: 85px; margin-bottom: 14px; border-bottom: 1.5px solid black; padding-bottom: 12px;\">");
        if (!logoUrl.isEmpty()) {
            sb.append("<div style=\"position: absolute; left: 0; top: 50%; transform: translateY(-50%); width: 80px; height: 80px; display: flex; align-items: center; justify-content: center;\">");
            sb.append("<img src=\"").append(logoUrl).append("\" alt=\"Logo\" style=\"width: 80px; height: 80px; object-fit: contain;\" />");
            sb.append("</div>");
        }
        sb.append("<div style=\"text-align: center; width: 100%; padding-left: ").append(!logoUrl.isEmpty() ? "90px" : "0").append("; padding-right: ").append(!logoUrl.isEmpty() ? "90px" : "0").append("; box-sizing: border-box;\">");
        sb.append("<h1 style=\"font-size: 16px; font-weight: bold; margin: 0 0 4px 0; text-transform: uppercase; letter-spacing: 0.02em;\">").append(instName).append("</h1>");
        sb.append("<p style=\"font-size: 12px; margin: 2px 0 0 0; font-style: italic;\">").append(affText).append("</p>");
        if (degreeExamTitle != null && !degreeExamTitle.trim().isEmpty()) {
            sb.append("<div style=\"margin-top: 5px; font-size: 13px; font-weight: bold;\">").append(degreeExamTitle.trim()).append("</div>");
        }
        sb.append("</div></div>");

        // Metadata grid (2 columns)
        sb.append("<div style=\"display: grid; grid-template-columns: 1.12fr 0.88fr; gap: 1.25rem; font-size: 11.5px; font-weight: bold; color: black;\">");
        
        // Left Column
        sb.append("<div style=\"display: flex; flex-direction: column; gap: 0.6rem;\">");
        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 105px;\">REGISTER No. :</span>");
        sb.append("<div style=\"display: flex; gap: 2px; margin-left: auto;\">");
        String rollBoxW = rollBoxes > 12 ? "13px" : "15px";
        for (int i = 0; i < rollBoxes; i++) {
            sb.append("<div style=\"width: ").append(rollBoxW).append("; height: 22px; border: 1px solid black; box-sizing: border-box;\"></div>");
        }
        sb.append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 105px;\">ACADEMIC YEAR :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(academicYear != null ? academicYear : "").append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 105px;\">EXAM TYPE :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(examType != null ? examType : "").append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 105px;\">DEPARTMENT :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(department != null ? department : "").append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 105px;\">DATE :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(date != null ? date : "").append("</div></div>");
        sb.append("</div>");

        // Right Column
        sb.append("<div style=\"display: flex; flex-direction: column; gap: 0.6rem;\">");
        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 160px;\">QUESTION PAPER CODE :</span>");
        sb.append("<div style=\"display: flex; gap: 2px; margin-left: auto;\">");
        String qpBoxW = qpBoxes > 5 ? "13px" : "15px";
        for (int i = 0; i < qpBoxes; i++) {
            sb.append("<div style=\"width: ").append(qpBoxW).append("; height: 22px; border: 1px solid black; box-sizing: border-box;\"></div>");
        }
        sb.append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 160px;\">YEAR / SEM :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(yearSem != null ? yearSem : "").append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 160px;\">MAX MARKS :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(maxMarks != null ? maxMarks : "").append("</div></div>");

        sb.append("<div style=\"display: flex; align-items: center; justify-content: space-between; height: 24px;\">");
        sb.append("<span style=\"white-space: nowrap; margin-right: 6px; min-width: 160px;\">DURATION :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; text-align: center; line-height: 20px;\">").append(duration != null ? duration : "").append("</div></div>");
        sb.append("</div></div>");

        // Subject row
        sb.append("<div style=\"margin-top: 12px; border-top: 1px solid black; padding-top: 8px; display: flex; align-items: center; gap: 10px; font-size: 11.5px; font-weight: bold;\">");
        sb.append("<span style=\"white-space: nowrap;\">SUBJECT CODE &amp; NAME :</span>");
        sb.append("<div style=\"flex: 1; height: 22px; border: 1px solid black; box-sizing: border-box; padding: 2px 8px; line-height: 18px;\">").append(subject != null ? subject : "").append("</div>");
        sb.append("</div></div>");

        return sb.toString();
    }

    public String buildHtmlTemplate(String examType, int patternType, String unitsStr, String part) {
        StringBuilder html = new StringBuilder();
        
        List<String> dynamicCos = extractCos(unitsStr);
        
        html.append("<table border=\"1\" cellpadding=\"5\" cellspacing=\"0\" style=\"width:100%; border-collapse: collapse; table-layout: fixed; font-family: 'Times New Roman', Times, serif;\">");
        html.append("<colgroup>");
        html.append("<col style=\"width: 8%;\" />");
        html.append("<col style=\"width: 62%;\" />");
        html.append("<col style=\"width: 10%;\" />");
        html.append("<col style=\"width: 10%;\" />");
        html.append("<col style=\"width: 10%;\" />");
        html.append("</colgroup>");
        
        // Header Row (Only include if requested part is A or we want to just provide structure)
        if ("A".equalsIgnoreCase(part)) {
            html.append("<tr>");
            html.append("<th style=\"width: 8%; text-align: center;\">Q.No</th>");
            html.append("<th style=\"width: 62%; text-align: left;\">Questions</th>");
            html.append("<th style=\"width: 10%; text-align: center;\">CO</th>");
            html.append("<th style=\"width: 10%; text-align: center;\">Bloom</th>");
            html.append("<th style=\"width: 10%; text-align: center;\">Marks</th>");
            html.append("</tr>");
        }

        if ("A".equalsIgnoreCase(part)) {
            // PART A
            html.append("<tr><td colspan=\"5\" style=\"text-align: center; font-weight: bold;\">PART A (10 x 2 = 20 Marks)</td></tr>");
            for (int i = 1; i <= 10; i++) {
                String co = dynamicCos.isEmpty() ? getPartACo(examType, i) : getDynamicCo(dynamicCos, i - 1, 10, "CO-ANY");
                html.append("<tr>");
                html.append("<td style=\"text-align: center;\">").append(i).append("</td>");
                html.append("<td>[QUESTION_A_").append(i).append("]</td>");
                html.append("<td style=\"text-align: center;\">").append(co).append("</td>");
                html.append("<td style=\"text-align: center;\">[K_LEVEL]</td>");
                html.append("<td style=\"text-align: center;\">2</td>");
                html.append("</tr>");
            }
        } else if ("B".equalsIgnoreCase(part)) {
            // PART B
            int partBTotal = (patternType == 1) ? (5 * 16) : (5 * 13);
            int partBQuestionMarks = (patternType == 1) ? 16 : 13;
            html.append("<tr><td colspan=\"5\" style=\"text-align: center; font-weight: bold;\">PART B (5 x ").append(partBQuestionMarks).append(" = ").append(partBTotal).append(" Marks)</td></tr>");
            
            for (int i = 11; i <= 15; i++) {
                String co = dynamicCos.isEmpty() ? getPartBCo(examType, i) : getDynamicCo(dynamicCos, i - 11, 5, "CO-ANY");
                
                // Sub-question (a)
                html.append("<tr>");
                html.append("<td style=\"text-align: center;\">").append(i).append(". (a)</td>");
                html.append("<td>[QUESTION_B_").append(i).append("_a]</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"3\">").append(co).append("</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"3\">[K_LEVEL]</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"3\">").append(partBQuestionMarks).append("</td>");
                html.append("</tr>");

                // Separate (OR) box row
                html.append("<tr>");
                html.append("<td style=\"text-align: center;\"></td>");
                html.append("<td style=\"text-align: center; font-weight: bold;\">(OR)</td>");
                html.append("</tr>");

                // Sub-question (b)
                html.append("<tr>");
                html.append("<td style=\"text-align: center;\">").append(i).append(". (b)</td>");
                html.append("<td>[QUESTION_B_").append(i).append("_b]</td>");
                html.append("</tr>");
            }
        } else if ("C".equalsIgnoreCase(part) && patternType == 2) {
            // PART C (Only for Pattern 2)
            String partCCo = dynamicCos.isEmpty() ? "CO1-CO5" : String.join("-", dynamicCos);
            html.append("<tr><td colspan=\"5\" style=\"text-align: center; font-weight: bold;\">PART C (1 x 15 = 15 Marks)</td></tr>");
            html.append("<tr>");
            html.append("<td style=\"text-align: center;\">16. (a)</td>");
            html.append("<td>[QUESTION_C_16_a]</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"3\">").append(partCCo).append("</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"3\">[K_LEVEL]</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"3\">15</td>");
            html.append("</tr>");
            html.append("<tr>");
            html.append("<td style=\"text-align: center;\"></td>");
            html.append("<td style=\"text-align: center; font-weight: bold;\">(OR)</td>");
            html.append("</tr>");
            html.append("<tr>");
            html.append("<td style=\"text-align: center;\">16. (b)</td>");
            html.append("<td>[QUESTION_C_16_b]</td>");
            html.append("</tr>");
        }

        html.append("</table>");
        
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
