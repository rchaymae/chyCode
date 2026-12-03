package com.chycode.auth;

import com.chycode.auth.JwtService.Token;
import com.chycode.common.ApiError;
import java.security.Principal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Accounts and tokens. Only enforced when chycode.security.auth-enabled is true. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    public record Credentials(String email, String password) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Token register(@RequestBody Credentials body) {
        return auth.register(body.email(), body.password());
    }

    @PostMapping("/login")
    public Token login(@RequestBody Credentials body) {
        return auth.login(body.email(), body.password());
    }

    @GetMapping("/me")
    public Map<String, Object> me(Principal principal) {
        return Map.of("email", principal == null ? "" : principal.getName(), "authenticated", principal != null);
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ApiError> badCredentials(BadCredentialsException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError(401, e.getMessage()));
    }
}
