package it.eufonica.catalogqueryservice.exception;

import it.eufonica.exception.ErrorReason;

public enum CatalogErrorReason implements ErrorReason {
    NOT_AN_ARTIST,
    ARTIST_OWNERSHIP_MISMATCH
}
