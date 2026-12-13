package de.heinzdanner.produktkompass.product;

/** Outcome of saving one admin table page: saved rows and rows skipped because someone else changed them. */
public record BatchResult(int saved, int conflicts) {
}
