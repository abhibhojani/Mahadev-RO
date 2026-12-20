package in.aquarent.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    private final OwnerAccounts accounts;

    AuthController(OwnerAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/csrf")
    CsrfHeader csrf(CsrfToken token) {
        return new CsrfHeader(token.getHeaderName(), token.getToken());
    }

    @GetMapping("/me")
    OwnerProfile me(Authentication authentication) {
        return new OwnerProfile(authentication.getName());
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody PasswordChange change, Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) {
        if (!OwnerAccounts.validNewPassword(change.newPassword()) || change.newPassword().equals(change.currentPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!accounts.changePassword(authentication.getName(), change.currentPassword(), change.newPassword())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        new SecurityContextLogoutHandler().logout(request, response, authentication);
    }

    record CsrfHeader(String headerName, String token) {}
    record OwnerProfile(String username) {}
    record PasswordChange(@NotBlank @Size(max = 72) String currentPassword,
            @NotBlank @Size(max = 72) String newPassword) {}
}
