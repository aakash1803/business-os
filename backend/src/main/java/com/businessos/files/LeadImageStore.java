package com.businessos.files;

import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * The pictures a client sends for one piece of work, kept as ordinary files so they are easy to
 * find: {@code <root>/<phone>/<work id>/business-detail-image/<image>}. Callers check who may use
 * them.
 */
@Component
@Profile("!test")
public class LeadImageStore {

    private static final int MAX_IMAGES = 10;
    private static final Pattern NAME = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png)");

    private final Path root;

    LeadImageStore(@Value("${app.leads.details-dir}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public List<String> list(String phone, UUID workId) {
        Path folder = folder(phone, workId);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> file.getFileName().toString())
                    .filter(name -> NAME.matcher(name).matches())
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to list the images", ex);
        }
    }

    public void add(String phone, UUID workId, MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new BadRequestException("Choose an image to upload");
        }
        if (upload.getSize() > FileService.MAX_BYTES) {
            throw new BadRequestException("The file must be 5 MB or smaller");
        }
        if (list(phone, workId).size() >= MAX_IMAGES) {
            throw new BadRequestException("Up to " + MAX_IMAGES + " images can be kept for one work");
        }
        try {
            byte[] content = upload.getBytes();
            // Judged by the bytes themselves; the browser's claim about the type is not trusted.
            String type = FileService.typeOf(content);
            if (!"image/jpeg".equals(type) && !"image/png".equals(type)) {
                throw new BadRequestException("Upload a JPG or PNG");
            }
            Path folder = Files.createDirectories(folder(phone, workId));
            String extension = "image/png".equals(type) ? ".png" : ".jpg";
            Files.write(folder.resolve(UUID.randomUUID() + extension), content);
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to save the image", ex);
        }
    }

    public FileContent read(String phone, UUID workId, String name) {
        Path file = file(phone, workId, name);
        try {
            return new FileContent(
                    name,
                    name.endsWith(".png") ? "image/png" : "image/jpeg",
                    Files.readAllBytes(file));
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to read the image", ex);
        }
    }

    public void delete(String phone, UUID workId, String name) {
        try {
            Files.delete(file(phone, workId, name));
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to delete the image", ex);
        }
    }

    private Path file(String phone, UUID workId, String name) {
        // Only names this class made, so a request cannot point anywhere else.
        Path file = NAME.matcher(name).matches() ? folder(phone, workId).resolve(name) : null;
        if (file == null || !Files.isRegularFile(file)) {
            throw new ResourceNotFoundException("Image not found");
        }
        return file;
    }

    private Path folder(String phone, UUID workId) {
        String number = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        return root.resolve(number.isEmpty() ? "unknown" : number)
                .resolve(workId.toString())
                .resolve("business-detail-image");
    }
}
