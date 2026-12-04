package com.microservico.email.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;
import java.time.LocalDateTime;

public interface SpringDataEmailRepository extends JpaRepository<EmailEntity, Long> {
    Optional<EmailEntity> findByMessageId(UUID messageId);

    @Modifying
    @Query("update EmailEntity e set e.statusEmail = com.microservico.email.domain.model.EmailStatus.PROCESSING, e.sendDateEmail = :claimedAt where e.messageId = :messageId and e.statusEmail = com.microservico.email.domain.model.EmailStatus.ERROR")
    int claimRetry(@Param("messageId") UUID messageId, @Param("claimedAt") LocalDateTime claimedAt);

    @Modifying
    @Query("update EmailEntity e set e.sendDateEmail = :claimedAt where e.messageId = :messageId and e.statusEmail = com.microservico.email.domain.model.EmailStatus.PROCESSING and e.sendDateEmail < :staleBefore")
    int claimStaleProcessing(@Param("messageId") UUID messageId, @Param("staleBefore") LocalDateTime staleBefore,
                             @Param("claimedAt") LocalDateTime claimedAt);
}
