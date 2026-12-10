package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import org.springframework.stereotype.Component;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Streaming structural validator for uploaded resume documents (PDF, DOC, DOCX).
 * Validates magic bytes and internal container/document structure without loading full files into memory.
 */
@Component
public class ResumeDocumentValidator {

    private static final int BUFFER_SIZE = 8192;
    private static final int MAX_ZIP_ENTRIES = 2000;
    private static final int TAIL_WINDOW_SIZE = 32;
    private static final int PDF_EOF_TAIL_LIMIT = 1024;

    private static final byte[] PDF_PREFIX = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] DOC_MAGIC = new byte[]{
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final byte[] DOCX_ZIP_MAGIC = new byte[]{0x50, 0x4B, 0x03, 0x04};
    private static final byte[] WORD_DOCUMENT_UTF16LE = "WordDocument".getBytes(StandardCharsets.UTF_16LE);
    private static final byte[] PDF_OBJ_MARKER = "obj".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PDF_ENDOBJ_MARKER = "endobj".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PDF_EOF_MARKER = "%%EOF".getBytes(StandardCharsets.US_ASCII);

    @FunctionalInterface
    public interface InputStreamSupplier {
        InputStream open() throws IOException;
    }

    public String validateAndDetectContentType(
            String extension,
            InputStreamSupplier streamSupplier,
            long maxFileSizeBytes
    ) {
        return switch (extension) {
            case "pdf" -> {
                validatePdf(streamSupplier, maxFileSizeBytes);
                yield "application/pdf";
            }
            case "doc" -> {
                validateDoc(streamSupplier, maxFileSizeBytes);
                yield "application/msword";
            }
            case "docx" -> {
                validateDocx(streamSupplier, maxFileSizeBytes);
                yield "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
            default -> throw new BusinessValidationException("Unsupported resume format. Allowed: PDF, DOC, DOCX.");
        };
    }

    private void validatePdf(InputStreamSupplier streamSupplier, long maxFileSizeBytes) {
        byte[] header = new byte[16];
        int headerLen = 0;
        long totalBytes = 0;
        boolean sawObj = false;
        boolean sawEndObj = false;
        long lastEofEndOffset = -1;
        byte[] overlap = new byte[0];
        byte[] buffer = new byte[BUFFER_SIZE];

        try (InputStream in = new BoundedInputStream(streamSupplier.open(), maxFileSizeBytes)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (headerLen < header.length) {
                    int copy = Math.min(read, header.length - headerLen);
                    System.arraycopy(buffer, 0, header, headerLen, copy);
                    headerLen += copy;
                }

                byte[] window = concat(overlap, buffer, read);
                if (!sawObj && indexOf(window, PDF_OBJ_MARKER) >= 0) {
                    sawObj = true;
                }
                if (!sawEndObj && indexOf(window, PDF_ENDOBJ_MARKER) >= 0) {
                    sawEndObj = true;
                }
                int eofIdx = lastIndexOf(window, PDF_EOF_MARKER);
                if (eofIdx >= 0) {
                    long windowStartOffset = totalBytes - overlap.length;
                    lastEofEndOffset = windowStartOffset + eofIdx + PDF_EOF_MARKER.length;
                }

                totalBytes += read;
                int keep = Math.min(TAIL_WINDOW_SIZE, window.length);
                overlap = Arrays.copyOfRange(window, window.length - keep, window.length);
            }
        } catch (BusinessValidationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to read uploaded PDF file.");
        }

        if (totalBytes == 0) {
            throw new BusinessValidationException("Resume file must not be empty.");
        }
        if (headerLen < 8 || !startsWith(header, PDF_PREFIX)
                || (header[5] != '1' && header[5] != '2')
                || header[6] != '.'
                || header[7] < '0' || header[7] > '9') {
            throw new BusinessValidationException("File content does not match a valid PDF header.");
        }
        if (!sawObj || !sawEndObj || lastEofEndOffset < 0 || (totalBytes - lastEofEndOffset) > PDF_EOF_TAIL_LIMIT) {
            throw new BusinessValidationException("Uploaded PDF file is malformed or structurally incomplete.");
        }
    }

    private void validateDoc(InputStreamSupplier streamSupplier, long maxFileSizeBytes) {
        byte[] header = new byte[512];
        int headerLen = 0;
        long totalBytes = 0;
        boolean sawWordDocument = false;
        byte[] overlap = new byte[0];
        byte[] buffer = new byte[BUFFER_SIZE];

        try (InputStream in = new BoundedInputStream(streamSupplier.open(), maxFileSizeBytes)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (headerLen < header.length) {
                    int copy = Math.min(read, header.length - headerLen);
                    System.arraycopy(buffer, 0, header, headerLen, copy);
                    headerLen += copy;
                }

                byte[] window = concat(overlap, buffer, read);
                if (!sawWordDocument && indexOf(window, WORD_DOCUMENT_UTF16LE) >= 0) {
                    sawWordDocument = true;
                }

                totalBytes += read;
                int keep = Math.min(TAIL_WINDOW_SIZE, window.length);
                overlap = Arrays.copyOfRange(window, window.length - keep, window.length);
            }
        } catch (BusinessValidationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to read uploaded DOC file.");
        }

        if (totalBytes == 0) {
            throw new BusinessValidationException("Resume file must not be empty.");
        }
        if (headerLen < 512 || !startsWith(header, DOC_MAGIC)) {
            throw new BusinessValidationException("File content does not match OLE2 DOC format.");
        }
        // Validate OLE2 little-endian byte order (0xFFFE) and valid sector shift (9 or 12)
        boolean validByteOrder = header[28] == (byte) 0xFE && header[29] == (byte) 0xFF;
        boolean validSectorShift = (header[30] == 0x09 || header[30] == 0x0C) && header[31] == 0x00;
        if (!validByteOrder || !validSectorShift || !sawWordDocument) {
            throw new BusinessValidationException("Uploaded file is not a valid Microsoft Word (.doc) document.");
        }
    }

    private void validateDocx(InputStreamSupplier streamSupplier, long maxFileSizeBytes) {
        byte[] magic = new byte[DOCX_ZIP_MAGIC.length];
        long totalBytes = 0;
        try (InputStream in = new BoundedInputStream(streamSupplier.open(), maxFileSizeBytes)) {
            int magicRead = in.readNBytes(magic, 0, magic.length);
            totalBytes += magicRead;
            if (magicRead == 0) {
                throw new BusinessValidationException("Resume file must not be empty.");
            }
            if (magicRead < DOCX_ZIP_MAGIC.length || !Arrays.equals(magic, DOCX_ZIP_MAGIC)) {
                throw new BusinessValidationException("File content does not match DOCX (ZIP) format.");
            }
            byte[] drain = new byte[BUFFER_SIZE];
            while (in.read(drain) != -1) {
                // BoundedInputStream enforces maxFileSizeBytes on full stream
            }
        } catch (BusinessValidationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to read uploaded DOCX file.");
        }

        boolean hasContentTypes = false;
        boolean hasWordDocument = false;
        int entryCount = 0;
        long totalUncompressed = 0;
        long maxUncompressed = Math.max(maxFileSizeBytes * 10L, 1024L * 1024L);
        byte[] buffer = new byte[BUFFER_SIZE];

        try (ZipInputStream zipIn = new ZipInputStream(new BoundedInputStream(streamSupplier.open(), maxFileSizeBytes))) {
            ZipEntry entry;
            while ((entry = zipIn.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw new BusinessValidationException("Uploaded DOCX archive contains too many entries.");
                }
                String name = entry.getName();
                if ("[Content_Types].xml".equals(name)) {
                    hasContentTypes = true;
                } else if ("word/document.xml".equals(name)) {
                    hasWordDocument = true;
                }

                int read;
                while ((read = zipIn.read(buffer)) != -1) {
                    totalUncompressed += read;
                    if (totalUncompressed > maxUncompressed) {
                        throw new BusinessValidationException("Uploaded DOCX archive exceeds safe uncompressed size limit.");
                    }
                }
                zipIn.closeEntry();
            }
        } catch (BusinessValidationException ex) {
            throw ex;
        } catch (ZipException | EOFException | IllegalArgumentException ex) {
            throw new BusinessValidationException("Uploaded DOCX file is corrupted or not a valid ZIP archive.");
        } catch (IOException ex) {
            throw new BusinessValidationException("Unable to validate uploaded DOCX archive.");
        }

        if (entryCount == 0 || !hasContentTypes || !hasWordDocument) {
            throw new BusinessValidationException("Uploaded file is not a valid DOCX document (missing word/document.xml).");
        }
    }

    private static byte[] concat(byte[] prefix, byte[] buf, int len) {
        byte[] result = new byte[prefix.length + len];
        System.arraycopy(prefix, 0, result, 0, prefix.length);
        System.arraycopy(buf, 0, result, prefix.length, len);
        return result;
    }

    private static boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        return Arrays.equals(content, 0, prefix.length, prefix, 0, prefix.length);
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static int lastIndexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = haystack.length - needle.length; i >= 0; i--) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static final class BoundedInputStream extends InputStream {
        private final InputStream delegate;
        private final long maxBytes;
        private long count;

        private BoundedInputStream(InputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int b = delegate.read();
            if (b != -1) {
                incrementAndCheck(1);
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = delegate.read(b, off, len);
            if (n > 0) {
                incrementAndCheck(n);
            }
            return n;
        }

        private void incrementAndCheck(int n) {
            count += n;
            if (count > maxBytes) {
                throw new BusinessValidationException(
                        "Resume file exceeds maximum allowed size of " + maxBytes + " bytes."
                );
            }
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
