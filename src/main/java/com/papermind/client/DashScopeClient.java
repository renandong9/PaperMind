package com.papermind.client;

import com.papermind.common.exception.BusinessException;
import com.papermind.config.DashScopeProperties;
import com.papermind.dto.DashScopeRequest;
import com.papermind.dto.DashScopeResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@Component
public class DashScopeClient {

    private final RestTemplate restTemplate;
    private final DashScopeProperties properties;

    public DashScopeClient(
            @Qualifier("dashScopeRestTemplate") RestTemplate restTemplate,
            DashScopeProperties properties
    ) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public DashScopeResponse chat(String prompt) {
        validateConfiguration();

        DashScopeRequest request = new DashScopeRequest(
                properties.getModel(),
                List.of(new DashScopeRequest.Message("user", prompt)),
                properties.getTemperature(),
                properties.getMaxTokens(),
                false
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(properties.getApiKey().trim());

        try {
            DashScopeResponse response = restTemplate.postForObject(
                    properties.getBaseUrl(),
                    new HttpEntity<>(request, headers),
                    DashScopeResponse.class
            );
            if (response == null) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "DashScope returned an empty response"
                );
            }
            return response;
        } catch (BusinessException exception) {
            throw exception;
        } catch (HttpStatusCodeException exception) {
            String detail = exception.getResponseBodyAsString();
            if (detail == null || detail.isBlank()) {
                detail = exception.getStatusText();
            }
            if (detail.length() > 800) {
                detail = detail.substring(0, 800);
            }
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "DashScope API request failed: " + detail,
                    exception
            );
        } catch (RestClientException exception) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "Failed to connect to DashScope API",
                    exception
            );
        }
    }

    private void validateConfiguration() {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new BusinessException(
                    HttpStatus.SERVICE_UNAVAILABLE.value(),
                    "DASHSCOPE_API_KEY is not configured"
            );
        }
        if (properties.getBaseUrl() == null || properties.getBaseUrl().isBlank()) {
            throw new BusinessException(
                    HttpStatus.SERVICE_UNAVAILABLE.value(),
                    "DashScope base URL is not configured"
            );
        }
        if (properties.getModel() == null || properties.getModel().isBlank()) {
            throw new BusinessException(
                    HttpStatus.SERVICE_UNAVAILABLE.value(),
                    "DashScope model is not configured"
            );
        }
    }
}
