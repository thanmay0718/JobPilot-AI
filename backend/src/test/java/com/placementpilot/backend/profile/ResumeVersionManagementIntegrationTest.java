package com.placementpilot.backend.profile;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.profile.service.ResumeService;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ResumeVersionManagementIntegrationTest {

    @Autowired private ResumeService resumeService;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserProfileRepository userProfileRepository;

    private static final byte[] MINIMAL_PDF = ("%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n"
            + "trailer << /Root 1 0 R >>\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);

    @Test
    void versioningRenameNeverReusesDeletedVersionNumbersAndEnforcesOwnership() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("ver-owner-" + s);
        User other = createUser("ver-other-" + s);

        var v1 = resumeService.upload(owner.getId(), mockPdf("orig-" + s + ".pdf"), true);
        assertThat(v1.versionNumber()).isEqualTo(1);
        assertThat(v1.primary()).isTrue();

        // Rename updates displayName without changing original fileName
        var renamed = resumeService.rename(owner.getId(), v1.id(), "  Java Backend Developer  ");
        assertThat(renamed.displayName()).isEqualTo("Java Backend Developer");
        assertThat(renamed.fileName()).isEqualTo("orig-" + s + ".pdf");

        // Invalid blank rename rejected
        assertThatThrownBy(() -> resumeService.rename(owner.getId(), v1.id(), "   "))
                .isInstanceOf(BusinessValidationException.class);

        // Cross-user rename & version upload rejected
        assertThatThrownBy(() -> resumeService.rename(other.getId(), v1.id(), "Hacked"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> resumeService.uploadVersion(other.getId(), v1.collectionId(), mockPdf("x.pdf"), "nope"))
                .isInstanceOf(ResourceNotFoundException.class);

        // Upload V2 and V3 — primary stays V1
        var v2 = resumeService.uploadVersion(owner.getId(), v1.collectionId(), mockPdf("v2-" + s + ".pdf"), "Updated projects");
        var v3 = resumeService.uploadVersion(owner.getId(), v1.collectionId(), mockPdf("v3-" + s + ".pdf"), "Added internship");
        assertThat(v2.versionNumber()).isEqualTo(2);
        assertThat(v3.versionNumber()).isEqualTo(3);
        assertThat(v2.primary()).isFalse();
        assertThat(v3.primary()).isFalse();
        assertThat(v2.displayName()).isEqualTo("Java Backend Developer");

        // Delete V2 -> next version MUST be V4 (never reuse 2)
        resumeService.delete(owner.getId(), v2.id());
        var v4 = resumeService.uploadVersion(owner.getId(), v1.collectionId(), mockPdf("v4-" + s + ".pdf"), "Polished skills");
        assertThat(v4.versionNumber()).isEqualTo(4);

        var history = resumeService.listVersions(owner.getId(), v1.id());
        assertThat(history).extracting("versionNumber").containsExactly(4, 3, 1);

        // Restore V4 as primary, then restore V1 as primary
        assertThat(resumeService.setPrimary(owner.getId(), v4.id()).primary()).isTrue();
        assertThat(resumeService.setPrimary(owner.getId(), v1.id()).primary()).isTrue();
        assertThat(resumeRepository.findByUserIdAndPrimaryTrue(owner.getId())).isPresent();
    }

    @Test
    void concurrentPrimarySelectionsLeaveAtMostOnePrimaryResume() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("conc-prim-" + s);

        var rA = resumeService.upload(owner.getId(), mockPdf("a-" + s + ".pdf"), true);
        var rB = resumeService.upload(owner.getId(), mockPdf("b-" + s + ".pdf"), false);
        var rC = resumeService.upload(owner.getId(), mockPdf("c-" + s + ".pdf"), false);
        assertThat(rA.primary()).isTrue();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<UUID> f1 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                resumeService.setPrimary(owner.getId(), rB.id());
                return rB.id();
            });
            Future<UUID> f2 = pool.submit(() -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                resumeService.setPrimary(owner.getId(), rC.id());
                return rC.id();
            });
            ready.await(5, TimeUnit.SECONDS);
            go.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        List<Resume> all = resumeRepository.findByUserIdOrderByUploadedAtDesc(owner.getId());
        long primaryCount = all.stream().filter(Resume::isPrimary).count();
        assertThat(primaryCount).isEqualTo(1L);
    }

    private MockMultipartFile mockPdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", MINIMAL_PDF);
    }

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u = userRepository.saveAndFlush(u);
        UserProfile p = new UserProfile();
        p.setUser(u);
        p.setFullName("Test " + prefix);
        userProfileRepository.saveAndFlush(p);
        return u;
    }
}
