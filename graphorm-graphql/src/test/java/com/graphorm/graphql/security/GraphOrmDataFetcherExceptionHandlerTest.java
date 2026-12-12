package com.graphorm.graphql.security;

import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.exception.DataAccessException;
import com.graphorm.core.exception.DuplicateKeyException;
import com.graphorm.core.exception.EntityNotFoundException;
import com.graphorm.core.exception.ReadOnlyViewException;
import graphql.GraphQLError;
import graphql.execution.ResultPath;
import graphql.language.SourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("GraphOrmDataFetcherExceptionHandler Unit Tests")
class GraphOrmDataFetcherExceptionHandlerTest {

    private final SourceLocation loc = new SourceLocation(1, 1);
    private final ResultPath path = ResultPath.parse("/students");

    @Test
    @DisplayName("Should sanitize AccessDeniedException to ACCESS_DENIED with status 403")
    void shouldSanitizeAccessDeniedException() {
        AccessDeniedException ex = new AccessDeniedException("Forbidden field ssn");
        GraphQLError error = GraphOrmDataFetcherExceptionHandler.sanitize(ex, loc, path);

        assertThat(error.getMessage()).contains("Access denied");
        assertThat(error.getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");
        assertThat(error.getExtensions()).containsEntry("status", 403);
    }

    @Test
    @DisplayName("Should sanitize EntityNotFoundException to RECORD_NOT_FOUND with status 404")
    void shouldSanitizeEntityNotFoundException() {
        EntityNotFoundException ex = new EntityNotFoundException("Student with id 99 not found");
        GraphQLError error = GraphOrmDataFetcherExceptionHandler.sanitize(ex, loc, path);

        assertThat(error.getMessage()).contains("Student with id 99 not found");
        assertThat(error.getExtensions()).containsEntry("errorCode", "RECORD_NOT_FOUND");
        assertThat(error.getExtensions()).containsEntry("status", 404);
    }

    @Test
    @DisplayName("Should sanitize ReadOnlyViewException to READ_ONLY_VIEW with status 400")
    void shouldSanitizeReadOnlyViewException() {
        ReadOnlyViewException ex = new ReadOnlyViewException("StudentDashboard", "INSERT");
        GraphQLError error = GraphOrmDataFetcherExceptionHandler.sanitize(ex, loc, path);

        assertThat(error.getMessage()).contains("StudentDashboard");
        assertThat(error.getExtensions()).containsEntry("errorCode", "READ_ONLY_VIEW");
        assertThat(error.getExtensions()).containsEntry("status", 400);
    }

    @Test
    @DisplayName("Should sanitize DepthExceededException to GRAPHQL_DEPTH_LIMIT_EXCEEDED with status 400")
    void shouldSanitizeDepthExceededException() {
        GraphOrmDepthExceededException ex = new GraphOrmDepthExceededException(9, 8);
        GraphQLError error = GraphOrmDataFetcherExceptionHandler.sanitize(ex, loc, path);

        assertThat(error.getMessage()).contains("Maximum query depth exceeded 9 > 8");
        assertThat(error.getExtensions()).containsEntry("errorCode", "GRAPHQL_DEPTH_LIMIT_EXCEEDED");
        assertThat(error.getExtensions()).containsEntry("status", 400);
    }

    @Test
    @DisplayName("Should mask database SQL exception without leaking table structure or credentials")
    void shouldMaskDatabaseSQLException() {
        SQLException rawSqlEx = new SQLException("relation \"students_secret_table\" does not exist (postgres://admin:secret@localhost:5432/db)");
        GraphQLError error = GraphOrmDataFetcherExceptionHandler.sanitize(rawSqlEx, loc, path);

        // Client must NEVER see raw database internals, table names, or credentials
        assertThat(error.getMessage()).isEqualTo("An internal database error occurred while processing the request");
        assertThat(error.getMessage()).doesNotContain("students_secret_table", "postgres://", "admin:secret");
        assertThat(error.getExtensions()).containsEntry("errorCode", "INTERNAL_ERROR");
        assertThat(error.getExtensions()).containsEntry("status", 500);
    }

    @Test
    @DisplayName("Should sanitize DataAccessException / DuplicateKeyException / IllegalArgumentException and preserve domain boundary during unwrap")
    void shouldSanitizeDataAccessAndPreserveBoundary() {
        DuplicateKeyException dup = new DuplicateKeyException(
                "INSERT failed: ERROR: duplicate key violates \"students_email_key\" Detail: Key (email)=(secret@x.com) already exists",
                "INSERT INTO students ...",
                "23505",
                new SQLException("raw db detail")
        );
        GraphQLError dupErr = GraphOrmDataFetcherExceptionHandler.sanitize(dup, loc, path);
        assertThat(dupErr.getMessage()).isEqualTo("A record with the same unique key already exists");
        assertThat(dupErr.getMessage()).doesNotContain("students_email_key", "secret@x.com", "INSERT");
        assertThat(dupErr.getExtensions()).containsEntry("errorCode", "DUPLICATE_KEY");

        DataAccessException genericDae = new DataAccessException(
                "Query failed: relation \"private_table\" does not exist",
                "SELECT * FROM private_table",
                "42P01",
                new SQLException("raw")
        );
        GraphQLError daeErr = GraphOrmDataFetcherExceptionHandler.sanitize(genericDae, loc, path);
        assertThat(daeErr.getMessage()).isEqualTo("An internal database error occurred while processing the request");
        assertThat(daeErr.getMessage()).doesNotContain("private_table", "42P01");
        assertThat(daeErr.getExtensions()).containsEntry("errorCode", "INTERNAL_ERROR");

        IllegalArgumentException iae = new IllegalArgumentException("SQL fragment invalid near SELECT * FROM secrets");
        GraphQLError iaeErr = GraphOrmDataFetcherExceptionHandler.sanitize(iae, loc, path);
        assertThat(iaeErr.getMessage()).isEqualTo("Invalid request argument");
        assertThat(iaeErr.getMessage()).doesNotContain("secrets");
        assertThat(iaeErr.getExtensions()).containsEntry("errorCode", "INVALID_ARGUMENT");

        // Must NOT unwrap past AccessDeniedException to its underlying cause
        AccessDeniedException wrappedAccessDenied = new AccessDeniedException(
                "ACCESS_DENIED",
                "Missing ADMIN role",
                new RuntimeException("internal security provider stack detail")
        );
        GraphQLError accessErr = GraphOrmDataFetcherExceptionHandler.sanitize(
                new java.util.concurrent.CompletionException(wrappedAccessDenied),
                loc,
                path
        );
        assertThat(accessErr.getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");
        assertThat(accessErr.getExtensions()).containsEntry("status", 403);
    }
}
