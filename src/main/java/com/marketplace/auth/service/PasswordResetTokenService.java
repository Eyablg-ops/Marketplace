package com.marketplace.auth.service;

import com.marketplace.auth.entity.PasswordResetToken;
import com.marketplace.auth.entity.User;

public interface PasswordResetTokenService {

    PasswordResetToken createPasswordResetToken(User user);

}