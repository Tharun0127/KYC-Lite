package com.kyclite.onboarding.controller;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.onboarding.dto.ApplicationResponses;
import com.kyclite.onboarding.service.ReferenceDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pick-lists for the application wizard.
 *
 * <p>The risk score travels with each option deliberately: a maker choosing a
 * jurisdiction should be able to see that it is a 5 before they submit, not discover it
 * from the resulting rating.
 */
@RestController
@RequestMapping(ApiConstants.API_V1 + "/reference")
@Tag(name = "Reference data", description = "Country and industry risk reference tables")
public class ReferenceDataController {

    private final ReferenceDataService referenceData;

    public ReferenceDataController(ReferenceDataService referenceData) {
        this.referenceData = referenceData;
    }

    @GetMapping("/countries")
    @Operation(summary = "Every jurisdiction with its risk score and FATF status")
    public List<ApplicationResponses.CountryReference> countries() {
        return referenceData.countries();
    }

    @GetMapping("/industries")
    @Operation(summary = "Every sector with its risk score")
    public List<ApplicationResponses.IndustryReference> industries() {
        return referenceData.industries();
    }
}
