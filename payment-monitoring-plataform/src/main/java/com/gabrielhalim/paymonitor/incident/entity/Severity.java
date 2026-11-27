package com.gabrielhalim.paymonitor.incident.entity;

/**
 * Incident severity. The declaration order defines the ranking, and the names are stored
 * in the database, so never reorder or rename the constants.
 */
public enum Severity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    public boolean isHigherThan(Severity other) {
        return compareTo(other) > 0;
    }
}