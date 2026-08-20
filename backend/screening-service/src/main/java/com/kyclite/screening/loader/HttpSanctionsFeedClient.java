package com.kyclite.screening.loader;

import com.kyclite.screening.config.ScreeningProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Fetches the OFAC SDN list over HTTPS using the JDK client. */
@Component
public class HttpSanctionsFeedClient implements SanctionsFeedClient {

    private final HttpClient httpClient;
    private final ScreeningProperties properties;

    public HttpSanctionsFeedClient(HttpClient httpClient, ScreeningProperties properties) {
        this.httpClient = httpClient;
        this.properties = properties;
    }

    @Override
    public String fetchOfacSdnCsv() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.ofacSdnUrl()))
                .timeout(Duration.ofSeconds(properties.downloadTimeoutSeconds()))
                .header("Accept", "text/csv,text/plain")
                .GET()
                .build();
        try {
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " from " + properties.ofacSdnUrl());
            }
            return response.body();
        } catch (InterruptedException e) {
            // Restore the flag: swallowing it would hide a shutdown request from the pool.
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while downloading " + properties.ofacSdnUrl(), e);
        }
    }
}
