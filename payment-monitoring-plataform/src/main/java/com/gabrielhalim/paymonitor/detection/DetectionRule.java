package com.gabrielhalim.paymonitor.detection;

import java.time.Instant;
import java.util.List;

/**
 * A detection rule is a pure function of "now" and the current state of the payments.
 * It never reads the clock and never writes anything: what to do with a finding is decided elsewhere.
 */
public interface DetectionRule {

    String code();

    List<Finding> evaluate(Instant now);
}