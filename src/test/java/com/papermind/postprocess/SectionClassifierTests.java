package com.papermind.postprocess;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SectionClassifierTests {

    private final SectionClassifier classifier = new SectionClassifier();

    @ParameterizedTest
    @CsvSource({
            "References,REFERENCE,0.95",
            "Bibliography,REFERENCE,0.95",
            "Acknowledgments,ACKNOWLEDGEMENT,0.95",
            "Funding,FUNDING,0.95",
            "Author Contributions,AUTHOR_CONTRIBUTION,0.95",
            "Abstract,ABSTRACT,0.95",
            "1 Introduction,INTRODUCTION,0.95",
            "Materials and Methods,METHOD,0.95",
            "Experimental Setup,EXPERIMENT,0.9",
            "Results,RESULT,0.9",
            "Discussion,DISCUSSION,0.9",
            "Conclusion,CONCLUSION,0.9"
    })
    void classifiesStandardPaperHeadings(
            String title,
            SectionType expectedType,
            double confidence
    ) {
        SectionClassification result = classifier.classify(title, "content");

        assertThat(result.sectionType()).isEqualTo(expectedType);
        assertThat(result.confidence()).isEqualTo(confidence);
        assertThat(result.classifiedBy()).isEqualTo("RULE");
    }
}
