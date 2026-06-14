package com.papermind.postprocess;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaperTextCleanerTests {

    private final PaperTextCleaner cleaner = new PaperTextCleaner();

    @Test
    void cleansNoiseWhitespaceAndEnglishHyphenation() {
        String input = """
                Downloaded from example.org

                We study quan-
                tum   systems.



                Copyright 2026 Publisher
                12
                """;

        assertThat(cleaner.clean(input))
                .isEqualTo("We study quantum systems.");
    }

    @Test
    void normalizesPdfLigaturesAndRemovesControlCharacters() {
        assertThat(cleaner.clean("magnetic \uFB01eld\u0003 strength"))
                .isEqualTo("magnetic field strength");
    }
}
