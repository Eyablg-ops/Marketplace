package com.marketplace.auth.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {

    @GetMapping("/api/v1/users/me")
    public String me() {
        return "Welcome authenticated user!";
    }

}