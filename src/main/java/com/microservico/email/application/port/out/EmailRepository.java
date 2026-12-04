package com.microservico.email.application.port.out;

import com.microservico.email.domain.model.Email;

import java.util.Optional;
import java.util.UUID;
import java.time.LocalDateTime;

public interface EmailRepository {

    Email save(Email email);

    Optional<Email> saveIfAbsent(Email email);

    Optional<Email> findByMessageId(UUID messageId);

    boolean claimRetry(UUID messageId, LocalDateTime claimedAt);

    boolean claimStaleProcessing(UUID messageId, LocalDateTime staleBefore, LocalDateTime claimedAt);
}
