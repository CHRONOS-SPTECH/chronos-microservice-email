package com.microservico.email.adapter.out.persistence;

import com.microservico.email.domain.model.EmailStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.UUID;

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
