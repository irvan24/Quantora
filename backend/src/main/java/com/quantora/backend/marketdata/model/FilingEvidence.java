package com.quantora.backend.marketdata.model;

public record FilingEvidence(String accession, String form, String filed, String concept, String unit,
                             String start, String end, String url) {}
