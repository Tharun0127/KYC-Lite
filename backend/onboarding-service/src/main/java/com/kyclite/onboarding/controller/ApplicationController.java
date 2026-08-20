package com.kyclite.onboarding.controller;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.common.dto.PageResponse;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.RiskRating;
import com.kyclite.onboarding.dto.ApplicationRequests;
import com.kyclite.onboarding.dto.ApplicationResponses;
import com.kyclite.onboarding.service.ApplicationAssembler;
import com.kyclite.onboarding.service.ApplicationService;
import com.kyclite.onboarding.service.AuditQueryService;
import com.kyclite.onboarding.service.WorkflowService;
import com.kyclite.onboarding.mapper.ApplicationMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The onboarding case API.
 *
 * <p>Role rules sit on the methods rather than in a URL pattern table, so the control
 * and the operation it guards move together. Reads are open to both roles; a maker
 * prepares, a checker decides, and neither can do the other's job.
 */
@RestController
@RequestMapping(ApiConstants.API_V1 + "/applications")
@Tag(name = "Applications", description = "Client onboarding cases and the maker-checker workflow")
public class ApplicationController {

    private final ApplicationService applicationService;
    private final WorkflowService workflowService;
    private final ApplicationAssembler assembler;
    private final AuditQueryService auditQueries;
    private final ApplicationMapper mapper;

    public ApplicationController(ApplicationService applicationService,
                                 WorkflowService workflowService,
                                 ApplicationAssembler assembler,
                                 AuditQueryService auditQueries,
                                 ApplicationMapper mapper) {
        this.applicationService = applicationService;
        this.workflowService = workflowService;
        this.assembler = assembler;
        this.auditQueries = auditQueries;
        this.mapper = mapper;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MAKER')")
    @Operation(summary = "Create a case in DRAFT", description = "The authenticated user becomes its maker.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Draft created"),
            @ApiResponse(responseCode = "400", description = "Validation failure or unknown reference data",
                    content = @Content),
            @ApiResponse(responseCode = "422", description = "Beneficial ownership exceeds 100 per cent",
                    content = @Content)
    })
    public ApplicationResponses.ApplicationDetail create(
            @Valid @RequestBody ApplicationRequests.CreateApplication request) {
        return assembler.toDetail(applicationService.create(request).getId());
    }

    @GetMapping
    @Operation(summary = "The applications queue, filtered and paginated")
    public PageResponse<ApplicationResponses.ApplicationSummary> list(
            @Parameter(description = "Restrict to one lifecycle status")
            @RequestParam(required = false) ApplicationStatus status,
            @Parameter(description = "Restrict to one CRA band")
            @RequestParam(required = false) RiskRating riskRating,
            @Parameter(description = "Case-insensitive fragment of the legal name")
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {

        return PageResponse.from(
                applicationService.search(status, riskRating, q, pageable), assembler::toSummary);
    }

    @GetMapping("/{id}")
    @Operation(summary = "The full case file, including the CRA breakdown and screening hits")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Case found"),
            @ApiResponse(responseCode = "404", description = "No such case", content = @Content)
    })
    public ApplicationResponses.ApplicationDetail get(@PathVariable UUID id) {
        return assembler.toDetail(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MAKER')")
    @Operation(
            summary = "Replace a DRAFT case",
            description = "Only the owning maker may edit, only while the case is a DRAFT, "
                    + "and only against the version they last read.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Draft updated"),
            @ApiResponse(responseCode = "403", description = "Not the owning maker", content = @Content),
            @ApiResponse(responseCode = "409", description = "Not a DRAFT, or a stale version", content = @Content)
    })
    public ApplicationResponses.ApplicationDetail update(
            @PathVariable UUID id,
            @Valid @RequestBody ApplicationRequests.UpdateApplication request) {
        return assembler.toDetail(applicationService.update(id, request).getId());
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('MAKER')")
    @Operation(
            summary = "Submit a draft for approval",
            description = "Scores the case, screens the entity and every beneficial owner, and "
                    + "leaves it at PENDING_APPROVAL. If screening is unavailable the case parks "
                    + "at SCREENING and can be retried.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Submitted"),
            @ApiResponse(responseCode = "403", description = "Not the owning maker", content = @Content),
            @ApiResponse(responseCode = "409", description = "Not a DRAFT", content = @Content)
    })
    public ApplicationResponses.ApplicationDetail submit(@PathVariable UUID id) {
        return assembler.toDetail(workflowService.submit(id).getId());
    }

    @PostMapping("/{id}/retry-screening")
    @PreAuthorize("hasAnyRole('MAKER','CHECKER')")
    @Operation(
            summary = "Retry screening for a case parked in SCREENING",
            description = "The recovery path after a screening outage; does not require resubmission.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Retry attempted"),
            @ApiResponse(responseCode = "409", description = "The case is not parked in SCREENING",
                    content = @Content)
    })
    public ApplicationResponses.ApplicationDetail retryScreening(@PathVariable UUID id) {
        return assembler.toDetail(workflowService.retryScreening(id).getId());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('CHECKER')")
    @Operation(
            summary = "Approve a case",
            description = "Refused if the checker is the maker, if any hit is still pending, or if "
                    + "any hit is a confirmed sanctions match.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Approved"),
            @ApiResponse(responseCode = "403", description = "SEGREGATION_OF_DUTIES_VIOLATION",
                    content = @Content),
            @ApiResponse(responseCode = "409", description = "SANCTIONS_MATCH_BLOCK", content = @Content),
            @ApiResponse(responseCode = "422", description = "UNDISPOSITIONED_HITS", content = @Content)
    })
    public ApplicationResponses.ApplicationDetail approve(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ApplicationRequests.Decision decision) {
        return assembler.toDetail(workflowService.approve(id, decision).getId());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('MAKER','CHECKER')")
    @Operation(
            summary = "Reject a case",
            description = "A checker declines a submitted case; a maker withdraws their own draft.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Rejected"),
            @ApiResponse(responseCode = "403", description = "SEGREGATION_OF_DUTIES_VIOLATION",
                    content = @Content),
            @ApiResponse(responseCode = "409", description = "Not rejectable from this status",
                    content = @Content)
    })
    public ApplicationResponses.ApplicationDetail reject(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ApplicationRequests.Decision decision) {
        return assembler.toDetail(workflowService.reject(id, decision).getId());
    }

    @PostMapping("/{id}/hits/{hitId}/disposition")
    @PreAuthorize("hasRole('CHECKER')")
    @Operation(
            summary = "Record an analyst verdict on one screening hit",
            description = "TRUE_MATCH forces the case to HIGH risk and blocks approval permanently.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Verdict recorded"),
            @ApiResponse(responseCode = "404", description = "No such hit on this case", content = @Content)
    })
    public ApplicationResponses.ApplicationDetail disposition(
            @PathVariable UUID id,
            @PathVariable UUID hitId,
            @Valid @RequestBody ApplicationRequests.DispositionHit request) {
        return assembler.toDetail(workflowService.dispositionHit(id, hitId, request).getId());
    }

    @GetMapping("/{id}/audit")
    @Operation(summary = "The append-only audit trail for one case, oldest event first")
    public PageResponse<ApplicationResponses.AuditEventView> audit(
            @PathVariable UUID id,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.from(auditQueries.findForApplication(id, pageable), mapper::toAuditView);
    }
}
