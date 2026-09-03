package com.marketplace.auth.service;

import com.marketplace.auth.entity.RefreshToken;
import com.marketplace.auth.entity.User;
import com.marketplace.auth.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

//    @Override
//    public RefreshToken createRefreshToken(User user) {
//
//        // Delete the old refresh token (Option B)
//        refreshTokenRepository.findByUser(user)
//                .ifPresent(refreshTokenRepository::delete);
//
//        RefreshToken refreshToken = RefreshToken.builder()
//                .token(UUID.randomUUID().toString())
//                .user(user)
//                .revoked(false)
//                .createdAt(LocalDateTime.now())
//                .expiryDate(
//                        LocalDateTime.now()
//                                .plusSeconds(refreshExpiration / 1000)
//                )
//                .build();
//
//        return refreshTokenRepository.save(refreshToken);
//    }
    @Override
    public RefreshToken createRefreshToken(User user) {

        System.out.println("Creating refresh token...");

        refreshTokenRepository.findByUser(user)
                .ifPresent(refreshTokenRepository::delete);

        RefreshToken refreshToken = RefreshToken.builder()
                .token(UUID.randomUUID().toString())
                .user(user)
                .revoked(false)
                .createdAt(LocalDateTime.now())
                .expiryDate(
                        LocalDateTime.now()
                                .plusSeconds(refreshExpiration / 1000)
                )
                .build();

        System.out.println("Saving refresh token...");

        return refreshTokenRepository.save(refreshToken);
    }

    @Override
    public RefreshToken verifyRefreshToken(String token) {

        RefreshToken refreshToken =
                refreshTokenRepository.findByToken(token)
                        .orElseThrow(() ->
                                new RuntimeException("Refresh token not found"));

        if (refreshToken.getRevoked()) {
            throw new RuntimeException("Refresh token revoked");
        }

        if (refreshToken.getExpiryDate().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Refresh token expired");
        }

        return refreshToken;
    }
    @Override
    public void revokeRefreshToken(String token) {

        RefreshToken refreshToken =
                refreshTokenRepository.findByToken(token)
                        .orElseThrow(() ->
                                new RuntimeException("Refresh token not found"));

        refreshToken.setRevoked(true);

        refreshTokenRepository.save(refreshToken);
    }

}