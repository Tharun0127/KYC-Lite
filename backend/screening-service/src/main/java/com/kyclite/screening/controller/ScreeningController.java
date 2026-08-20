package com.kyclite.screening.controller;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.common.dto.PageResponse;
import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.screening.service.ScreeningService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_V1 + "/screening")
@Tag(name = "Screening", description = "Sanctions screening runs and their results")
public class ScreeningController {

    private final ScreeningService screeningService;

    public ScreeningController(ScreeningService screeningService) {
        this.screeningService = screeningService;
    }

    @PostMapping("/screen")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Screen an application",
            description = """
                    Screens the applicant entity and every beneficial owner in one run and
                    stores the result. Candidates below 85 are discarded; a hit at 95 or
                    above makes the overall decision CONFIRMED_MATCH.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Screening completed and recorded"),
            @ApiResponse(responseCode = "400", description = "Malformed request", content = @io.swagger.v3.oas.annotations.media.Content)
    })
    public ScreeningResponse screen(@Valid @RequestBody ScreeningRequest request) {
        return screeningService.screen(request);
    }

    @GetMapping("/results/{id}")
    @Operation(summary = "Fetch one screening result with its hits")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Result found"),
            @ApiResponse(responseCode = "404", description = "No such result", content = @io.swagger.v3.oas.annotations.media.Content)
    })
    public ScreeningResponse findResult(@PathVariable UUID id) {
        return screeningService.findResult(id);
    }

    @GetMapping("/results")
    @Operation(summary = "List the screening history for one application, newest first")
    public PageResponse<ScreeningResponse> findResults(
            @Parameter(description = "Application whose screening history to return")
            @RequestParam UUID applicationId,
            @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.from(screeningService.findResultsForApplication(applicationId, pageable));
    }
}
