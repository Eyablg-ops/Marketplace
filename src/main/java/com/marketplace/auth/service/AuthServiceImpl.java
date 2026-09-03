//Register
//
//↓
//
//Create User
//
//↓
//
//Create UUID token
//
//↓
//
//Send Email
package com.marketplace.auth.service;

import com.marketplace.auth.dto.request.*;
import com.marketplace.auth.dto.response.*;
import com.marketplace.auth.entity.*;
import com.marketplace.auth.repository.UserRepository;
import com.marketplace.auth.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
    @RequiredArgsConstructor
    public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final VerificationTokenService verificationTokenService;
    private final EmailService emailService;
    private final PasswordResetTokenService passwordResetTokenService;

    @Override
    public RegisterResponse register(RegisterRequest request) {
        System.out.println("REGISTER CALLED");
        System.out.println("REGISTER EMAIL = " + request.getEmail());


        // 1. Check if email already exists
//        if (userRepository.existsByEmail(request.getEmail())) {
//            throw new RuntimeException("Email already exists");
//        }

        boolean exists = userRepository.existsByEmail(request.getEmail());

        System.out.println("EMAIL = " + request.getEmail());
        System.out.println("EXISTS = " + exists);

        if (exists) {
            throw new RuntimeException("Email already exists");
        }

        // 2. Create the user
        User user = User.builder()
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .role(Role.USER)
                .enabled(false)
                .provider(AuthProvider.LOCAL)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        // Save user
        userRepository.save(user);

// Create verification token
        VerificationToken verificationToken =
                verificationTokenService.createVerificationToken(user);

// Temporary (before email sending)
        System.out.println("================================");
        emailService.sendVerificationEmail(
                user.getEmail(),
                verificationToken.getToken()
        );
        System.out.println("================================");

        return RegisterResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .message("Registration successful. Please verify your email.")
                .build();
    }

    @Override
    public LoginResponse login(LoginRequest request) {

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() ->
                        new RuntimeException("Invalid email or password"));

        if (!passwordEncoder.matches(
                request.getPassword(),
                user.getPasswordHash())) {

            throw new RuntimeException("Invalid email or password");
        }
        if (!user.getEnabled()) {
            throw new RuntimeException("Please verify your email first.");
        }

        // Generate JWT
        String accessToken =
                jwtService.generateToken(user.getEmail());

        RefreshToken refreshToken =
                refreshTokenService.createRefreshToken(user);
        // Return response
        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken.getToken())
                .tokenType("Bearer")
                .expiresIn(900L)
                .build();
    }
    @Override
    public RefreshTokenResponse refreshToken(
            RefreshTokenRequest request) {

        System.out.println("========== REFRESH ==========");
        System.out.println(request.getRefreshToken());

        RefreshToken refreshToken =
                refreshTokenService.verifyRefreshToken(
                        request.getRefreshToken());

        System.out.println("Refresh verified");

        User user = refreshToken.getUser();

        System.out.println(user.getEmail());

        String accessToken =
                jwtService.generateToken(user.getEmail());

        System.out.println("New access token created");

        return RefreshTokenResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(900L)
                .build();
    }
    @Override
    public LogoutResponse logout(LogoutRequest request) {

        refreshTokenService.revokeRefreshToken(
                request.getRefreshToken());

        return LogoutResponse.builder()
                .message("Logout successful")
                .build();
    }
    @Override
    public void verifyEmail(String token) {

        verificationTokenService.verifyToken(token);

    }
    @Override
    public ForgotPasswordResponse forgotPassword(
            ForgotPasswordRequest request) {

        userRepository.findByEmail(request.getEmail())
                .ifPresent(user -> {

                    PasswordResetToken token =
                            passwordResetTokenService
                                    .createPasswordResetToken(user);

                    emailService.sendPasswordResetEmail(
                            user.getEmail(),
                            token.getToken()
                    );
                });

        return ForgotPasswordResponse.builder()
                .message("If this email exists, a password reset link has been sent.")
                .build();
    }

    @Override
    public ChangePasswordResponse changePassword(
            ChangePasswordRequest request,
            String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new RuntimeException("User not found"));

        if (!passwordEncoder.matches(
                request.getOldPassword(),
                user.getPasswordHash())) {

            throw new RuntimeException("Old password is incorrect");
        }

        user.setPasswordHash(
                passwordEncoder.encode(request.getNewPassword())
        );

        user.setUpdatedAt(LocalDateTime.now());

        userRepository.save(user);

        return ChangePasswordResponse.builder()
                .message("Password changed successfully")
                .build();
    }
    @Override
    public ResendVerificationResponse resendVerificationEmail(
            ResendVerificationRequest request
    ) {

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() ->
                        new RuntimeException("User not found"));

        if (user.getEnabled()) {
            throw new RuntimeException("Email already verified");
        }

        VerificationToken verificationToken =
                verificationTokenService.createVerificationToken(user);

        emailService.sendVerificationEmail(
                user.getEmail(),
                verificationToken.getToken()
        );

        return ResendVerificationResponse.builder()
                .message("Verification email sent successfully.")
                .build();
    }



}
