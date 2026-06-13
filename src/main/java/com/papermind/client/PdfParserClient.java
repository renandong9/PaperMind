package com.papermind.client;

import com.papermind.common.exception.BusinessException;
import com.papermind.dto.PdfParseResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class PdfParserClient {

    private final RestTemplate parserRestTemplate;
    private final String parsePath;

    public PdfParserClient(
            @Qualifier("parserRestTemplate") RestTemplate parserRestTemplate,
            @Value("${python-parser.parse-path}") String parsePath
    ) {
        this.parserRestTemplate = parserRestTemplate;
        this.parsePath = parsePath;
    }

    public PdfParseResponse parse(String fileName, byte[] content) {
        ByteArrayResource fileResource = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileName;
            }
        };

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_PDF);
        HttpEntity<ByteArrayResource> filePart = new HttpEntity<>(fileResource, fileHeaders);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", filePart);

        HttpHeaders requestHeaders = new HttpHeaders();
        requestHeaders.setContentType(MediaType.MULTIPART_FORM_DATA);

        try {
            PdfParseResponse response = parserRestTemplate.postForObject(
                    parsePath,
                    new HttpEntity<>(body, requestHeaders),
                    PdfParseResponse.class
            );
            if (response == null) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "PDF parser returned an empty response"
                );
            }
            return response;
        } catch (BusinessException exception) {
            throw exception;
        } catch (HttpStatusCodeException exception) {
            String responseBody = exception.getResponseBodyAsString();
            String detail = responseBody == null || responseBody.isBlank()
                    ? exception.getStatusText()
                    : responseBody;
            if (detail.length() > 800) {
                detail = detail.substring(0, 800);
            }
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser service failed: " + detail,
                    exception
            );
        } catch (RestClientException exception) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "Failed to call PDF parser service",
                    exception
            );
        }
    }
}
