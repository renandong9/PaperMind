package com.papermind.service.impl;

import com.papermind.common.exception.BusinessException;
import com.papermind.dto.PdfPageDTO;
import com.papermind.dto.PdfParseResponse;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaperServiceParseValidationTests {

    @Test
    void rejectsAParserResponseWhosePagesContainNoReadableText() throws Exception {
        PdfPageDTO firstPage = new PdfPageDTO();
        firstPage.setPageNumber(1);
        firstPage.setText("");

        PdfPageDTO secondPage = new PdfPageDTO();
        secondPage.setPageNumber(2);
        secondPage.setText("   ");

        PdfParseResponse response = new PdfParseResponse();
        response.setPageCount(2);
        response.setPages(List.of(firstPage, secondPage));

        Method method = PaperServiceImpl.class.getDeclaredMethod(
                "validateParseResponse",
                PdfParseResponse.class
        );
        method.setAccessible(true);

        assertThatThrownBy(() -> invoke(method, response))
                .isInstanceOf(BusinessException.class)
                .hasMessage("PDF parser returned no readable text");
    }

    private void invoke(
            Method method,
            PdfParseResponse response
    ) throws Throwable {
        try {
            method.invoke(null, response);
        } catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }
}
