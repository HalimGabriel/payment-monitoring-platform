package com.gabrielhalim.paymonitor.detection;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Runs every detection rule. A rule that fails is logged and skipped: one bug must not blind the others. */
@Component
public class DetectionEngine {

    private static final Logger log = LoggerFactory.getLogger(DetectionEngine.class);

    private final List<DetectionRule> rules;

    public DetectionEngine(List<DetectionRule> rules) {
        this.rules = rules;
    }

    public List<Finding> evaluate(Instant now) {
        List<Finding> findings = new ArrayList<>();
        for (DetectionRule rule : rules) {
            try {
                findings.addAll(rule.evaluate(now));
            } catch (RuntimeException e) {
                log.error("Detection rule {} failed and was skipped", rule.code(), e);
            }
        }
        return findings;
    }
}