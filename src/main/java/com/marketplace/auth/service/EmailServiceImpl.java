package com.marketplace.auth.service;


import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {


    private final JavaMailSender mailSender;


    @Value("${spring.mail.username}")
    private String fromEmail;



    @Override
    public void sendVerificationEmail(
            String email,
            String token
    ) {


        try {

            MimeMessage message =
                    mailSender.createMimeMessage();


            MimeMessageHelper helper =
                    new MimeMessageHelper(
                            message,
                            true
                    );


            helper.setFrom(fromEmail);

            helper.setTo(email);

            helper.setSubject(
                    "Verify your Marketplace account"
            );


            String link =
                    "http://localhost:8080/api/v1/auth/verify?token="
                            + token;


            String content =
                    """
                    <h2>Welcome to Marketplace</h2>
                    
                    <p>
                    Please verify your email address.
                    </p>
                    
                    <a href="%s">
                    Verify Email
                    </a>
                    """.formatted(link);



            helper.setText(
                    content,
                    true
            );


            mailSender.send(message);


        } catch (MessagingException e) {

            throw new RuntimeException(
                    "Error sending email"
            );
        }

    }
    @Override
    public void sendPasswordResetEmail(
            String email,
            String token
    ) {

        try {

            MimeMessage message =
                    mailSender.createMimeMessage();

            MimeMessageHelper helper =
                    new MimeMessageHelper(
                            message,
                            true
                    );

            helper.setFrom(fromEmail);

            helper.setTo(email);

            helper.setSubject(
                    "Reset your password"
            );

            String link =
                    "http://localhost:8080/api/v1/auth/reset-password?token="
                            + token;

            String content =
                    """
                    <h2>Password Reset</h2>
    
                    <p>
                    Click the button below to reset your password.
                    </p>
    
                    <a href="%s">
                    Reset Password
                    </a>
                    """.formatted(link);

            helper.setText(
                    content,
                    true
            );

            mailSender.send(message);

        } catch (MessagingException e) {

            throw new RuntimeException(
                    "Error sending password reset email"
            );
        }
    }
}