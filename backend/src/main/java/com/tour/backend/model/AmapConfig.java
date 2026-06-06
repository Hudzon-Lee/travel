package com.tour.backend.model;

public record AmapConfig(
        String jsApiKey,
        String securityJsCode,
        boolean webServiceReady,
        String provider
) {
}
