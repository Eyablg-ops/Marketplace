package com.marketplace.auth.service;

import com.marketplace.auth.entity.User;
import com.marketplace.auth.entity.VerificationToken;
import com.marketplace.auth.repository.UserRepository;
import com.marketplace.auth.repository.VerificationTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VerificationTokenServiceImpl
        implements VerificationTokenService {

    private final VerificationTokenRepository repository;
    private final UserRepository userRepository;

    @Override
    public VerificationToken createVerificationToken(User user) {

        VerificationToken token =
                VerificationToken.builder()
                        .token(UUID.randomUUID().toString())
                        .user(user)
                        .expiryDate(LocalDateTime.now().plusHours(24))
                        .build();

        return repository.save(token);
    }

    //    @Override
//    public User verifyToken(String token) {
//
//        VerificationToken verificationToken =
//                repository.findByToken(token)
//                        .orElseThrow(() ->
//                                new RuntimeException("Invalid verification token"));
//
//        if (verificationToken.getExpiryDate().isBefore(LocalDateTime.now())) {
//            throw new RuntimeException("Verification token expired");
//        }
//
//        User user = verificationToken.getUser();
//
//        user.setEnabled(true);
//
//        userRepository.save(user);
//
//        repository.delete(verificationToken);
//
//        return user;
//    }
    @Override
    public void verifyToken(String token) {

        VerificationToken verificationToken =
                repository.findByToken(token)
                        .orElseThrow(() ->
                                new RuntimeException("Invalid verification token"));

        if (verificationToken.getExpiryDate().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Verification token expired");
        }

        User user = verificationToken.getUser();

        user.setEnabled(true);

        userRepository.save(user);

        repository.delete(verificationToken);
    }
}