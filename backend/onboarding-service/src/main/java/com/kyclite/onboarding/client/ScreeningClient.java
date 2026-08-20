package com.kyclite.onboarding.client;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Calls the screening service, and degrades predictably when it cannot.
 *
 * <p>The fallback returns an empty result rather than throwing, because "we could not
 * screen this case" is an ordinary operational outcome with a defined handling -- the
 * case parks in SCREENING and stays retryable -- not an error the caller should have to
 * catch. What it must never do is return a clean result: an unscreened case that looks
 * screened is the failure this whole service exists to prevent.
 *
 * <p>Retry wraps the circuit breaker, which is Resilience4j's default nesting and the one
 * that behaves correctly here: each attempt is counted by the breaker, so a transient
 * blip is absorbed by the retries, and a sustained outage trips the breaker, after which
 * CallNotPermittedException is not retryable and the fallback runs immediately instead of
 * queueing threads against a dead service.
 *
 * <p>The fallback hangs off @Retry rather than @CircuitBreaker for the same reason: on the
 * inner annotation it would fire on the first failure and the retries would never happen.
 */
@Component
@Slf4j
public class ScreeningClient {

    public static final String CIRCUIT_BREAKER = "screening";

    private final RestClient restClient;

    public ScreeningClient(RestClient screeningRestClient) {
        this.restClient = screeningRestClient;
    }

    @Retry(name = CIRCUIT_BREAKER, fallbackMethod = "screenUnavailable")
    @CircuitBreaker(name = CIRCUIT_BREAKER)
    public Optional<ScreeningResponse> screen(ScreeningRequest request) {
        ScreeningResponse response = restClient.post()
                .uri(ApiConstants.API_V1 + "/screening/screen")
                .body(request)
                .retrieve()
                .body(ScreeningResponse.class);

        return Optional.ofNullable(response);
    }

    /**
     * Resilience4j resolves this by name and signature; the trailing {@link Throwable}
     * is what marks it as the fallback rather than an overload.
     */
    @SuppressWarnings("unused")
    private Optional<ScreeningResponse> screenUnavailable(ScreeningRequest request, Throwable cause) {
        log.warn("Screening unavailable for application {}; parking the case in SCREENING. Cause: {}: {}",
                request.applicationId(), cause.getClass().getSimpleName(), cause.getMessage());
        return Optional.empty();
    }
}
