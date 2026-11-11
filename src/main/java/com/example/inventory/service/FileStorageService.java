package com.example.inventory.service;

import com.example.inventory.exception.BadRequestException;
import com.example.inventory.exception.FileStorageException;
import com.example.inventory.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stores product images on the local filesystem.
 *
 * Security measures:
 * - Only .jpg/.jpeg/.png extensions with a matching image content type.
 * - The file's first bytes must be a real JPEG or PNG signature.
 * - The client's file name is never used on disk; a random UUID is used.
 * - Every resolved path is checked to stay inside the upload directory
 *   (prevents path traversal such as "../../etc/passwd").
 */
@Service
public class FileStorageService {

    static final String PRODUCT_IMAGE_SUBDIR = "products";

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB

    private static final Map<String, MediaType> ALLOWED_EXTENSIONS = Map.of(
            "jpg", MediaType.IMAGE_JPEG,
            "jpeg", MediaType.IMAGE_JPEG,
            "png", MediaType.IMAGE_PNG
    );

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/jpg", "image/png");

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    private final Path rootLocation;

    public FileStorageService(@Value("${app.upload.dir:uploads}") String uploadDir) {
        this.rootLocation = Path.of(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(rootLocation.resolve(PRODUCT_IMAGE_SUBDIR));
        } catch (IOException e) {
            throw new FileStorageException("Could not create upload directory " + rootLocation, e);
        }
        log.info("Uploaded files are stored in {}", rootLocation);
    }

    /**
     * Validates and saves a product image.
     *
     * @return the path relative to the upload directory, e.g. "products/1b4e...c2.png"
     */
    public String storeProductImage(MultipartFile file) {
        String extension = validateImage(file);
        String fileName = UUID.randomUUID() + "." + extension;
        String relativePath = PRODUCT_IMAGE_SUBDIR + "/" + fileName;
        Path target = resolveSafely(relativePath);
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new FileStorageException("Failed to store file", e);
        }
        return relativePath;
    }

    /** Loads a stored file as a Spring {@link Resource}. */
    public Resource load(String relativePath) {
        Path file = resolveSafely(relativePath);
        if (!Files.isRegularFile(file)) {
            throw new ResourceNotFoundException("Image file not found: " + relativePath);
        }
        try {
            return new UrlResource(file.toUri());
        } catch (MalformedURLException e) {
            throw new FileStorageException("Could not read file " + relativePath, e);
        }
    }

    /** Media type derived from the stored file's extension. */
    public MediaType mediaTypeOf(String relativePath) {
        String ext = StringUtils.getFilenameExtension(relativePath);
        return ext == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : ALLOWED_EXTENSIONS.getOrDefault(ext.toLowerCase(Locale.ROOT), MediaType.APPLICATION_OCTET_STREAM);
    }

    /** Deletes a stored file; problems are logged, never thrown. */
    public void deleteQuietly(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafely(relativePath));
        } catch (IOException | RuntimeException e) {
            log.warn("Could not delete file {}: {}", relativePath, e.getMessage());
        }
    }

    /**
     * Keeps the disk consistent with the database:
     * - if the current transaction commits, {@code fileToDeleteOnCommit} (old image) is removed;
     * - if it rolls back, {@code fileToDeleteOnRollback} (new image) is removed.
     * Without an active transaction nothing is deferred.
     */
    public void cleanUpAfterTransaction(String fileToDeleteOnCommit, String fileToDeleteOnRollback) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteQuietly(fileToDeleteOnCommit);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deleteQuietly(fileToDeleteOnCommit);
                } else {
                    deleteQuietly(fileToDeleteOnRollback);
                }
            }
        });
    }

    public Path getRootLocation() {
        return rootLocation;
    }

    // ------------------------------------------------------------------

    private String validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("File is empty. Please select a JPG, JPEG or PNG image");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File is too large. Maximum size is 5 MB");
        }

        String originalName = StringUtils.cleanPath(
                file.getOriginalFilename() == null ? "" : file.getOriginalFilename());
        if (originalName.isBlank() || originalName.contains("..")
                || originalName.contains("/") || originalName.contains("\\")) {
            throw new BadRequestException("Invalid file name");
        }

        String extension = StringUtils.getFilenameExtension(originalName);
        extension = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.containsKey(extension)) {
            throw new BadRequestException("Unsupported file type '." + extension
                    + "'. Allowed types: jpg, jpeg, png");
        }

        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new BadRequestException("Unsupported content type '" + contentType
                    + "'. Allowed: image/jpeg, image/png");
        }

        if (!hasImageSignature(file, ALLOWED_EXTENSIONS.get(extension))) {
            throw new BadRequestException("File content is not a valid " + extension.toUpperCase(Locale.ROOT) + " image");
        }
        return extension;
    }

    private boolean hasImageSignature(MultipartFile file, MediaType expected) {
        byte[] signature = MediaType.IMAGE_PNG.equals(expected) ? PNG_SIGNATURE : JPEG_SIGNATURE;
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(signature.length);
            return Arrays.equals(header, signature);
        } catch (IOException e) {
            throw new FileStorageException("Could not read uploaded file", e);
        }
    }

    /** Resolves a relative path and makes sure it cannot escape the upload directory. */
    private Path resolveSafely(String relativePath) {
        Path resolved = rootLocation.resolve(relativePath).normalize();
        if (!resolved.startsWith(rootLocation)) {
            throw new BadRequestException("Invalid file path");
        }
        return resolved;
    }
}
