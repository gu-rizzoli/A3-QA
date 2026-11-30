package com.comp3111.library.controller;

import com.comp3111.library.model.Book;
import com.comp3111.library.security.LibraryPrincipal;
import com.comp3111.library.security.OwnershipGuard;
import com.comp3111.library.service.BookSubmissionService;
import com.comp3111.library.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Testes da equipe de QA (A3 - Checkpoint 3): analise de valor-limite das regras de
 * validacao da submissao de livros (RF06). Tambem servem de regressao para a
 * refatoracao de BookController.validateLibrarianBookInput/validateLibrarianBookUpdate.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BookValidationBoundaryTest {

    private static final Long AUTHOR_ID = 7L;
    private static final LibraryPrincipal AUTHOR = new LibraryPrincipal(AUTHOR_ID, "a", "AUTHOR");

    @Mock private FileStorageService fileStorageService;
    @Mock private BookSubmissionService bookSubmissionService;
    @Mock private OwnershipGuard ownershipGuard;

    @InjectMocks private BookController controller;

    private MultipartFile pdf;

    @BeforeEach
    void setUp() {
        pdf = new MockMultipartFile("file", "book.pdf", "application/pdf",
                "%PDF-1.4 fake".getBytes(StandardCharsets.UTF_8));
        when(fileStorageService.validateFile(any())).thenReturn(true);
        when(fileStorageService.validateCoverImage(any())).thenReturn(true);
        when(bookSubmissionService.submitBook(anyLong(), anyString(), anyList(), anyString(), any(), any()))
                .thenAnswer(inv -> {
                    Book saved = new Book();
                    saved.setId(1L);
                    return saved;
                });
    }

    private void submit(String title, List<String> genres, String description) throws IOException {
        controller.submitBook(AUTHOR_ID, title, genres, description, pdf, null, AUTHOR);
    }

    private String rejectionFor(String title, List<String> genres, String description) {
        return assertThrows(IllegalArgumentException.class,
                () -> submit(title, genres, description)).getMessage();
    }

    @Test
    @DisplayName("titulo com exatamente 255 caracteres (limite) e aceito")
    void acceptsTitleAtLimit() {
        assertDoesNotThrow(() -> submit("x".repeat(255), List.of("Fiction"), "d".repeat(50)));
    }

    @Test
    @DisplayName("descricao com 50 caracteres (limite inferior) e aceita")
    void acceptsDescriptionAtLowerLimit() {
        assertDoesNotThrow(() -> submit("Livro", List.of("Fiction"), "d".repeat(50)));
    }

    @Test
    @DisplayName("descricao com 49 caracteres (limite - 1) e rejeitada")
    void rejectsDescriptionBelowLowerLimit() {
        assertEquals("Description must be at least 50 characters",
                rejectionFor("Livro", List.of("Fiction"), "d".repeat(49)));
    }

    @Test
    @DisplayName("descricao com 5000 caracteres (limite superior) e aceita")
    void acceptsDescriptionAtUpperLimit() {
        assertDoesNotThrow(() -> submit("Livro", List.of("Fiction"), "d".repeat(5000)));
    }

    @Test
    @DisplayName("descricao com 5001 caracteres (limite + 1) e rejeitada")
    void rejectsDescriptionAboveUpperLimit() {
        assertEquals("Description must not exceed 5000 characters",
                rejectionFor("Livro", List.of("Fiction"), "d".repeat(5001)));
    }

    @Test
    @DisplayName("generos que somam mais de 500 caracteres sao rejeitados")
    void rejectsGenresAboveLimit() {
        List<String> genres = Collections.nCopies(51, "abcdefghij"); // 51*10 + 50 virgulas = 560
        assertEquals("Selected genres exceed the maximum allowed length",
                rejectionFor("Livro", genres, "d".repeat(50)));
    }
}
