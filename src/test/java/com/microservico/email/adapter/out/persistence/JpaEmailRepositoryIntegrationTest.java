package com.microservico.email.adapter.out.persistence;

import com.microservico.email.domain.model.EmailStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(JpaEmailRepository.class)
class JpaEmailRepositoryIntegrationTest {

    @Autowired
    private SpringDataEmailRepository springDataRepository;

    @Autowired
    private JpaEmailRepository emailRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void retryClaimCanOnlyBeAcquiredOnce() {
        var messageId = UUID.randomUUID();
        var claimedAt = LocalDateTime.of(2026, 12, 6, 12, 0);
        springDataRepository.saveAndFlush(email(messageId, EmailStatus.ERROR, claimedAt.minusMinutes(1)));

        assertTrue(emailRepository.claimRetry(messageId, claimedAt));
        assertFalse(emailRepository.claimRetry(messageId, claimedAt.plusSeconds(1)));

        entityManager.clear();
        assertEquals(EmailStatus.PROCESSING,
                springDataRepository.findByMessageId(messageId).orElseThrow().getStatusEmail());
    }

    @Test
    void staleProcessingClaimCanOnlyBeAcquiredOnce() {
        var messageId = UUID.randomUUID();
        var now = LocalDateTime.of(2026, 12, 6, 12, 0);
        springDataRepository.saveAndFlush(email(messageId, EmailStatus.PROCESSING, now.minusMinutes(3)));

        assertTrue(emailRepository.claimStaleProcessing(messageId, now.minusMinutes(2), now));
        assertFalse(emailRepository.claimStaleProcessing(messageId, now.minusMinutes(2), now.plusSeconds(1)));

        entityManager.clear();
        assertEquals(now, springDataRepository.findByMessageId(messageId).orElseThrow().getSendDateEmail());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentRetryClaimsHaveOnlyOneWinner() throws Exception {
        var messageId = UUID.randomUUID();
        var claimedAt = LocalDateTime.of(2026, 12, 6, 12, 0);
        springDataRepository.saveAndFlush(email(messageId, EmailStatus.ERROR, claimedAt.minusMinutes(1)));

        assertOnlyOneConcurrentClaimWins(() -> emailRepository.claimRetry(messageId, claimedAt));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentStaleProcessingClaimsHaveOnlyOneWinner() throws Exception {
        var messageId = UUID.randomUUID();
        var now = LocalDateTime.of(2026, 12, 6, 12, 0);
        springDataRepository.saveAndFlush(email(messageId, EmailStatus.PROCESSING, now.minusMinutes(3)));

        assertOnlyOneConcurrentClaimWins(
                () -> emailRepository.claimStaleProcessing(messageId, now.minusMinutes(2), now));
    }

    @Test
    void persistsEmailBodiesLargerThanMysqlTextCapacity() {
        var messageId = UUID.randomUUID();
        var longBody = "😀".repeat(20_000);
        var email = new EmailEntity();
        email.setMessageId(messageId);
        email.setOwnerRef("integration-test");
        email.setEmailFrom("from@example.com");
        email.setEmailTo("to@example.com");
        email.setSubject("Subject");
        email.setText(longBody);
        email.setSendDateEmail(LocalDateTime.of(2026, 12, 6, 12, 0));
        email.setStatusEmail(EmailStatus.PROCESSING);

        springDataRepository.saveAndFlush(email);
        entityManager.clear();

        assertEquals(longBody, springDataRepository.findByMessageId(messageId).orElseThrow().getText());
    }

    private void assertOnlyOneConcurrentClaimWins(Claim claim) throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> claimAfterBarrier(claim, ready, start));
            var second = executor.submit(() -> claimAfterBarrier(claim, ready, start));

            org.junit.jupiter.api.Assertions.assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            var successes = (first.get(5, TimeUnit.SECONDS) ? 1 : 0)
                    + (second.get(5, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successes);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private boolean claimAfterBarrier(Claim claim, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Concurrent claim test did not start");
        return claim.execute();
    }

    @FunctionalInterface
    private interface Claim {
        boolean execute();
    }

    private EmailEntity email(UUID messageId, EmailStatus status, LocalDateTime updatedAt) {
        var email = new EmailEntity();
        email.setMessageId(messageId);
        email.setOwnerRef("integration-test");
        email.setEmailFrom("from@example.com");
        email.setEmailTo("to@example.com");
        email.setSubject("Subject");
        email.setText("Body");
        email.setSendDateEmail(updatedAt);
        email.setStatusEmail(status);
        return email;
    }
}
