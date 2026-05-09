package com.tour.backend.model;

public record MapProviderConfig(
        String tileUrl,
        String attribution,
        String searchProvider,
        String issueReportUrl,
        String centerName,
        double centerLat,
        double centerLon,
        int defaultZoom
) {
}
