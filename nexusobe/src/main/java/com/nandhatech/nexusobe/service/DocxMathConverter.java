package com.nandhatech.nexusobe.service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts simple LaTeX math ($...$) into structured Word runs (superscripts, subscripts,
 * fractions a/b, Greek letters and operators in Unicode). Unsupported LaTeX expressions
 * stay as plain text inside $...$ and are collected in unconvertedFormulas.
 */
public final class DocxMathConverter {

    private static final Pattern MATH_SPAN = Pattern.compile("\\$([^$\\n]+?)\\$");
    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^\\d+(?:[.,]\\d+)?$");

    private static final Map<String, String> UNICODE_SYMBOLS = new LinkedHashMap<>();
    static {
        UNICODE_SYMBOLS.put("\\alpha", "α");
        UNICODE_SYMBOLS.put("\\beta", "β");
        UNICODE_SYMBOLS.put("\\gamma", "γ");
        UNICODE_SYMBOLS.put("\\delta", "δ");
        UNICODE_SYMBOLS.put("\\varepsilon", "ε");
        UNICODE_SYMBOLS.put("\\epsilon", "ε");
        UNICODE_SYMBOLS.put("\\zeta", "ζ");
        UNICODE_SYMBOLS.put("\\eta", "η");
        UNICODE_SYMBOLS.put("\\vartheta", "ϑ");
        UNICODE_SYMBOLS.put("\\theta", "θ");
        UNICODE_SYMBOLS.put("\\iota", "ι");
        UNICODE_SYMBOLS.put("\\kappa", "κ");
        UNICODE_SYMBOLS.put("\\lambda", "λ");
        UNICODE_SYMBOLS.put("\\mu", "μ");
        UNICODE_SYMBOLS.put("\\nu", "ν");
        UNICODE_SYMBOLS.put("\\xi", "ξ");
        UNICODE_SYMBOLS.put("\\pi", "π");
        UNICODE_SYMBOLS.put("\\rho", "ρ");
        UNICODE_SYMBOLS.put("\\sigma", "σ");
        UNICODE_SYMBOLS.put("\\tau", "τ");
        UNICODE_SYMBOLS.put("\\upsilon", "υ");
        UNICODE_SYMBOLS.put("\\varphi", "φ");
        UNICODE_SYMBOLS.put("\\phi", "φ");
        UNICODE_SYMBOLS.put("\\chi", "χ");
        UNICODE_SYMBOLS.put("\\psi", "ψ");
        UNICODE_SYMBOLS.put("\\omega", "ω");
        UNICODE_SYMBOLS.put("\\Gamma", "Γ");
        UNICODE_SYMBOLS.put("\\Delta", "Δ");
        UNICODE_SYMBOLS.put("\\Theta", "Θ");
        UNICODE_SYMBOLS.put("\\Lambda", "Λ");
        UNICODE_SYMBOLS.put("\\Xi", "Ξ");
        UNICODE_SYMBOLS.put("\\Pi", "Π");
        UNICODE_SYMBOLS.put("\\Sigma", "Σ");
        UNICODE_SYMBOLS.put("\\Upsilon", "Υ");
        UNICODE_SYMBOLS.put("\\Phi", "Φ");
        UNICODE_SYMBOLS.put("\\Psi", "Ψ");
        UNICODE_SYMBOLS.put("\\Omega", "Ω");
        UNICODE_SYMBOLS.put("\\times", "×");
        UNICODE_SYMBOLS.put("\\div", "÷");
        UNICODE_SYMBOLS.put("\\cdot", "·");
        UNICODE_SYMBOLS.put("\\pm", "±");
        UNICODE_SYMBOLS.put("\\mp", "∓");
        UNICODE_SYMBOLS.put("\\leq", "≤");
        UNICODE_SYMBOLS.put("\\le", "≤");
        UNICODE_SYMBOLS.put("\\geq", "≥");
        UNICODE_SYMBOLS.put("\\ge", "≥");
        UNICODE_SYMBOLS.put("\\neq", "≠");
        UNICODE_SYMBOLS.put("\\ne", "≠");
        UNICODE_SYMBOLS.put("\\approx", "≈");
        UNICODE_SYMBOLS.put("\\equiv", "≡");
        UNICODE_SYMBOLS.put("\\rightarrow", "→");
        UNICODE_SYMBOLS.put("\\to", "→");
        UNICODE_SYMBOLS.put("\\leftarrow", "←");
        UNICODE_SYMBOLS.put("\\Rightarrow", "⇒");
        UNICODE_SYMBOLS.put("\\infty", "∞");
        UNICODE_SYMBOLS.put("\\degree", "°");
        UNICODE_SYMBOLS.put("\\circ", "°");
        UNICODE_SYMBOLS.put("\\%", "%");
    }

