package com.marketplace.auth.security;

import com.marketplace.auth.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        System.out.println("Authorization Header = " + authHeader);

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }
        //important for testing in postman trim() to eliminate the space
        String jwt = authHeader.substring(7).trim();
        System.out.println("JWT = [" + jwt + "]");
        System.out.println("Length = " + jwt.length());

        String email = jwtService.extractUsername(jwt);
        System.out.println("Email = " + email);

        if (email != null &&
                SecurityContextHolder.getContext().getAuthentication() == null) {
            var userEntity = userRepository.findByEmail(email)
                    .orElse(null);
            System.out.println("User found = " + (userEntity != null));

            if (userEntity != null &&
                    jwtService.isTokenValid(jwt, userEntity.getEmail())) {

                UserDetails userDetails = User.builder()
                        .username(userEntity.getEmail())
                        .password(userEntity.getPasswordHash())
                        .authorities("ROLE_" + userEntity.getRole().name())
                        .build();

                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(
                                userDetails,
                                null,
                                userDetails.getAuthorities());

                authToken.setDetails(
                        new WebAuthenticationDetailsSource()
                                .buildDetails(request));

                SecurityContextHolder
                        .getContext()
                        .setAuthentication(authToken);
                System.out.println("Authentication stored!");
            }
        }

        filterChain.doFilter(request, response);
    }
}