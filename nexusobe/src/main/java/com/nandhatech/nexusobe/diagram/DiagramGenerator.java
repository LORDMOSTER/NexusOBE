package com.nandhatech.nexusobe.diagram;

import com.nandhatech.nexusobe.diagram.DiagramModels.*;

public interface DiagramGenerator {

    DiagramType type();

    DiagramSpec buildSpec(DiagramRequest req);

    DiagramLayout buildLayout(DiagramSpec spec);

    DiagramFacts buildFacts(DiagramSpec spec);

    DiagramComputed computeAnswers(DiagramSpec spec);

    SlotQuestionDraft buildQuestionDraft(DiagramSpec spec, DiagramComputed computed, DiagramRequest req);
}
