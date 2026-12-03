package com.chycode.auth;

import com.chycode.auth.JwtService.Token;
import com.chycode.common.ConflictException;
import java.util.Locale;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    static final int MIN_PASSWORD = 8;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;

    public AuthService(UserRepository users, PasswordEncoder passwords, JwtService jwt) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @Transactional
    public Token register(String email, String password) {
        String normalized = normalize(email);
        if (!normalized.matches("[^@\\s]+@[^@\\s]+")) throw new IllegalArgumentException("Enter a valid email address");
        if (password == null || password.length() < MIN_PASSWORD) {
            throw new IllegalArgumentException("Use a password of at least " + MIN_PASSWORD + " characters");
        }
        if (users.existsByEmail(normalized)) throw new ConflictException("An account with this email already exists");
        User user = users.save(new User(normalized, passwords.encode(password)));
        return jwt.issue(user);
    }

    @Transactional(readOnly = true)
    public Token login(String email, String password) {
        User user = users.findByEmail(normalize(email))
                .filter(u -> password != null && passwords.matches(password, u.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("Wrong email or password"));
        return jwt.issue(user);
    }

    private static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
