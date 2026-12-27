package com.placementpilot.backend.user.service;

import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.LoginRequest;
import com.placementpilot.backend.user.dto.LogoutRequest;
import com.placementpilot.backend.user.dto.RefreshTokenRequest;
import com.placementpilot.backend.user.dto.RegisterRequest;
import com.placementpilot.backend.user.dto.UserResponse;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.Role;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.entity.UserRole;
import com.placementpilot.backend.user.exception.DuplicateEmailException;
import com.placementpilot.backend.user.exception.InvalidCredentialsException;
import com.placementpilot.backend.user.repository.RoleRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.repository.UserRoleRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import com.placementpilot.backend.user.security.JwtService;
import com.placementpilot.backend.notification.service.LoginSecurityNotificationService.LoginSucceededEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Implements registration, login, JWT issuance, refresh-token rotation, and logout.
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final String DEFAULT_USER_ROLE = "USER";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserProfileRepository userProfileRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final PasswordService passwordService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final AuthenticationManager authenticationManager;
    private ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    public void setEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public AuthServiceImpl(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            UserProfileRepository userProfileRepository,
            NotificationPreferenceRepository notificationPreferenceRepository,
            PasswordService passwordService,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            AuthenticationManager authenticationManager
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.userProfileRepository = userProfileRepository;
        this.notificationPreferenceRepository = notificationPreferenceRepository;
        this.passwordService = passwordService;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.authenticationManager = authenticationManager;
    }

    @Override
    @Transactional
    public AuthResponse register(RegisterRequest request, String deviceInfo) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateEmailException();
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordService.hash(request.password()));
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setEmailVerified(false);

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateEmailException();
        }

        Role userRole = getOrCreateDefaultRole();
        UserRole assignment = new UserRole();
        assignment.setUser(user);
        assignment.setRole(userRole);
        userRoleRepository.save(assignment);

        String fullName = (request.firstName().trim() + " " + request.lastName().trim()).trim();
        UserProfile profile = new UserProfile();
        profile.setUser(user);
        profile.setFullName(fullName);
        profile.setExperienceLevel(ExperienceLevel.FRESHER);
        userProfileRepository.save(profile);

        NotificationPreference notificationPreference = new NotificationPreference();
        notificationPreference.setUser(user);
        notificationPreferenceRepository.save(notificationPreference);

        List<String> roles = List.of(userRole.getName());
        String accessToken = jwtService.generateAccessToken(user.getId(), roles);
        RefreshTokenService.IssuedRefreshToken refreshToken =
                refreshTokenService.issueNewTokenFamily(user, deviceInfo);

        return new AuthResponse(
                accessToken,
                refreshToken.rawToken(),
                jwtService.getAccessTokenExpirationMs(),
                toUserResponse(user, fullName, roles)
        );
    }

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request, String deviceInfo) {
        String normalizedEmail = normalizeEmail(request.email());
        Authentication auth;
        try {
            auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (AuthenticationException ex) {
            throw new InvalidCredentialsException();
        }

        CustomUserDetails principal = (CustomUserDetails) auth.getPrincipal();
        User user = userRepository.findById(principal.getId())
                .orElseThrow(InvalidCredentialsException::new);

        if (user.getAccountStatus() != AccountStatus.ACTIVE || user.getDeletedAt() != null) {
            throw new InvalidCredentialsException();
        }

        user.setLastLoginAt(Instant.now());
        user = userRepository.save(user);

        List<String> roles = loadRoleNames(user.getId());
        String fullName = loadFullName(user.getId());
        String accessToken = jwtService.generateAccessToken(user.getId(), roles);
        RefreshTokenService.IssuedRefreshToken refreshToken =
                refreshTokenService.issueNewTokenFamily(user, deviceInfo);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new LoginSucceededEvent(
                    UUID.randomUUID(),
                    user.getId(),
                    fullName,
                    user.getLastLoginAt(),
                    deviceInfo
            ));
        }

        return new AuthResponse(
                accessToken,
                refreshToken.rawToken(),
                jwtService.getAccessTokenExpirationMs(),
                toUserResponse(user, fullName, roles)
        );
    }

    @Override
    @Transactional(noRollbackFor = com.placementpilot.backend.user.exception.InvalidTokenException.class)
    public AuthResponse refresh(RefreshTokenRequest request, String deviceInfo) {
        RefreshTokenService.RotatedRefreshToken rotated =
                refreshTokenService.rotateRefreshToken(request.refreshToken(), deviceInfo);
        User user = rotated.user();

        List<String> roles = loadRoleNames(user.getId());
        String fullName = loadFullName(user.getId());
        String accessToken = jwtService.generateAccessToken(user.getId(), roles);

        return new AuthResponse(
                accessToken,
                rotated.rawToken(),
                jwtService.getAccessTokenExpirationMs(),
                toUserResponse(user, fullName, roles)
        );
    }

    @Override
    @Transactional
    public void logout(LogoutRequest request, Authentication authentication) {
        UUID authenticatedUserId = null;
        boolean isAdmin = false;
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails details) {
            authenticatedUserId = details.getId();
            isAdmin = details.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        }
        refreshTokenService.revokeToken(request.refreshToken(), authenticatedUserId, isAdmin);
    }

    @Override
    @Transactional
    public void logoutAll(UUID userId) {
        refreshTokenService.revokeAllUserTokens(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(InvalidCredentialsException::new);
        return toUserResponse(user, loadFullName(userId), loadRoleNames(userId));
    }

    private Role getOrCreateDefaultRole() {
        return roleRepository.findByName(DEFAULT_USER_ROLE)
                .orElseGet(() -> {
                    Role role = new Role();
                    role.setName(DEFAULT_USER_ROLE);
                    role.setDescription("Standard registered candidate role");
                    return roleRepository.saveAndFlush(role);
                });
    }

    private List<String> loadRoleNames(UUID userId) {
        return userRoleRepository.findByUserIdWithRole(userId).stream()
                .map(ur -> ur.getRole().getName())
                .toList();
    }

    private String loadFullName(UUID userId) {
        return userProfileRepository.findByUserId(userId)
                .map(UserProfile::getFullName)
                .orElse(null);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static UserResponse toUserResponse(User user, String fullName, List<String> roles) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                fullName,
                user.getAccountStatus(),
                user.isEmailVerified(),
                roles,
                user.getLastLoginAt(),
                user.getCreatedAt()
        );
    }
}
