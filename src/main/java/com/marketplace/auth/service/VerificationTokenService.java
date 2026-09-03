package com.marketplace.auth.service;


import com.marketplace.auth.entity.User;
import com.marketplace.auth.entity.VerificationToken;

public interface VerificationTokenService {

    VerificationToken createVerificationToken(User user);

    void verifyToken(String token);


}
