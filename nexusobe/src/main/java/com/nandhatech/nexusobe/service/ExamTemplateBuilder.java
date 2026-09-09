package com.nandhatech.nexusobe.service;

import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ExamTemplateBuilder {

    public String buildHtmlTemplate(String examType, int patternType, String unitsStr, String part) {
        StringBuilder html = new StringBuilder();
        
        List<String> dynamicCos = extractCos(unitsStr);
        
        html.append("<table border=\"1\" cellpadding=\"5\" cellspacing=\"0\" style=\"width:100%; border-collapse: collapse; font-family: 'Times New Roman', Times, serif;\">");
        
        // Header Row (Only include if requested part is A or we want to just provide structure)
        if ("A".equalsIgnoreCase(part)) {
            html.append("<tr>");
            html.append("<th style=\"width: 5%;\">Q.No</th>");
            html.append("<th style=\"width: 65%;\">Questions</th>");
            html.append("<th style=\"width: 10%;\">CO</th>");
            html.append("<th style=\"width: 10%;\">K1 - K6</th>");
            html.append("<th style=\"width: 10%;\">Marks</th>");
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
                html.append("<td style=\"text-align: center;\" rowspan=\"2\">").append(i).append(". (a)</td>");
                html.append("<td>[QUESTION_B_").append(i).append("_a]</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"2\">").append(co).append("</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"2\">[K_LEVEL]</td>");
                html.append("<td style=\"text-align: center;\" rowspan=\"2\">").append(partBQuestionMarks).append("</td>");
                html.append("</tr>");
                
                // Sub-question (b)
                html.append("<tr>");
                html.append("<td><div style=\"text-align: center; font-weight: bold;\">(OR)</div><br/>(b) [QUESTION_B_").append(i).append("_b]</td>");
                html.append("</tr>");
            }
        } else if ("C".equalsIgnoreCase(part) && patternType == 2) {
            // PART C (Only for Pattern 2)
            String partCCo = dynamicCos.isEmpty() ? "CO1-CO5" : String.join("-", dynamicCos);
            html.append("<tr><td colspan=\"5\" style=\"text-align: center; font-weight: bold;\">PART C (1 x 15 = 15 Marks)</td></tr>");
            html.append("<tr>");
            html.append("<td style=\"text-align: center;\">16. (a)</td>");
            html.append("<td>[QUESTION_C_16_a]</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"2\">").append(partCCo).append("</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"2\">[K_LEVEL]</td>");
            html.append("<td style=\"text-align: center;\" rowspan=\"2\">15</td>");
            html.append("</tr>");
            html.append("<tr>");
            html.append("<td style=\"text-align: center;\">(b)</td>");
            html.append("<td><div style=\"text-align: center; font-weight: bold;\">(OR)</div><br/>[QUESTION_C_16_b]</td>");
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
