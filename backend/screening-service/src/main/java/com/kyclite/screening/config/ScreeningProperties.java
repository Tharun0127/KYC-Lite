package com.kyclite.screening.config;

import com.kyclite.common.constants.ApiConstants;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tunable screening thresholds.
 *
 * <p>Match thresholds are a compliance calibration, not a constant: a bank retunes them
 * against its own false-positive rate. They are exposed as configuration so that can
 * happen without a rebuild, with the values from the model documentation as defaults.
 *
 * @param discardBelow candidates scoring under this are never shown to an analyst
 * @param confirmedAt at or above this the run is treated as a confirmed match
 * @param sampleCsv classpath location of the offline sample list
 * @param ofacSdnUrl live OFAC SDN download endpoint
 * @param downloadTimeoutSeconds ceiling on the live download before falling back
 */
@ConfigurationProperties(prefix = "kyc.screening")
public record ScreeningProperties(
        Integer discardBelow,
        Integer confirmedAt,
        String sampleCsv,
        String ofacSdnUrl,
        Integer downloadTimeoutSeconds) {

    public ScreeningProperties {
        discardBelow = discardBelow == null ? ApiConstants.SCORE_DISCARD_BELOW : discardBelow;
        confirmedAt = confirmedAt == null ? ApiConstants.SCORE_CONFIRMED_AT : confirmedAt;
        sampleCsv = sampleCsv == null ? "classpath:watchlist/ofac-sdn-sample.csv" : sampleCsv;
        ofacSdnUrl = ofacSdnUrl == null ? "https://sanctionslist.ofac.treas.gov/Home/SdnList" : ofacSdnUrl;
        downloadTimeoutSeconds = downloadTimeoutSeconds == null ? 20 : downloadTimeoutSeconds;
    }
}
