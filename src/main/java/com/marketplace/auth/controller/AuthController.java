package com.marketplace.auth.controller;

import com.marketplace.auth.dto.request.*;
import com.marketplace.auth.dto.response.*;
import com.marketplace.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {


    private final AuthService authService;

    @PostMapping("/register")
    public RegisterResponse register(@RequestBody RegisterRequest request) {
        return authService.register(request);
    }
    @PostMapping("/login")
    public LoginResponse login(
            //@valid
            @RequestBody LoginRequest request
    ) {
        return authService.login(request);
    }
    @PostMapping("/refresh")
    public ResponseEntity<RefreshTokenResponse> refreshToken(
            @RequestBody RefreshTokenRequest request) {

        System.out.println("REFRESH ENDPOINT CALLED");

        return ResponseEntity.ok(
                authService.refreshToken(request)
        );
    }
    @PostMapping("/logout")
    public ResponseEntity<LogoutResponse> logout(
            @RequestBody LogoutRequest request) {

        return ResponseEntity.ok(
                authService.logout(request)
        );
    }

    @GetMapping("/verify")
    public ResponseEntity<String> verifyEmail(
            @RequestParam String token
    ){

        authService.verifyEmail(token);

        return ResponseEntity.ok(
                "Email verified successfully"
        );
    }
    @PostMapping("/forgot-password")
    public ResponseEntity<ForgotPasswordResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {

        return ResponseEntity.ok(
                authService.forgotPassword(request)
        );
    }
    @PostMapping("/change-password")
    public ResponseEntity<ChangePasswordResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication
    ) {

        return ResponseEntity.ok(
                authService.changePassword(
                        request,
                        authentication.getName()
                )
        );
    }
    @PostMapping("/resend-verification")
    public ResponseEntity<ResendVerificationResponse> resendVerificationEmail(
            @Valid @RequestBody ResendVerificationRequest request
    ) {

        return ResponseEntity.ok(
                authService.resendVerificationEmail(request)
        );

    }

}