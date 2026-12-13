package de.heinzdanner.produktkompass.product;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A blocked deletion is also an HTTP conflict for the REST endpoints. */
public class MasterDataInUseException extends ResponseStatusException {
    private final String usageUrl;
    private final String usageLink;

    public MasterDataInUseException(String message, String usageUrl, String usageLink) {
        super(HttpStatus.CONFLICT, message);
        this.usageUrl = usageUrl;
        this.usageLink = usageLink;
    }

    public String getUsageUrl() {
        return usageUrl;
    }

    public String getUsageLink() {
        return usageLink;
    }
}
