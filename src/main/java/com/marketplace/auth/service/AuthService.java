package com.marketplace.auth.service;

import com.marketplace.auth.dto.request.*;
import com.marketplace.auth.dto.response.*;

public interface AuthService {

    RegisterResponse register(RegisterRequest request);
    LoginResponse login(LoginRequest request);
    RefreshTokenResponse refreshToken(
            RefreshTokenRequest request);
    LogoutResponse logout(LogoutRequest request);
    void verifyEmail(String token);
    ForgotPasswordResponse forgotPassword(
            ForgotPasswordRequest request
    );
    ChangePasswordResponse changePassword(
            ChangePasswordRequest request,
            String email
    );
    ResendVerificationResponse resendVerificationEmail(
            ResendVerificationRequest request
    );




}