    private DocxMathConverter() {}

    public enum ScriptMode {
        NORMAL,
        SUPERSCRIPT,
        SUBSCRIPT
    }

    public static class FormattedRun {
        public final String text;
        public final ScriptMode script;

        public FormattedRun(String text, ScriptMode script) {
            this.text = text;
            this.script = script;
        }
    }

    public static class ConversionResult {
        public final List<FormattedRun> runs = new ArrayList<>();
        public final List<String> unconvertedFormulas = new ArrayList<>();
    }

    public static ConversionResult convertTextWithMath(String input) {
        ConversionResult result = new ConversionResult();
        if (input == null || input.isEmpty()) return result;

        Matcher m = MATH_SPAN.matcher(input);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) {
                result.runs.add(new FormattedRun(input.substring(last, m.start()), ScriptMode.NORMAL));
            }
            String expr = m.group(1).trim();
            if (CURRENCY_PATTERN.matcher(expr).matches()) {
                result.runs.add(new FormattedRun(m.group(0), ScriptMode.NORMAL));
            } else {
                List<FormattedRun> converted = tryConvertExpression(expr);
                if (converted == null) {
                    String rawWithDollars = "$" + expr + "$";
                    result.runs.add(new FormattedRun(rawWithDollars, ScriptMode.NORMAL));
                    if (!result.unconvertedFormulas.contains(rawWithDollars)) {
                        result.unconvertedFormulas.add(rawWithDollars);
                    }
                } else {
                    result.runs.addAll(converted);
                }
            }
            last = m.end();
        }
        if (last < input.length()) {
            result.runs.add(new FormattedRun(input.substring(last), ScriptMode.NORMAL));
        }
        return result;
    }

    /**
     * Converts a single LaTeX expression (without surrounding $). Returns null if it
     * contains unsupported LaTeX macros that should fall back to literal $...$.
     */
    public static List<FormattedRun> tryConvertExpression(String expr) {
        if (expr == null || expr.isBlank()) return Collections.emptyList();
        String work = expr.trim();

        // Unsupported complex structures fall back to literal $...$ with warning
        if (work.contains("\\begin{") || work.contains("\\end{")
                || work.contains("\\int") || work.contains("\\sum")
                || work.contains("\\prod") || work.contains("\\lim")
                || work.contains("\\matrix") || work.contains("\\bmatrix")
                || work.contains("\\binom") || work.contains("\\overline")) {
            return null;
        }

        // Handle simple \frac{A}{B} -> A/B (wrapped cleanly if compound)
        work = replaceFractions(work);
        if (work == null) return null;

        // Handle \sqrt{X} -> √(X)
        work = replaceSqrts(work);
        if (work == null) return null;

        // Replace supported Unicode Greek & operator commands (longest names first)
        List<String> keys = new ArrayList<>(UNICODE_SYMBOLS.keySet());
        keys.sort((a, b) -> Integer.compare(b.length(), a.length()));
        for (String cmd : keys) {
            if (work.contains(cmd)) {
                work = Pattern.compile(Pattern.quote(cmd) + "(?![A-Za-z])").matcher(work)
                        .replaceAll(Matcher.quoteReplacement(UNICODE_SYMBOLS.get(cmd)));
            }
        }

        // Any remaining backslash LaTeX command is unsupported -> fall back to plain $...$
        if (Pattern.compile("\\\\[A-Za-z]+").matcher(work).find()) {
            return null;
        }

        // Split ^ and _ tokens into runs with SUPERSCRIPT / SUBSCRIPT formatting
        return parseScriptsToRuns(work);
    }

    private static String replaceFractions(String s) {
        String cur = s;
        int guard = 0;
        while (cur.contains("\\frac")) {
            if (++guard > 16) return null;
            int idx = cur.indexOf("\\frac");
            int pos = skipSpaces(cur, idx + 5);
            String num;
            if (pos < cur.length() && cur.charAt(pos) == '{') {
                int endNum = findMatchingBrace(cur, pos);
                if (endNum == -1) return null;
                num = cur.substring(pos + 1, endNum).trim();
                pos = skipSpaces(cur, endNum + 1);
            } else if (pos < cur.length()) {
                num = String.valueOf(cur.charAt(pos));
                pos = skipSpaces(cur, pos + 1);
            } else {
                return null;
            }
            String den;
            if (pos < cur.length() && cur.charAt(pos) == '{') {
                int endDen = findMatchingBrace(cur, pos);
                if (endDen == -1) return null;
                den = cur.substring(pos + 1, endDen).trim();
                pos = endDen + 1;
            } else if (pos < cur.length()) {
                den = String.valueOf(cur.charAt(pos));
                pos = pos + 1;
            } else {
                return null;
            }
            String numOut = needsParens(num) ? "(" + num + ")" : num;
            String denOut = needsParens(den) ? "(" + den + ")" : den;
            cur = cur.substring(0, idx) + numOut + "/" + denOut + cur.substring(pos);
        }
        return cur;
    }

    private static String replaceSqrts(String s) {
        String cur = s;
        int guard = 0;
        while (cur.contains("\\sqrt")) {
            if (++guard > 16) return null;
            int idx = cur.indexOf("\\sqrt");
            int pos = skipSpaces(cur, idx + 5);
            if (pos >= cur.length()) return null;
            if (cur.charAt(pos) == '{') {
                int end = findMatchingBrace(cur, pos);
                if (end == -1) return null;
                String inner = cur.substring(pos + 1, end).trim();
                cur = cur.substring(0, idx) + "√(" + inner + ")" + cur.substring(end + 1);
            } else {
                cur = cur.substring(0, idx) + "√" + cur.charAt(pos) + cur.substring(pos + 1);
            }
        }
        return cur;
    }

    private static List<FormattedRun> parseScriptsToRuns(String expr) {
        List<FormattedRun> runs = new ArrayList<>();
        StringBuilder normalBuf = new StringBuilder();
        int i = 0;
        while (i < expr.length()) {
            char ch = expr.charAt(i);
            if ((ch == '^' || ch == '_') && i + 1 < expr.length()) {
                if (normalBuf.length() > 0) {
                    runs.add(new FormattedRun(normalBuf.toString(), ScriptMode.NORMAL));
                    normalBuf.setLength(0);
                }
                ScriptMode mode = ch == '^' ? ScriptMode.SUPERSCRIPT : ScriptMode.SUBSCRIPT;
                int pos = skipSpaces(expr, i + 1);
                if (pos < expr.length() && expr.charAt(pos) == '{') {
                    int end = findMatchingBrace(expr, pos);
                    if (end != -1) {
                        String inner = expr.substring(pos + 1, end).replaceAll("[{}]", "");
                        if (!inner.isEmpty()) {
                            runs.add(new FormattedRun(inner, mode));
                        }
                        i = end + 1;
                        continue;
                    }
                }
                if (pos < expr.length()) {
                    runs.add(new FormattedRun(String.valueOf(expr.charAt(pos)), mode));
                    i = pos + 1;
                    continue;
                }
            }
            if (ch != '{' && ch != '}') {
                normalBuf.append(ch);
            }
            i++;
        }
        if (normalBuf.length() > 0) {
            runs.add(new FormattedRun(normalBuf.toString(), ScriptMode.NORMAL));
        }
        return runs;
    }

    private static boolean needsParens(String s) {
        return s.contains("+") || s.contains("-") || s.contains(" ");
    }

    private static int skipSpaces(String s, int idx) {
        while (idx < s.length() && Character.isWhitespace(s.charAt(idx))) idx++;
        return idx;
    }

    private static int findMatchingBrace(String s, int openIdx) {
        int depth = 0;
        for (int i = openIdx; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }
}
