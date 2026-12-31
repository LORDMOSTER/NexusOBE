package com.nandhatech.nexusobe.dto.figure;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

public class FigureDtos {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FactValueItem {
        public String name;
        public String value;
        public String unit;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FigureFactsDto {
        public List<String> labels = new ArrayList<>();
        public List<FactValueItem> values = new ArrayList<>();
        public String structure = "";
    }

    public static class FigureSummaryDto {
        public Long id;
        public String courseId;
        public String title;
        public String caption;
        public String figureType;
        public String sourceType;
        public String mimeType;
        public String imageUrl;
        public Integer widthPx;
        public Integer heightPx;
        public Long sizeBytes;
        public boolean hasDrawioXml;
        public String drawioXml;
        public FigureFactsDto facts = new FigureFactsDto();
        public boolean factsConfirmed;
        public Integer unit;
        public List<String> coCodes = new ArrayList<>();
        public List<String> poCodes = new ArrayList<>();
        public List<String> kLevels = new ArrayList<>();
        public List<String> suggestedAsks = new ArrayList<>();
        public String status;
        public boolean usableManually;
        public String createdBy;
        public String createdAt;
        public String updatedAt;
        public boolean recommended;
        public int matchScore;
        public String matchReason;
        public boolean generated;
        public String generatorType;
        public Long seed;
        public String signature;
        public String factsSource;
        public boolean editedAfterGeneration;
        public boolean verifiedByFaculty;
        public Object computed;
    }

    public static class CourseFigureListResponse {
        public String courseId;
        public String figurePolicy;
        public int courseCap;
        public List<FigureSummaryDto> items = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CreateDrawioFigureRequest {
        @NotBlank(message = "Course ID is required.")
        @Size(max = 32)
        public String courseId;

        @NotBlank(message = "Figure title is required.")
        @Size(max = 200)
        public String title;

        @Size(max = 400)
        public String caption;

        public String figureType = "OTHER";

        @NotBlank(message = "Diagram PNG export is required.")
        public String pngBase64;

        public String drawioXml;
        public Integer unit;
        public List<String> coCodes = new ArrayList<>();
        public List<String> poCodes = new ArrayList<>();
        public List<String> kLevels = new ArrayList<>();
        public List<String> suggestedAsks = new ArrayList<>();
        public FigureFactsDto facts;
        public Boolean factsConfirmed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UpdateDrawioFigureRequest {
        @NotBlank(message = "Figure title is required.")
        @Size(max = 200)
        public String title;

        @Size(max = 400)
        public String caption;

        public String figureType;

        @NotBlank(message = "Diagram PNG export is required.")
        public String pngBase64;

        public String drawioXml;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UpdateFigureFactsRequest {
        @Size(max = 200)
        public String title;

        @Size(max = 400)
        public String caption;

        public String figureType;
        public Integer unit;
        public List<String> coCodes = new ArrayList<>();
        public List<String> poCodes = new ArrayList<>();
        public List<String> kLevels = new ArrayList<>();
        public List<String> suggestedAsks = new ArrayList<>();
        public FigureFactsDto facts;
        public Boolean factsConfirmed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GenerateFromFigureRequest {
        public Long examId;

        @NotBlank(message = "Target question slot ID is required.")
        public String slotId;

        public String courseId;
        public String part;
        public String co;
        public String bloomLevel;
        public Integer marks;
        public String ask;
        public String additionalInstruction;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DiagramIdeaRequest {
        public String courseId;
        public String slotId;
        public Integer unit;
        public String topic;
        public String co;
        public String bloomLevel;
        public Integer marks;
        public String instruction;
    }

    public static class DiagramIdeaDto {
        public String title;
        public String figureType;
        public List<String> componentsOrNodes = new ArrayList<>();
        public List<FactValueItem> values = new ArrayList<>();
        public String whatToAsk;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GenerateDiagramRequest {
        public String type; // CIRCUIT | FLOWCHART | TREE (optional — inferred if null)
        public String templateId;
        public Long seed;
        public Integer difficulty;
        public String topicHint;
        public String bloomLevel;
        public Integer marks;
        public List<Integer> subMarks;
        public String co;
        public Integer unit;
        public Integer figureNumber;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RegenerateDiagramRequest {
        public Long seed;
        public Long examId;
        public String slotId;
        public Integer difficulty;
        public String bloomLevel;
        public Integer marks;
        public List<Integer> subMarks;
        public Integer figureNumber;
    }
}
