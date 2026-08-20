package com.kyclite.screening.loader;

import java.io.IOException;

/**
 * Port for fetching a published sanctions list.
 *
 * <p>The service layer depends on this rather than on {@code java.net.http.HttpClient}
 * so that "what happens when the feed is down" is testable without a transport stub,
 * and so a future SFTP or S3 delivery channel is a new adapter rather than a rewrite.
 */
public interface SanctionsFeedClient {

    /**
     * @return the raw OFAC SDN CSV document
     * @throws IOException if the feed is unreachable or answers with a non-200 status
     */
    String fetchOfacSdnCsv() throws IOException;
}
