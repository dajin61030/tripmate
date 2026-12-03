package com.tripmate.config;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class AnalyticsModelAdvice {

    private final String measurementId;
    private final boolean debug;
    private final URI publicOrigin;

    public AnalyticsModelAdvice(@Value("${app.analytics.measurement-id:}") String measurementId,
                                @Value("${app.analytics.debug:false}") boolean debug,
                                @Value("${app.public-base-url:}") String publicBaseUrl) {
        this.measurementId = measurementId != null && measurementId.matches("G-[A-Z0-9]+")
                ? measurementId : "";
        this.debug = debug;
        this.publicOrigin = parseOrigin(publicBaseUrl);
    }

    @ModelAttribute("ga4Debug")
    public boolean ga4Debug() {
        return debug;
    }

    @ModelAttribute("ga4MeasurementId")
    public String ga4MeasurementId(HttpServletRequest request) {
        if (publicOrigin == null) return measurementId;
        int port = publicOrigin.getPort();
        if (port == -1) port = "https".equalsIgnoreCase(publicOrigin.getScheme()) ? 443 : 80;
        boolean matches = publicOrigin.getScheme().equalsIgnoreCase(request.getScheme())
                && publicOrigin.getHost().equalsIgnoreCase(request.getServerName())
                && port == request.getServerPort();
        return matches ? measurementId : "";
    }

    private static URI parseOrigin(String value) {
        if (value.isBlank()) return null;
        URI uri = URI.create(value.strip());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("TRIPMATE_PUBLIC_BASE_URL must be an HTTP or HTTPS origin.");
        }
        return uri;
    }
}
