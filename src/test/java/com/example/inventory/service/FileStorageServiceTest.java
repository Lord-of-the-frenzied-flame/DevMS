package com.example.inventory.service;

import com.example.inventory.TestData;
import com.example.inventory.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceTest {

    @TempDir
    Path tempDir;

    private FileStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new FileStorageService(tempDir.resolve("uploads").toString());
    }

    @Test
    void createsUploadDirectoryAutomatically() {
        assertThat(Files.isDirectory(tempDir.resolve("uploads").resolve("products"))).isTrue();
    }

    @Test
    void storesPngWithUuidNameAndReturnsRelativePath() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "my wallet.png", "image/png", TestData.pngBytes());

        String path = storage.storeProductImage(file);

        assertThat(path).matches("products/[0-9a-f\\-]{36}\\.png");
        Path onDisk = storage.getRootLocation().resolve(path);
        assertThat(Files.readAllBytes(onDisk)).isEqualTo(TestData.pngBytes());
        Resource loaded = storage.load(path);
        assertThat(loaded.exists()).isTrue();
        assertThat(storage.mediaTypeOf(path)).isEqualTo(MediaType.IMAGE_PNG);
    }

    @Test
    void storesJpeg() {
        MockMultipartFile file = new MockMultipartFile("file", "photo.JPEG", "image/jpeg", TestData.jpegBytes());

        assertThat(storage.storeProductImage(file)).endsWith(".jpeg");
    }

    @Test
    void rejectsUnsupportedExtension() {
        MockMultipartFile gif = new MockMultipartFile("file", "anim.gif", "image/gif", new byte[]{'G', 'I', 'F', '8'});

        assertThatThrownBy(() -> storage.storeProductImage(gif))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported file type '.gif'");
    }

    @Test
    void rejectsFileWhoseContentIsNotAnImage() {
        MockMultipartFile fake = new MockMultipartFile("file", "virus.png", "image/png", "not an image".getBytes());

        assertThatThrownBy(() -> storage.storeProductImage(fake))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not a valid PNG image");
    }

    @Test
    void rejectsWrongContentType() {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "text/html", TestData.pngBytes());

        assertThatThrownBy(() -> storage.storeProductImage(file))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported content type");
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "a.png", "image/png", new byte[0]);

        assertThatThrownBy(() -> storage.storeProductImage(empty))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void rejectsPathTraversalInFileName() {
        MockMultipartFile evil = new MockMultipartFile("file", "../../evil.png", "image/png", TestData.pngBytes());

        assertThatThrownBy(() -> storage.storeProductImage(evil))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void loadRejectsPathsOutsideUploadDirectory() {
        assertThatThrownBy(() -> storage.load("../../etc/passwd"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid file path");
    }
}
