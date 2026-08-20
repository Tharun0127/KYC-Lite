package com.kyclite.onboarding.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kyclite.common.enums.Role;
import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Exhaustive coverage of the state machine.
 *
 * <p>Rather than testing the transitions that are supposed to work, this enumerates
 * every status against every operation and asserts each cell of the matrix. A new status
 * with a missing rule shows up as a failing cell, not as an untested one.
 */
class ApplicationStateTest {

    private static final String OWNER = ApplicationFixtures.MAKER;
    private static final String OTHER_MAKER = "carol.maker";
    private static final String CHECKER = ApplicationFixtures.CHECKER;

    private final ApplicationStateFactory factory = new ApplicationStateFactory(List.of(
            new DraftState(),
            new SubmittedState(),
            new ScreeningState(),
            new PendingApprovalState(),
            new ApprovedState(),
            new RejectedState()));

    /** The complete set of legal (status, operation) pairs. Everything else must fail. */
    private static final Set<String> LEGAL = Set.of(
            "DRAFT/submit",
            "DRAFT/reject",
            "SUBMITTED/beginScreening",
            "SCREENING/completeScreening",
            "PENDING_APPROVAL/approve",
            "PENDING_APPROVAL/reject");

    static Stream<org.junit.jupiter.params.provider.Arguments> allTransitions() {
        return Stream.of(ApplicationStatus.values())
                .flatMap(status -> Stream
                        .of("submit", "beginScreening", "completeScreening", "approve", "reject")
                        .map(operation -> org.junit.jupiter.params.provider.Arguments.of(status, operation)));
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("allTransitions")
    @DisplayName("every cell of the status-by-operation matrix behaves as specified")
    void enforcesTheWholeTransitionMatrix(ApplicationStatus status, String operation) {
        ClientApplication application = applicationIn(status);
        // A checker acts on decisions; the owning maker acts on their own draft.
        TransitionContext context = "approve".equals(operation) || "reject".equals(operation)
                ? new TransitionContext(status == ApplicationStatus.DRAFT ? OWNER : CHECKER,
                        status == ApplicationStatus.DRAFT ? Role.MAKER : Role.CHECKER, 0, 0, null)
                : TransitionContext.of(OWNER, Role.MAKER);

        boolean expectedLegal = LEGAL.contains(status + "/" + operation);

        if (expectedLegal) {
            assertThatCode(() -> invoke(application, operation, context)).doesNotThrowAnyException();
            assertThat(application.getStatus()).isNotEqualTo(status);
        } else {
            assertThatThrownBy(() -> invoke(application, operation, context))
                    .isInstanceOf(KycException.class)
                    .extracting(thrown -> ((KycException) thrown).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_STATE_TRANSITION);
            assertThat(application.getStatus()).isEqualTo(status);
        }
    }

    @Test
    @DisplayName("a submitted draft lands in SUBMITTED, not straight in PENDING_APPROVAL")
    void submitAdvancesOneStep() {
        ClientApplication application = applicationIn(ApplicationStatus.DRAFT);

        factory.stateOf(application).submit(application, TransitionContext.of(OWNER, Role.MAKER));

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
    }

    @Test
    @DisplayName("only the owning maker may submit a draft")
    void refusesSubmissionByAnotherMaker() {
        ClientApplication application = applicationIn(ApplicationStatus.DRAFT);

        assertThatThrownBy(() -> factory.stateOf(application)
                .submit(application, TransitionContext.of(OTHER_MAKER, Role.MAKER)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.NOT_OWNING_MAKER);
    }

    @Test
    @DisplayName("the maker may not approve their own case")
    void enforcesSegregationOfDuties() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        assertThatThrownBy(() -> factory.stateOf(application)
                .approve(application, new TransitionContext(OWNER, Role.MAKER, 0, 0, null)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.SEGREGATION_OF_DUTIES_VIOLATION);

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.PENDING_APPROVAL);
    }

    @Test
    @DisplayName("the maker may not reject their own submitted case either")
    void enforcesSegregationOfDutiesOnRejection() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        assertThatThrownBy(() -> factory.stateOf(application)
                .reject(application, new TransitionContext(OWNER, Role.MAKER, 0, 0, null)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.SEGREGATION_OF_DUTIES_VIOLATION);
    }

    @Test
    @DisplayName("undispositioned hits block approval with UNDISPOSITIONED_HITS")
    void blocksApprovalWhileHitsArePending() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        assertThatThrownBy(() -> factory.stateOf(application)
                .approve(application, new TransitionContext(CHECKER, Role.CHECKER, 2, 0, null)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.UNDISPOSITIONED_HITS);
    }

    @Test
    @DisplayName("a confirmed sanctions match blocks approval with SANCTIONS_MATCH_BLOCK")
    void blocksApprovalOnAConfirmedMatch() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        assertThatThrownBy(() -> factory.stateOf(application)
                .approve(application, new TransitionContext(CHECKER, Role.CHECKER, 0, 1, null)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.SANCTIONS_MATCH_BLOCK);
    }

    @Test
    @DisplayName("a confirmed match is reported ahead of unfinished dispositioning")
    void reportsTheSanctionsBlockBeforeTheCompletenessBlock() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        assertThatThrownBy(() -> factory.stateOf(application)
                .approve(application, new TransitionContext(CHECKER, Role.CHECKER, 3, 1, null)))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.SANCTIONS_MATCH_BLOCK);
    }

    @Test
    @DisplayName("rejection is available to a checker whatever the hits say")
    void allowsRejectionRegardlessOfHits() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        factory.stateOf(application).reject(application, new TransitionContext(CHECKER, Role.CHECKER, 4, 2, "Declined"));

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(application.getCheckerId()).isEqualTo(CHECKER);
    }

    @Test
    void recordsTheCheckerOnApproval() {
        ClientApplication application = applicationIn(ApplicationStatus.PENDING_APPROVAL);

        factory.stateOf(application).approve(application, new TransitionContext(CHECKER, Role.CHECKER, 0, 0, "Clear"));

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(application.getCheckerId()).isEqualTo(CHECKER);
    }

    @ParameterizedTest
    @EnumSource(value = ApplicationStatus.class, names = {"DRAFT"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("nothing outside DRAFT is editable")
    void refusesEditsOutsideDraft(ApplicationStatus status) {
        ClientApplication application = applicationIn(status);

        assertThatThrownBy(() -> factory.stateOf(application).assertEditable(application, OWNER))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.APPLICATION_NOT_EDITABLE);
    }

    @Test
    @DisplayName("a draft is editable by its owner and by nobody else")
    void restrictsDraftEditsToTheOwner() {
        ClientApplication application = applicationIn(ApplicationStatus.DRAFT);

        assertThatCode(() -> factory.stateOf(application).assertEditable(application, OWNER))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> factory.stateOf(application).assertEditable(application, OTHER_MAKER))
                .isInstanceOf(KycException.class)
                .extracting(thrown -> ((KycException) thrown).getErrorCode())
                .isEqualTo(ErrorCode.NOT_OWNING_MAKER);
    }

    @Test
    @DisplayName("the registry refuses to start if a status has no state")
    void failsFastWhenAStatusHasNoState() {
        assertThatThrownBy(() -> new ApplicationStateFactory(List.of(new DraftState())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No ApplicationState registered");
    }

    @Test
    @DisplayName("the registry refuses to start if two states claim the same status")
    void failsFastOnDuplicateStates() {
        assertThatThrownBy(() -> new ApplicationStateFactory(List.of(
                new DraftState(), new DraftState(), new SubmittedState(), new ScreeningState(),
                new PendingApprovalState(), new ApprovedState(), new RejectedState())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Two states claim status DRAFT");
    }

    private void invoke(ClientApplication application, String operation, TransitionContext context) {
        ApplicationState state = factory.stateOf(application);
        switch (operation) {
            case "submit" -> state.submit(application, context);
            case "beginScreening" -> state.beginScreening(application);
            case "completeScreening" -> state.completeScreening(application);
            case "approve" -> state.approve(application, context);
            case "reject" -> state.reject(application, context);
            default -> throw new IllegalArgumentException("Unknown operation " + operation);
        }
    }

    private ClientApplication applicationIn(ApplicationStatus status) {
        ClientApplication application = ApplicationFixtures.lowRiskApplication();
        application.setStatus(status);
        return application;
    }
}
