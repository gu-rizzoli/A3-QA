package com.comp3111.library;

import com.comp3111.library.model.Book;
import com.comp3111.library.repository.BookRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A3 - Checkpoint 3: casos de teste que o plano previa executar manualmente pelo Swagger
 * (CT09, CT19, CT20, CT22, CT23), automatizados como testes de API de ponta a ponta:
 * as chamadas passam pelo filtro JWT, controllers, services e um PostgreSQL real.
 * So o livro inicial e gravado direto no banco, como nos demais testes de integracao.
 */
class ManualCasesIT extends LibraryIntegrationTestBase {

    private static final String DESCRIPTION =
            "Descricao com mais de cinquenta caracteres para passar na validacao do sistema.";

    @Autowired
    private BookRepository bookRepository;

    private static boolean seeded;
    private static long authorAId;
    private static long authorBId;
    private static String authorAToken;
    private static String authorBToken;
    private static String studentToken;
    private static String librarianToken;

    @BeforeEach
    void seedAccounts() {
        if (seeded) {
            return;
        }
        authorAId = register("ct-author-a", "AUTHOR");
        authorBId = register("ct-author-b", "AUTHOR");
        register("ct-student", "STUDENT");
        register("ct-librarian", "LIBRARIAN");

        authorAToken = login("/api/auth/login/author", username("ct-author-a"));
        authorBToken = login("/api/auth/login/author", username("ct-author-b"));
        studentToken = login("/api/auth/login", username("ct-student"));
        librarianToken = login("/api/auth/login/librarian", username("ct-librarian"));
        seeded = true;
    }

    @Test
    @DisplayName("CT09 - autor nao edita livro de outro autor (403 pelo id da URL, 404 pelo proprio id)")
    void ct09AuthorCannotEditAnotherAuthorsBook() {
        long bookOfB = storeBook("CT09 Livro do Autor B", Book.BookStatus.PENDING, authorBId);

        ResponseEntity<String> viaOtherId = put("/api/books/author/" + authorBId + "/" + bookOfB,
                authorUpdate(authorBId, "Titulo alterado por A"), authorAToken);
        assertForbiddenEnvelope(viaOtherId);

        ResponseEntity<String> viaOwnId = put("/api/books/author/" + authorAId + "/" + bookOfB,
                authorUpdate(authorAId, "Titulo alterado por A"), authorAToken);
        assertEnvelope(viaOwnId, HttpStatus.NOT_FOUND, "NOT_FOUND");

        assertThat(bookRepository.findById(bookOfB).orElseThrow().getTitle()).isEqualTo("CT09 Livro do Autor B");
    }

    @Test
    @DisplayName("CT19 - bibliotecario aprova submissao pendente e o livro entra no catalogo")
    void ct19LibrarianApprovesPendingBook() {
        long bookId = storeBook("CT19 Livro Pendente", Book.BookStatus.PENDING, authorBId);
        assertThat(catalogContains(bookId)).isFalse();

        ResponseEntity<String> approved = post("/api/books/approve", approval(bookId, true, null), librarianToken);
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(bookRepository.findById(bookId).orElseThrow().getStatus()).isEqualTo(Book.BookStatus.APPROVED);
        assertThat(catalogContains(bookId)).isTrue();
    }

    @Test
    @DisplayName("CT20 - bibliotecario rejeita submissao: fora do catalogo e autor ve REJECTED")
    void ct20LibrarianRejectsPendingBook() {
        long bookId = storeBook("CT20 Livro Pendente", Book.BookStatus.PENDING, authorBId);

        ResponseEntity<String> rejected = post("/api/books/approve",
                approval(bookId, false, "Conteudo fora da politica do acervo"), librarianToken);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(catalogContains(bookId)).isFalse();

        ResponseEntity<String> authorView = get("/api/books/author/" + authorBId, authorBToken);
        assertThat(authorView.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode mine = findById(json(authorView), bookId);
        assertThat(mine).isNotNull();
        assertThat(mine.get("status").asText()).isEqualTo("REJECTED");
        assertThat(mine.get("rejectionReason").asText()).isEqualTo("Conteudo fora da politica do acervo");
    }

    @Test
    @DisplayName("CT22 - estudante avalia livro emprestado e a avaliacao aparece no livro")
    void ct22StudentReviewsBorrowedBook() {
        long bookId = storeBook("CT22 Livro Aprovado", Book.BookStatus.APPROVED, authorBId);
        ResponseEntity<String> borrowed = post("/api/borrow", Map.of("bookId", bookId), studentToken);
        assertThat(borrowed.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> reviewed = post("/api/reviews", review(bookId, 4), studentToken);
        assertThat(reviewed.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> listing = get("/api/reviews/book/" + bookId, studentToken);
        assertThat(listing.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = json(listing);
        assertThat(body.get("reviewCount").asLong()).isEqualTo(1L);
        assertThat(body.get("reviews").get(0).get("rating").asInt()).isEqualTo(4);
    }

    @Test
    @DisplayName("CT23 - nota fora da faixa 1-5 ou ausente e rejeitada com 400 em JSON")
    void ct23InvalidRatingIsRejected() {
        long bookId = storeBook("CT23 Livro Aprovado", Book.BookStatus.APPROVED, authorBId);

        for (Integer rating : new Integer[] {0, 6, null}) {
            ResponseEntity<String> response = post("/api/reviews", review(bookId, rating), studentToken);
            assertEnvelope(response, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        }
    }

    // --- apoio -----------------------------------------------------------

    private long storeBook(String title, Book.BookStatus status, long authorId) {
        Book book = new Book();
        book.setTitle(title);
        book.setStatus(status);
        book.setSource(Book.BookSource.AUTHOR_SUBMISSION);
        book.setAuthorId(authorId);
        book.setGenre("Fiction");
        book.setDescription(DESCRIPTION);
        book.setQuantity(status == Book.BookStatus.APPROVED ? 3 : 0);
        book.setSubmittedDate(LocalDateTime.now());
        return bookRepository.save(book).getId();
    }

    private Map<String, Object> authorUpdate(long authorId, String title) {
        Map<String, Object> body = new HashMap<>();
        body.put("authorId", authorId);
        body.put("title", title);
        body.put("genre", "Fiction");
        body.put("description", DESCRIPTION);
        return body;
    }

    private Map<String, Object> approval(long bookId, boolean approved, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("bookId", bookId);
        body.put("approved", approved);
        if (approved) {
            body.put("quantity", 2);
        } else {
            body.put("rejectionReason", reason);
        }
        return body;
    }

    private Map<String, Object> review(long bookId, Integer rating) {
        Map<String, Object> body = new HashMap<>();
        body.put("bookId", bookId);
        body.put("rating", rating);
        body.put("reviewText", "Leitura muito boa.");
        return body;
    }

    private boolean catalogContains(long bookId) {
        ResponseEntity<String> catalog = get("/api/books", studentToken);
        assertThat(catalog.getStatusCode()).isEqualTo(HttpStatus.OK);
        return findById(json(catalog), bookId) != null;
    }

    private JsonNode findById(JsonNode array, long id) {
        for (JsonNode node : array) {
            if (node.get("id").asLong() == id) {
                return node;
            }
        }
        return null;
    }
}
