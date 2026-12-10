package com.placementpilot.backend;

import com.placementpilot.backend.auth.entity.RefreshToken;
import com.placementpilot.backend.auth.repository.RefreshTokenRepository;
import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.LoginRequest;
import com.placementpilot.backend.user.dto.LogoutRequest;
import com.placementpilot.backend.user.dto.RefreshTokenRequest;
import com.placementpilot.backend.user.dto.RegisterRequest;
import com.placementpilot.backend.user.dto.UserResponse;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.service.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration tests for registration, login, JWT access, RBAC,
 * refresh-token rotation with reuse detection, and logout.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;

    @Test
    void registerNormalizesEmailAssignsUserRoleAndDoesNotLeakPassword() {
        RegisterRequest request = new RegisterRequest(
                "  Candidate.Reg@Example.COM ",
                "StrongPassword123!",
                "Candidate",
                "User"
        );

        ResponseEntity<String> rawResponse = restTemplate.postForEntity("/api/v1/auth/register", request, String.class);
        assertThat(rawResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(rawResponse.getBody()).doesNotContain("StrongPassword123!");
        assertThat(rawResponse.getBody()).doesNotContain("passwordHash");

        ResponseEntity<AuthResponse> dupResponse = restTemplate.postForEntity("/api/v1/auth/register", request, AuthResponse.class);
        assertThat(dupResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        User persisted = userRepository.findByEmailIgnoreCase("candidate.reg@example.com").orElseThrow();
        assertThat(persisted.getPasswordHash()).startsWith("$2");
        assertThat(persisted.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void loginAuthenticatesActiveUserRejectsInvalidAndSuspendedAccounts() {
        RegisterRequest register = new RegisterRequest(
                "login.user@example.com",
                "StrongPassword123!",
                "Login",
                "Tester"
        );
        ResponseEntity<AuthResponse> reg = restTemplate.postForEntity("/api/v1/auth/register", register, AuthResponse.class);
        assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<AuthResponse> loginOk = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("  LOGIN.USER@example.com ", "StrongPassword123!"),
                AuthResponse.class
        );
        assertThat(loginOk.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginOk.getBody()).isNotNull();
        assertThat(loginOk.getBody().accessToken()).isNotBlank();
        assertThat(loginOk.getBody().refreshToken()).isNotBlank();
        assertThat(loginOk.getBody().user().roles()).containsExactly("USER");

        // Wrong password and unknown email return identical 401
        ResponseEntity<String> wrongPass = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("login.user@example.com", "WrongPassword123!"),
                String.class
        );
        ResponseEntity<String> unknownEmail = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("nobody@example.com", "StrongPassword123!"),
                String.class
        );
        assertThat(wrongPass.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Suspended account is rejected
        User user = userRepository.findByEmailIgnoreCase("login.user@example.com").orElseThrow();
        user.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.saveAndFlush(user);

        ResponseEntity<String> suspendedLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("login.user@example.com", "StrongPassword123!"),
                String.class
        );
        assertThat(suspendedLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void jwtProtectsMeEndpointAndEnforcesAdminRoleBoundary() {
        ResponseEntity<String> unauth = restTemplate.getForEntity("/api/v1/auth/me", String.class);
        assertThat(unauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        RegisterRequest register = new RegisterRequest(
                "rbac.user@example.com",
                "StrongPassword123!",
                "Rbac",
                "User"
        );
        AuthResponse auth = restTemplate.postForEntity("/api/v1/auth/register", register, AuthResponse.class).getBody();
        assertThat(auth).isNotNull();

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(auth.accessToken());

        ResponseEntity<UserResponse> me = restTemplate.exchange(
                "/api/v1/auth/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                UserResponse.class
        );
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody()).isNotNull();
        assertThat(me.getBody().email()).isEqualTo("rbac.user@example.com");

        ResponseEntity<String> adminAttempt = restTemplate.exchange(
                "/api/v1/admin/users",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(adminAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void refreshTokenRotatesAndDetectsReuseByRevokingFamily() {
        RegisterRequest register = new RegisterRequest(
                "refresh.user@example.com",
                "StrongPassword123!",
                "Refresh",
                "User"
        );
        AuthResponse initial = restTemplate.postForEntity("/api/v1/auth/register", register, AuthResponse.class).getBody();
        assertThat(initial).isNotNull();

        // Raw refresh token is hashed in DB, never stored in plaintext
        String rawToken1 = initial.refreshToken();
        assertThat(refreshTokenRepository.findByTokenHash(rawToken1)).isEmpty();
        RefreshToken stored1 = refreshTokenRepository.findByTokenHash(RefreshTokenService.sha256Hex(rawToken1))
                .orElseThrow();
        assertThat(stored1.isRevoked()).isFalse();

        // Rotate token1 -> token2
        ResponseEntity<AuthResponse> rotatedResp = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(rawToken1),
                AuthResponse.class
        );
        assertThat(rotatedResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rotatedResp.getBody()).isNotNull();
        String rawToken2 = rotatedResp.getBody().refreshToken();
        assertThat(rawToken2).isNotEqualTo(rawToken1);

        // Reuse of rotated token1 must fail AND revoke token2 in the same family
        ResponseEntity<String> reuseAttempt = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(rawToken1),
                String.class
        );
        assertThat(reuseAttempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> token2AfterReuse = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(rawToken2),
                String.class
        );
        assertThat(token2AfterReuse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logoutRevokesOwnTokenDoesNotRevokeOtherUsersTokenAndSupportsLogoutAll() {
        AuthResponse userA = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("logout.a@example.com", "StrongPassword123!", "User", "A"),
                AuthResponse.class
        ).getBody();
        AuthResponse userB = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("logout.b@example.com", "StrongPassword123!", "User", "B"),
                AuthResponse.class
        ).getBody();
        assertThat(userA).isNotNull();
        assertThat(userB).isNotNull();

        // Authenticated User A cannot revoke User B's refresh token
        HttpHeaders headersA = new HttpHeaders();
        headersA.setBearerAuth(userA.accessToken());
        ResponseEntity<Void> crossRevoke = restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(new LogoutRequest(userB.refreshToken()), headersA),
                Void.class
        );
        assertThat(crossRevoke.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // User B's token still works
        ResponseEntity<AuthResponse> userBRefresh = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(userB.refreshToken()),
                AuthResponse.class
        );
        assertThat(userBRefresh.getStatusCode()).isEqualTo(HttpStatus.OK);

        // User A logs out their own token -> 204, and subsequent refresh -> 401
        ResponseEntity<Void> logoutA = restTemplate.postForEntity(
                "/api/v1/auth/logout",
                new LogoutRequest(userA.refreshToken()),
                Void.class
        );
        assertThat(logoutA.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> refreshAAfterLogout = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(userA.refreshToken()),
                String.class
        );
        assertThat(refreshAAfterLogout.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // User B logs out all sessions
        HttpHeaders headersB = new HttpHeaders();
        headersB.setBearerAuth(userBRefresh.getBody().accessToken());
        ResponseEntity<Void> logoutAllB = restTemplate.exchange(
                "/api/v1/auth/logout-all",
                HttpMethod.POST,
                new HttpEntity<>(headersB),
                Void.class
        );
        assertThat(logoutAllB.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> refreshBAfterLogoutAll = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                new RefreshTokenRequest(userBRefresh.getBody().refreshToken()),
                String.class
        );
        assertThat(refreshBAfterLogoutAll.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
