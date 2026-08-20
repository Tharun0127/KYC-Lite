package com.kyclite.onboarding.service;

import com.kyclite.onboarding.dto.ApplicationResponses;
import com.kyclite.onboarding.mapper.ApplicationMapper;
import com.kyclite.onboarding.repository.CountryRiskRepository;
import com.kyclite.onboarding.repository.IndustryRiskRepository;
import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the country and industry pick-lists behind the application wizard.
 *
 * <p>Both tables are seeded by Flyway and never written at runtime, so the results are
 * cached: the wizard fetches them on every page load and they cannot go stale between
 * deployments.
 */
@Service
public class ReferenceDataService {

    private final CountryRiskRepository countries;
    private final IndustryRiskRepository industries;
    private final ApplicationMapper mapper;

    public ReferenceDataService(CountryRiskRepository countries,
                                IndustryRiskRepository industries,
                                ApplicationMapper mapper) {
        this.countries = countries;
        this.industries = industries;
        this.mapper = mapper;
    }

    @Cacheable("countries")
    @Transactional(readOnly = true)
    public List<ApplicationResponses.CountryReference> countries() {
        return mapper.toCountryReferences(countries.findAllByOrderByCountryNameAsc());
    }

    @Cacheable("industries")
    @Transactional(readOnly = true)
    public List<ApplicationResponses.IndustryReference> industries() {
        return mapper.toIndustryReferences(industries.findAllByOrderByDescriptionAsc());
    }
}
