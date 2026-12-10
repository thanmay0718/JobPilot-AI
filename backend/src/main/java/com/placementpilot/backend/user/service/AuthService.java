package com.placementpilot.backend.user.service;

import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.LoginRequest;
import com.placementpilot.backend.user.dto.LogoutRequest;
import com.placementpilot.backend.user.dto.RefreshTokenRequest;
import com.placementpilot.backend.user.dto.RegisterRequest;
import com.placementpilot.backend.user.dto.UserResponse;
import org.springframework.security.core.Authentication;

import java.util.UUID;

/**
 * Core authentication and session lifecycle contract.
 */
public interface AuthService {

    AuthResponse register(RegisterRequest request, String deviceInfo);

    AuthResponse login(LoginRequest request, String deviceInfo);

    AuthResponse refresh(RefreshTokenRequest request, String deviceInfo);

    void logout(LogoutRequest request, Authentication authentication);

    void logoutAll(UUID userId);

    UserResponse getCurrentUser(UUID userId);
}
