package com.microservico.email.adapter.out.persistence;

import com.microservico.email.application.port.out.EmailRepository;
import com.microservico.email.domain.model.Email;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;
import java.util.UUID;

public class JpaEmailRepository implements EmailRepository {

    private final SpringDataEmailRepository repository;

    public JpaEmailRepository(SpringDataEmailRepository repository) {
        this.repository = repository;
    }

    @Override
    public Email save(Email email) {
        return toDomain(repository.save(toEntity(email)));
    }

    @Override
    public Optional<Email> saveIfAbsent(Email email) {
        try {
            return Optional.of(toDomain(repository.saveAndFlush(toEntity(email))));
        } catch (DataIntegrityViolationException duplicateMessageId) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Email> findByMessageId(UUID messageId) {
        return repository.findByMessageId(messageId).map(this::toDomain);
    }

    @Override
    @Transactional
    public boolean claimRetry(UUID messageId, java.time.LocalDateTime claimedAt) {
        return repository.claimRetry(messageId, claimedAt) == 1;
    }

    @Override
    @Transactional
    public boolean claimStaleProcessing(UUID messageId, java.time.LocalDateTime staleBefore,
                                        java.time.LocalDateTime claimedAt) {
        return repository.claimStaleProcessing(messageId, staleBefore, claimedAt) == 1;
    }

    private EmailEntity toEntity(Email email) {
        var entity = new EmailEntity();
        entity.setId(email.getId());
        entity.setMessageId(email.getMessageId());
        entity.setOwnerRef(email.getOwnerRef());
        entity.setEmailFrom(email.getFrom());
        entity.setEmailTo(email.getTo());
        entity.setSubject(email.getSubject());
        entity.setText(email.getBody());
        entity.setSendDateEmail(email.getSentAt());
        entity.setStatusEmail(email.getStatus());
        return entity;
    }

    private Email toDomain(EmailEntity entity) {
        return Email.reconstitute(
                entity.getId(), entity.getMessageId(), entity.getOwnerRef(), entity.getEmailFrom(), entity.getEmailTo(),
                entity.getSubject(), entity.getText(), entity.getSendDateEmail(), entity.getStatusEmail()
        );
    }
}
