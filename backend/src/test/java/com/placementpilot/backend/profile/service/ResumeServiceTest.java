package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.dto.ResumeResponse;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.storage.ResumeStorageService;
import com.placementpilot.backend.profile.storage.StoredResumeObject;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResumeServiceTest {

    private static final byte[] VALID_PDF =
            "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<<>>\n%%EOF\n"
                    .getBytes(StandardCharsets.US_ASCII);

    @Mock
    private ResumeRepository resumeRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ResumeStorageService resumeStorageService;
    @Mock
    private ProfileCompletionService profileCompletionService;

    private ResumeService resumeService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        resumeService = new ResumeService(
                resumeRepository,
                userRepository,
                resumeStorageService,
                profileCompletionService,
                new ResumeDocumentValidator(),
                4096L
        );
        userId = UUID.randomUUID();
    }

    @Test
    void uploadSucceedsForValidPdf() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", VALID_PDF);

        when(resumeStorageService.store(eq(userId), eq("resume.pdf"), any()))
                .thenReturn(new StoredResumeObject(ResumeStorageProvider.LOCAL, "user/key.pdf", "a".repeat(64), VALID_PDF.length));
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of());
        when(userRepository.getReferenceById(userId)).thenReturn(new User());
        when(resumeRepository.saveAndFlush(any(Resume.class))).thenAnswer(inv -> inv.getArgument(0));

        ResumeResponse response = resumeService.upload(userId, file, false);

        assertThat(response.fileName()).isEqualTo("resume.pdf");
        assertThat(response.contentType()).isEqualTo("application/pdf");
        assertThat(response.primary()).isTrue();
        verify(profileCompletionService).recalculate(userId);
    }

    @Test
    void uploadSucceedsForValidDoc() throws Exception {
        byte[] validDoc = buildSyntheticValidDoc();
        MockMultipartFile file = new MockMultipartFile("file", "resume.doc", "application/msword", validDoc);

        when(resumeStorageService.store(eq(userId), eq("resume.doc"), any()))
                .thenReturn(new StoredResumeObject(ResumeStorageProvider.LOCAL, "user/key.doc", "b".repeat(64), validDoc.length));
        when(userRepository.getReferenceById(userId)).thenReturn(new User());
        when(resumeRepository.saveAndFlush(any(Resume.class))).thenAnswer(inv -> inv.getArgument(0));

        ResumeResponse response = resumeService.upload(userId, file, true);

        assertThat(response.fileName()).isEqualTo("resume.doc");
        assertThat(response.contentType()).isEqualTo("application/msword");
    }

    @Test
    void uploadSucceedsForValidDocx() throws Exception {
        byte[] validDocx = buildZip(true);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "resume.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                validDocx
        );

        when(resumeStorageService.store(eq(userId), eq("resume.docx"), any()))
                .thenReturn(new StoredResumeObject(ResumeStorageProvider.LOCAL, "user/key.docx", "c".repeat(64), validDocx.length));
        when(userRepository.getReferenceById(userId)).thenReturn(new User());
        when(resumeRepository.saveAndFlush(any(Resume.class))).thenAnswer(inv -> inv.getArgument(0));

        ResumeResponse response = resumeService.upload(userId, file, true);

        assertThat(response.fileName()).isEqualTo("resume.docx");
        assertThat(response.contentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    @Test
    void uploadRejectsRandomFileRenamedToPdf() {
        MockMultipartFile random = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf", "not-a-pdf-at-all".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> resumeService.upload(userId, random, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("PDF header");

        MockMultipartFile disguised = new MockMultipartFile(
                "file", "disguised.pdf", "application/pdf", "%PDF-1.7\njust text".getBytes(StandardCharsets.US_ASCII)
        );
        assertThatThrownBy(() -> resumeService.upload(userId, disguised, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("malformed");

        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadRejectsRandomAndArbitraryOleFileRenamedToDoc() {
        MockMultipartFile random = new MockMultipartFile(
                "file", "fake.doc", "application/msword", "plain text".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> resumeService.upload(userId, random, true))
                .isInstanceOf(BusinessValidationException.class);

        byte[] arbitraryOle = buildOleHeaderWithoutWordStream();
        MockMultipartFile ole = new MockMultipartFile("file", "excel.doc", "application/msword", arbitraryOle);
        assertThatThrownBy(() -> resumeService.upload(userId, ole, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("not a valid Microsoft Word");

        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadRejectsArbitraryZipRenamedToDocx() throws Exception {
        byte[] nonDocxZip = buildZip(false);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "archive.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                nonDocxZip
        );

        assertThatThrownBy(() -> resumeService.upload(userId, file, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("word/document.xml");
        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadRejectsCorruptedZipRenamedToDocx() throws Exception {
        byte[] validZip = buildZip(true);
        byte[] corruptedZip = java.util.Arrays.copyOf(validZip, validZip.length / 2);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "corrupt.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                corruptedZip
        );

        assertThatThrownBy(() -> resumeService.upload(userId, file, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("corrupted");
        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadRejectsEmptyDocument() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        assertThatThrownBy(() -> resumeService.upload(userId, empty, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("empty");
        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadRejectsOversizedFile() {
        byte[] oversized = new byte[4097];
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf", oversized);

        assertThatThrownBy(() -> resumeService.upload(userId, file, true))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("maximum allowed size");
        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void uploadCleansUpStoredFileWhenDatabasePersistenceFails() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", VALID_PDF);

        when(resumeStorageService.store(eq(userId), eq("resume.pdf"), any()))
                .thenReturn(new StoredResumeObject(ResumeStorageProvider.LOCAL, "user/key.pdf", "a".repeat(64), VALID_PDF.length));
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of());
        when(userRepository.getReferenceById(userId)).thenReturn(new User());
        when(resumeRepository.saveAndFlush(any(Resume.class))).thenThrow(new DataIntegrityViolationException("DB fail"));

        assertThatThrownBy(() -> resumeService.upload(userId, file, false))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(resumeStorageService).delete("user/key.pdf");
    }

    @Test
    void deleteSucceedsAndRecalculatesProfileCompletion() throws Exception {
        UUID resumeId = UUID.randomUUID();
        Resume resume = buildResumeEntity(resumeId, "user/resume.pdf");
        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));

        resumeService.delete(userId, resumeId);

        verify(resumeStorageService).delete("user/resume.pdf");
        verify(resumeRepository).delete(resume);
        verify(resumeRepository).flush();
        verify(profileCompletionService).recalculate(userId);
    }

    @Test
    void deletePreservesDatabaseReferenceWhenStorageDeletionFailsAndAllowsRetry() throws Exception {
        UUID resumeId = UUID.randomUUID();
        Resume resume = buildResumeEntity(resumeId, "user/resume.pdf");
        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));
        doThrow(new IOException("disk locked")).when(resumeStorageService).delete("user/resume.pdf");

        assertThatThrownBy(() -> resumeService.delete(userId, resumeId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("user/resume.pdf");

        verify(resumeRepository, never()).delete(any());
        verify(profileCompletionService, never()).recalculate(any());

        // Retry succeeds once storage recovers
        doNothing().when(resumeStorageService).delete("user/resume.pdf");
        resumeService.delete(userId, resumeId);

        verify(resumeRepository).delete(resume);
        verify(profileCompletionService).recalculate(userId);
    }

    @Test
    void repeatedDeleteThrowsNotFoundSafelyWithoutTouchingStorage() {
        UUID resumeId = UUID.randomUUID();
        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resumeService.delete(userId, resumeId))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(resumeStorageService);
    }

    @Test
    void crossUserDeleteIsRejectedWithoutTouchingStorage() {
        UUID otherUserId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        when(resumeRepository.findByIdAndUserId(resumeId, otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resumeService.delete(otherUserId, resumeId))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(resumeStorageService);
        verify(resumeRepository, never()).delete(any());
    }

    private static Resume buildResumeEntity(UUID resumeId, String storageKey) {
        Resume resume = new Resume();
        resume.setId(resumeId);
        resume.setStorageKey(storageKey);
        resume.setFileName("resume.pdf");
        resume.setContentType("application/pdf");
        resume.setFileSizeBytes(128L);
        resume.setStorageProvider(ResumeStorageProvider.LOCAL);
        return resume;
    }

    private static byte[] buildOleHeaderWithoutWordStream() {
        byte[] data = new byte[1024];
        byte[] magic = new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
        System.arraycopy(magic, 0, data, 0, magic.length);
        data[26] = 0x03;
        data[27] = 0x00;
        data[28] = (byte) 0xFE;
        data[29] = (byte) 0xFF;
        data[30] = 0x09;
        data[31] = 0x00;
        byte[] workbook = "Workbook".getBytes(StandardCharsets.UTF_16LE);
        System.arraycopy(workbook, 0, data, 512, workbook.length);
        return data;
    }

    private static byte[] buildSyntheticValidDoc() {
        byte[] data = buildOleHeaderWithoutWordStream();
        byte[] wordStream = "WordDocument".getBytes(StandardCharsets.UTF_16LE);
        System.arraycopy(wordStream, 0, data, 512, wordStream.length);
        return data;
    }

    private static byte[] buildZip(boolean includeWordEntries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zipOut = new ZipOutputStream(baos)) {
            if (includeWordEntries) {
                zipOut.putNextEntry(new ZipEntry("[Content_Types].xml"));
                zipOut.write("<Types/>".getBytes(StandardCharsets.UTF_8));
                zipOut.closeEntry();

                zipOut.putNextEntry(new ZipEntry("word/document.xml"));
                zipOut.write("<w:document/>".getBytes(StandardCharsets.UTF_8));
                zipOut.closeEntry();
            } else {
                zipOut.putNextEntry(new ZipEntry("notes/hello.txt"));
                zipOut.write("arbitrary zip".getBytes(StandardCharsets.UTF_8));
                zipOut.closeEntry();
            }
        }
        return baos.toByteArray();
    }
}
