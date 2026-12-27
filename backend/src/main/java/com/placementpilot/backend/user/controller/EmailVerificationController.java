package com.placementpilot.backend.user.controller;

import com.placementpilot.backend.user.security.CustomUserDetails;
import com.placementpilot.backend.user.service.EmailVerificationService;
import com.placementpilot.backend.user.service.EmailVerificationService.VerificationConfirmResult;
import com.placementpilot.backend.user.service.EmailVerificationService.VerificationRequestResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/email-verification")
@Tag(name = "Email Verification", description = "Secure single-use email verification workflow")
public class EmailVerificationController {

    private final EmailVerificationService verificationService;

    public EmailVerificationController(EmailVerificationService verificationService) {
        this.verificationService = verificationService;
    }

    public record ConfirmVerificationRequest(
            @NotBlank(message = "Verification token is required")
            @Size(max = 200)
            String token
    ) {
    }

    @PostMapping("/request")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Request a single-use email verification link for the authenticated account")
    public ResponseEntity<VerificationRequestResult> request(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(verificationService.requestVerification(principal.getId()));
    }

    @PostMapping("/confirm")
    @Operation(summary = "Explicitly confirm email ownership using a single-use token (POST only)")
    public ResponseEntity<VerificationConfirmResult> confirm(@Valid @RequestBody ConfirmVerificationRequest request) {
        return ResponseEntity.ok(verificationService.confirmVerification(request.token()));
    }
}
