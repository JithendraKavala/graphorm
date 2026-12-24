package com.graphorm.graphql.security;

import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.exception.CheckConstraintViolationException;
import com.graphorm.core.exception.ConcurrencyFailureException;
import com.graphorm.core.exception.DataAccessException;
import com.graphorm.core.exception.DataIntegrityViolationException;
import com.graphorm.core.exception.DuplicateKeyException;
import com.graphorm.core.exception.EntityNotFoundException;
import com.graphorm.core.exception.ForeignKeyViolationException;
import com.graphorm.core.exception.GraphOrmException;
import com.graphorm.core.exception.OptimisticLockException;
import com.graphorm.core.exception.ReadOnlyViewException;
import com.graphorm.core.exception.TenantContextMissingException;
import graphql.ErrorType;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.execution.DataFetcherExceptionHandler;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import graphql.execution.ResultPath;
import graphql.language.SourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/**
 * Sanitizing DataFetcher exception handler masking raw database errors, table names,
 * and internal stack traces while emitting client-safe machine-readable error codes (TASK-15.3).
 */
public class GraphOrmDataFetcherExceptionHandler implements DataFetcherExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GraphOrmDataFetcherExceptionHandler.class);

    @Override
    public CompletableFuture<DataFetcherExceptionHandlerResult> handleException(DataFetcherExceptionHandlerParameters params) {
        Throwable exception = params.getException();
        SourceLocation location = params.getSourceLocation();
        ResultPath path = params.getPath();

        GraphQLError error = sanitize(exception, location, path);
        return CompletableFuture.completedFuture(
                DataFetcherExceptionHandlerResult.newResult().error(error).build()
        );
    }

    /**
     * Converts any throwable into a client-safe, sanitized {@link GraphQLError}.
     *
     * @param ex       the caught exception
     * @param location source location in the GraphQL document
     * @param path     execution result path
     * @return client-safe GraphQLError
     */
    public static GraphQLError sanitize(Throwable ex, SourceLocation location, ResultPath path) {
        Throwable root = unwrap(ex);

        // Multi-Tenant Context Missing
        if (root instanceof TenantContextMissingException tcme) {
            return buildError(
                    tcme.getMessage(),
                    "TENANT_CONTEXT_MISSING",
                    403,
                    "FORBIDDEN",
                    location,
                    path
            );
        }

        // 1. Access Control / Security
        if (root instanceof AccessDeniedException ade) {
            return buildError(
                    "Access denied: " + ade.getMessage(),
                    "ACCESS_DENIED",
                    403,
                    "FORBIDDEN",
                    location,
                    path
            );
        }

        // 2. Record Not Found
        if (root instanceof EntityNotFoundException enfe) {
            return buildError(
                    enfe.getMessage(),
                    "RECORD_NOT_FOUND",
                    404,
                    "NOT_FOUND",
                    location,
                    path
            );
        }

        // 3. Read-Only View Violation
        if (root instanceof ReadOnlyViewException rove) {
            return buildError(
                    rove.getMessage(),
                    "READ_ONLY_VIEW",
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }

        // 4. Depth Limit Exceeded
        if (root instanceof GraphOrmDepthExceededException dee) {
            return buildError(
                    dee.getMessage(),
                    GraphOrmDepthExceededException.ERROR_CODE,
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }

        // 5. Complexity Limit Exceeded
        if (root instanceof GraphOrmComplexityExceededException cee) {
            return buildError(
                    cee.getMessage(),
                    GraphOrmComplexityExceededException.ERROR_CODE,
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }

        // 6. Invalid Input Argument (sanitize raw internal details)
        if (root instanceof IllegalArgumentException iae) {
            log.warn("Invalid argument during GraphQL execution at path {}: {}",
                    path != null ? path.toString() : "[unknown]", iae.getMessage());
            return buildError(
                    "Invalid request argument",
                    "INVALID_ARGUMENT",
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }

        // 7. DataAccessException hierarchy (NEVER leak raw DB error messages or SQL)
        if (root instanceof DuplicateKeyException dke) {
            log.warn("Duplicate key violation at path {}: {}",
                    path != null ? path.toString() : "[unknown]", dke.getMessage());
            return buildError(
                    "A record with the same unique key already exists",
                    "DUPLICATE_KEY",
                    409,
                    "CONFLICT",
                    location,
                    path
            );
        }
        if (root instanceof ForeignKeyViolationException fkve) {
            log.warn("Foreign key violation at path {}: {}",
                    path != null ? path.toString() : "[unknown]", fkve.getMessage());
            return buildError(
                    "Referenced record constraint violation",
                    "FOREIGN_KEY_VIOLATION",
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }
        if (root instanceof CheckConstraintViolationException ccve) {
            log.warn("Check constraint violation at path {}: {}",
                    path != null ? path.toString() : "[unknown]", ccve.getMessage());
            return buildError(
                    "Data validation constraint violation",
                    "CHECK_CONSTRAINT_VIOLATION",
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }
        if (root instanceof OptimisticLockException ole) {
            log.warn("Optimistic lock conflict at path {}: {}",
                    path != null ? path.toString() : "[unknown]", ole.getMessage());
            return buildError(
                    "Concurrent modification conflict detected; please retry",
                    "OPTIMISTIC_LOCK_CONFLICT",
                    409,
                    "CONFLICT",
                    location,
                    path
            );
        }
        if (root instanceof DataIntegrityViolationException dive) {
            log.warn("Data integrity violation at path {}: {}",
                    path != null ? path.toString() : "[unknown]", dive.getMessage());
            return buildError(
                    "Data integrity constraint violation",
                    "DATA_INTEGRITY_VIOLATION",
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }
        if (root instanceof ConcurrencyFailureException cfe) {
            log.warn("Database concurrency conflict at path {}: {}",
                    path != null ? path.toString() : "[unknown]", cfe.getMessage());
            return buildError(
                    "A concurrency conflict occurred; please retry",
                    "CONCURRENCY_FAILURE",
                    409,
                    "CONFLICT",
                    location,
                    path
            );
        }
        if (root instanceof DataAccessException dae) {
            log.error("Database access error during GraphQL execution at path {}: {}",
                    path != null ? path.toString() : "[unknown]", dae.getMessage(), dae);
            return buildError(
                    "An internal database error occurred while processing the request",
                    "INTERNAL_ERROR",
                    500,
                    "INTERNAL_ERROR",
                    location,
                    path
            );
        }

        // 8. General GraphORM Domain Exception with existing errorCode (avoid leaking raw internals)
        if (root instanceof GraphOrmException goe && goe.hasErrorCode()) {
            log.warn("GraphORM domain error [{}] at path {}: {}",
                    goe.getErrorCode(), path != null ? path.toString() : "[unknown]", goe.getMessage());
            return buildError(
                    "Request could not be processed",
                    goe.getErrorCode(),
                    400,
                    "BAD_REQUEST",
                    location,
                    path
            );
        }

        // 9. Raw Database or Internal Server Error (Mask details!)
        log.error("Internal database or runtime error during GraphQL execution at path {}: {}",
                path != null ? path.toString() : "[unknown]", root.getMessage(), root);

        return buildError(
                "An internal database error occurred while processing the request",
                "INTERNAL_ERROR",
                500,
                "INTERNAL_ERROR",
                location,
                path
        );
    }

    private static GraphQLError buildError(
            String message,
            String errorCode,
            int httpStatus,
            String classification,
            SourceLocation location,
            ResultPath path
    ) {
        Map<String, Object> extensions = new LinkedHashMap<>();
        extensions.put("errorCode", errorCode);
        extensions.put("code", errorCode);
        extensions.put("status", httpStatus);
        extensions.put("classification", classification);

        GraphqlErrorBuilder<?> builder = GraphqlErrorBuilder.newError()
                .message(message)
                .errorType(ErrorType.DataFetchingException)
                .extensions(extensions);

        if (location != null) {
            builder.location(location);
        }
        if (path != null) {
            builder.path(path);
        }
        return builder.build();
    }

    private static Throwable unwrap(Throwable ex) {
        if (ex == null) {
            return null;
        }
        // First, search down the cause chain for a domain boundary exception without unwrapping past it
        Throwable current = ex;
        while (current != null) {
            if (current instanceof GraphOrmException || current instanceof IllegalArgumentException) {
                return current;
            }
            Throwable cause = current.getCause();
            if (cause == null || cause == current) {
                break;
            }
            current = cause;
        }

        // Otherwise unwrap only async/reflection transport wrappers
        current = ex;
        while ((current instanceof CompletionException
                || current instanceof ExecutionException
                || current instanceof InvocationTargetException)
                && current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }
}
