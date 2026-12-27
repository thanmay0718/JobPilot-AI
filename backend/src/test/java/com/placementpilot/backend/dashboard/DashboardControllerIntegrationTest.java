package com.placementpilot.backend.dashboard;

import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private UserProfileRepository profileRepository;

    @Test
    void rejectsUnauthenticatedAndReturnsSafeZeroedSummaryForNewUser() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary")).andExpect(status().isUnauthorized());

        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("dash-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(false);
        u = userRepository.saveAndFlush(u);

        UserProfile p = new UserProfile();
        p.setUser(u);
        p.setFullName("Dash Tester");
        profileRepository.saveAndFlush(p);

        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        mockMvc.perform(get("/api/v1/dashboard/summary").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qualifiedMatches").value(0))
                .andExpect(jsonPath("$.unreadNotifications").value(0))
                .andExpect(jsonPath("$.applicationStats.totalSubmitted").value(0))
                .andExpect(jsonPath("$.onboardingStatus.onboardingCompleted").value(false));
    }
}
