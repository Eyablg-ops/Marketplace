package com.marketplace.auth.service;

import com.marketplace.auth.entity.PasswordResetToken;
import com.marketplace.auth.entity.User;
import com.marketplace.auth.repository.PasswordResetTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PasswordResetTokenServiceImpl
        implements PasswordResetTokenService {

    private final PasswordResetTokenRepository repository;

    @Override
    public PasswordResetToken createPasswordResetToken(User user) {

        repository.findByUserId(user.getId())
                .ifPresent(repository::delete);

        PasswordResetToken token =
                PasswordResetToken.builder()
                        .token(UUID.randomUUID().toString())
                        .user(user)
                        .expiryDate(
                                LocalDateTime.now().plusMinutes(30)
                        )
                        .build();

        return repository.save(token);
    }
}