package com.kyclite.onboarding.state;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Resolves the state object for an application's current status.
 *
 * <p>Built from the injected list of states rather than a hand-written map, so adding a
 * status means adding one {@code @Component} and nothing else. A status with no state
 * fails at startup instead of at the first request that hits it.
 */
@Component
public class ApplicationStateFactory {

    private final Map<ApplicationStatus, ApplicationState> statesByStatus;

    public ApplicationStateFactory(List<ApplicationState> states) {
        Map<ApplicationStatus, ApplicationState> registry = new EnumMap<>(ApplicationStatus.class);
        for (ApplicationState state : states) {
            ApplicationState clash = registry.put(state.status(), state);
            if (clash != null) {
                throw new IllegalStateException(
                        "Two states claim status " + state.status() + ": "
                                + clash.getClass().getName() + " and " + state.getClass().getName());
            }
        }
        for (ApplicationStatus status : ApplicationStatus.values()) {
            if (!registry.containsKey(status)) {
                throw new IllegalStateException("No ApplicationState registered for status " + status);
            }
        }
        this.statesByStatus = Map.copyOf(registry);
    }

    public ApplicationState stateOf(ClientApplication application) {
        return statesByStatus.get(application.getStatus());
    }

    public ApplicationState stateOf(ApplicationStatus status) {
        return statesByStatus.get(status);
    }
}
