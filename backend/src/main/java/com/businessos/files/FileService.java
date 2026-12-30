package com.businessos.files;

import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** Accepts, reads and removes uploaded documents. Callers check who is allowed to. */
@Service
@Profile("!test")
@Transactional
public class FileService {

    public static final Set<String> PDF = Set.of("application/pdf");
    public static final Set<String> PDF_OR_IMAGE =
            Set.of("application/pdf", "image/jpeg", "image/png");

    static final long MAX_BYTES = 5 * 1024 * 1024;

    private final StoredFileRepository repository;
    private final FileStorage storage;

    public FileService(StoredFileRepository repository, FileStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public StoredFile store(
            UUID tenantId, FilePurpose purpose, MultipartFile upload, Set<String> allowed) {
        if (upload == null || upload.isEmpty()) {
            throw new BadRequestException("Choose a file to upload");
        }
        if (upload.getSize() > MAX_BYTES) {
            throw new BadRequestException("The file must be 5 MB or smaller");
        }
        byte[] content;
        try {
            content = upload.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to read the upload", ex);
        }
        // Judged by the bytes themselves; the browser's claim about the type is not trusted.
        String contentType = typeOf(content);
        if (contentType == null || !allowed.contains(contentType)) {
            throw new BadRequestException(
                    allowed.equals(PDF) ? "Upload a PDF" : "Upload a PDF, JPG or PNG");
        }
        String key = tenantId + "/" + purpose.name().toLowerCase() + "/" + UUID.randomUUID();
        storage.put(key, content, contentType);
        return repository.save(new StoredFile(
                tenantId, purpose, cleanName(upload.getOriginalFilename()), contentType,
                content.length, key));
    }

    @Transactional(readOnly = true)
    public FileContent read(UUID tenantId, UUID fileId) {
        StoredFile file = find(tenantId, fileId);
        return new FileContent(
                file.getFileName(), file.getContentType(), storage.get(file.getStorageKey()));
    }

    @Transactional(readOnly = true)
    public StoredFile find(UUID tenantId, UUID fileId) {
        return repository.findById(fileId)
                .filter(file -> file.getTenantId().equals(tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("File not found"));
    }

    public void delete(UUID tenantId, UUID fileId) {
        StoredFile file = find(tenantId, fileId);
        repository.delete(file);
        String key = file.getStorageKey();
        // The bytes go only once nothing can roll back to needing them.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.delete(key);
            }
        });
    }

    static String typeOf(byte[] content) {
        if (startsWith(content, '%', 'P', 'D', 'F', '-')) {
            return "application/pdf";
        }
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(content, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        return null;
    }

    private static boolean startsWith(byte[] content, int... signature) {
        byte[] expected = new byte[signature.length];
        for (int i = 0; i < signature.length; i++) {
            expected[i] = (byte) signature[i];
        }
        return content.length >= expected.length
                && Arrays.equals(content, 0, expected.length, expected, 0, expected.length);
    }

    private static String cleanName(String original) {
        String name = original == null ? "" : original.replaceAll(".*[/\\\\]", "")
                .replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            return "document";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
