package com.nandhatech.nexusobe;

import com.nandhatech.nexusobe.model.College;
import com.nandhatech.nexusobe.model.Course;
import com.nandhatech.nexusobe.model.SyllabusUnit;
import com.nandhatech.nexusobe.service.NemotronService;
import com.nandhatech.nexusobe.service.QuestionTaggingService;
import com.nandhatech.nexusobe.service.QuestionTaggingService.TagOutcome;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionTaggingCs3352Test {

    @Test
    void testTaggingOnUploadedCs3352Paper() {
        NemotronService nemotron = new NemotronService();
        ReflectionTestUtils.setField(nemotron, "ollamaApiUrl", "http://localhost:11434/v1/chat/completions");
        ReflectionTestUtils.setField(nemotron, "ollamaModel", "phi3:mini");

        QuestionTaggingService taggingService = new QuestionTaggingService(nemotron);

        College nct = new College("7321", "Nandha College of Technology");
        Course cs3352 = new Course("CS3352", "Foundations of Data Science", nct);
        cs3352.setSyllabusUnits(List.of(
                new SyllabusUnit(1, "INTRODUCTION",
                        "Data Science: Benefits and uses – facets of data - Data Science Process: Overview – Defining research goals – Retrieving data – Data preparation - Exploratory Data analysis – build the model– presenting findings and building applications - Data Mining - Data Warehousing – Basic Statistical descriptions of Data", cs3352),
                new SyllabusUnit(2, "DESCRIBING DATA",
                        "Types of Data - Types of Variables -Describing Data with Tables and Graphs –Describing Data with Averages - Describing Variability - Normal Distributions and Standard (z) Scores", cs3352),
                new SyllabusUnit(3, "DESCRIBING RELATIONSHIPS",
                        "Correlation –Scatter plots –correlation coefficient for quantitative data –computational formula for correlation coefficient – Regression –regression line –least squares regression line – Standard error of estimate – interpretation of r2 –multiple regression equations –regression towards the mean", cs3352),
                new SyllabusUnit(4, "PYTHON LIBRARIES FOR DATA WRANGLING",
                        "Basics of Numpy arrays –aggregations –computations on arrays –comparisons, masks, boolean logic – fancy indexing – structured arrays – Data manipulation with Pandas – data indexing and selection – operating on data – missing data – Hierarchical indexing – combining datasets – aggregation and grouping – pivot tables", cs3352),
                new SyllabusUnit(5, "DATA VISUALIZATION",
                        "Importing Matplotlib – Line plots – Scatter plots – visualizing errors – density and contour plots – Histograms – legends – colors – subplots – text and annotation – customization – three dimensional plotting - Geographic Data with Basemap - Visualization with Seaborn.", cs3352)
        ));

        String[][] questions = {
                {"1", "What is Structured data?"},
                {"2", "Give an overview of common errors?"},
                {"3", "Explain the types of data."},
                {"4", "Define median with example."},
                {"5", "Define multiple regressions."},
                {"6", "Define regression towards the mean."},
                {"7", "What are the key properties of Pearson correlation coefficient?"},
                {"8", "Summarize some built - in Pandas aggregations?"},
                {"9", "Explain partial sort."},
                {"10", "Give a summary about the comparison operators."},
                {"11(a)", "Explain the different facets of data with example."},
                {"11(b)", "Explain in detail about the cleansing, integrating, transforming data and build a model."},
                {"12(a)", "(i) Explain Normal curve and Z-score. (ii) Using standard normal curve table, find the proportion of the total area identified with the following statements: (1) above a z score of 1.80 (2) between the mean and a z score of 1.65 (3) between z scores of 0 and -1.96"},
                {"12(b)", "(i) Describe the types of variable. (ii) Suppose a hospital tested the age and body fat data for randomly selected adults with the following result: Age 23 27 39 49 50 52 54 56 57 58 60; %fat 9.5 17.8 31.4 27.2 31.2 34.6 42.5 33.4 30.2 34.1 41. Draw the boxplots for age."},
                {"13(a)", "(i) Explain scatter plot. (ii) Describe range and variance."},
                {"13(b)", "(i) Explain the correlation coefficient. (ii) Explain how the least squares equation which is used to minimize the total of all squared prediction errors with example."},
                {"14(a)", "Explain grouping in python with example."},
                {"14(b)", "Explain the following in python (i) Data indexing (ii) Operation on missing data"},
                {"15(a)", "Explain the different types of joins in python."},
                {"15(b)", "Explain various features of Matplotlib platform used for data visualization and illustrate its challenges."},
                {"16(a)", "Describe in detail about pivot table."},
                {"16(b)", "Find the following for the given data set: Mean, Median, Mode, Variance, Standard Deviation and Skewness. Marks 0-10 10-20 20-30 30-40 40-50 50-60 60-70 70-80; No. of Students 10 40 20 0 10 40 16 14"}
        };

        System.out.println("| Q.No | CO | LLM | KW | Conf | Bloom | Source | Flagged | Reason |");
        System.out.println("|---|---|---|---|---|---|---|---|---|");
        int taggedCount = 0;
        for (String[] pair : questions) {
            TagOutcome o = taggingService.tagQuestion(cs3352, pair[1]);
            if (o.co != null && o.bloomLevel != null) taggedCount++;
            System.out.printf("| %s | %s | %s | %s | %s | %s | %s | %s | %s |%n",
                    pair[0],
                    o.co != null ? o.co : "null",
                    o.llmUnit != null ? "CO" + o.llmUnit : "-",
                    o.keywordUnit != null ? "CO" + o.keywordUnit : "-",
                    o.coConfidence != null ? String.format("%.2f", o.coConfidence) : "-",
                    o.bloomLevel != null ? o.bloomLevel : "null",
                    o.bloomSource,
                    o.flagged ? "YES" : "NO",
                    o.flagReasons.isEmpty() ? "" : String.join("; ", o.flagReasons)
            );
        }

        // Verify verb rules directly
        assertEquals("K1", taggingService.detectBloomByVerb("Define median with example."));
        assertEquals("K2", taggingService.detectBloomByVerb("Explain the types of data."));
        assertEquals("K3", taggingService.detectBloomByVerb("Explain Normal curve. Find the proportion of total area."));
        assertEquals("K3", taggingService.detectBloomByVerb("Describe the types of variable. Draw the boxplots for age."));
        assertEquals("K4", taggingService.detectBloomByVerb("Analyze and compare the datasets."));
        assertEquals("K5", taggingService.detectBloomByVerb("Evaluate the model and justify."));
        assertEquals("K6", taggingService.detectBloomByVerb("Design a pipeline and propose improvements."));

        System.out.println("Tagged (both CO and Bloom non-null): " + taggedCount + " / " + questions.length);
        assertTrue(taggedCount >= 18, "Expected most CS3352 questions to receive both CO and Bloom tags");
    }
}
