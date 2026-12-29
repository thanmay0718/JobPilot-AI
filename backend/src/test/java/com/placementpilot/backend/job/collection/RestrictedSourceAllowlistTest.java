package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.entity.JobSource;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestrictedSourceAllowlistTest {

    private static final AbstractPlatformTransactionManager NOOP_TX = new AbstractPlatformTransactionManager() {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) {}
        @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {}
        @Override protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) {}
    };

    private JobCollectionOrchestrator orchestratorWith(JobCollectionProperties props) {
        return new JobCollectionOrchestrator(
                null, null, null, null, null, null, props, NOOP_TX, Executors.newSingleThreadExecutor());
    }

    private JobSource source(String code) {
        JobSource s = new JobSource();
        s.setSourceCode(code);
        return s;
    }

    @Test
    void restrictedAllowlistPermitsOnlySixAuthorizedSourcesAndSkipsSeventh() {
        JobCollectionProperties props = new JobCollectionProperties();
        props.setRestrictToAllowedSources(true);
        props.setAllowedSourceCodes(Set.of(
                "GREENHOUSE_GROWW",
                "GREENHOUSE_GLEANWORK",
                "ASHBY_AIPRISE",
                "ASHBY_COMMURE",
                "ASHBY_HEADOUT",
                "ASHBY_SARVAM"
        ));
        JobCollectionOrchestrator orch = orchestratorWith(props);

        for (String code : List.of(
                "GREENHOUSE_GROWW", "GREENHOUSE_GLEANWORK",
                "ASHBY_AIPRISE", "ASHBY_COMMURE", "ASHBY_HEADOUT", "ASHBY_SARVAM"
        )) {
            assertTrue(orch.isSourceAllowedByRolloutPolicy(source(code)), code + " should be allowed");
        }
        assertFalse(orch.isSourceAllowedByRolloutPolicy(source("GREENHOUSE_UNAUTHORIZED_SEVENTH")));
        assertFalse(orch.isSourceAllowedByRolloutPolicy(source(null)));
    }

    @Test
    void restrictedAllowlistFailsClosedWhenEmpty() {
        JobCollectionProperties props = new JobCollectionProperties();
        props.setRestrictToAllowedSources(true);
        props.setAllowedSourceCodes(Set.of());
        JobCollectionOrchestrator orch = orchestratorWith(props);

        assertFalse(orch.isSourceAllowedByRolloutPolicy(source("GREENHOUSE_GROWW")));
    }

    @Test
    void unrestrictedModePreservesNormalBehavior() {
        JobCollectionProperties props = new JobCollectionProperties();
        props.setRestrictToAllowedSources(false);
        props.setAllowedSourceCodes(Set.of());
        JobCollectionOrchestrator orch = orchestratorWith(props);

        assertTrue(orch.isSourceAllowedByRolloutPolicy(source("ANY_VERIFIED_SOURCE")));
    }
}
