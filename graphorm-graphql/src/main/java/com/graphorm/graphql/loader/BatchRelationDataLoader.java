package com.graphorm.graphql.loader;

import com.graphorm.core.execution.QueryExecutionEngine;
import com.graphorm.core.metadata.EntityMetadata;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.RelationMetadata;
import com.graphorm.graphql.planner.AnalyzedSelectionSet;
import com.graphorm.graphql.planner.FieldTreeNode;
import com.graphorm.graphql.planner.SelectionSetAnalyzer;
import com.graphorm.graphql.response.ResponseAssembler;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.graphql.security.FieldAuthorizerContext;
import com.graphorm.graphql.security.SecurityPlannerInterceptor;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import com.graphorm.jdbc.dialect.SqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import com.graphorm.jdbc.relation.BatchRelationLoader;
import graphql.schema.DataFetchingFieldSelectionSet;
import org.dataloader.BatchLoaderEnvironment;
import org.dataloader.MappedBatchLoaderWithContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

/**
 * Mapped batch loader integrating GraphQL Java DataLoader with GraphORM's {@link BatchRelationLoader} (TASK-11.4).
 * Supports selective column projection for related models based on child selection sets across the batch
 * and records batch size and execution duration via {@link DataLoaderMetricsListener}.
 * Concurrency hardened with optional virtual thread async dispatching.
 */
public class BatchRelationDataLoader implements MappedBatchLoaderWithContext<Object, Object> {

    private static final Logger log = LoggerFactory.getLogger(BatchRelationDataLoader.class);

    private final ModelMetadata sourceModel;
    private final RelationMetadata relation;
    private final ModelRegistry registry;
    private final BatchRelationLoader batchRelationLoader;
    private final DataLoaderMetricsListener metricsListener;
    private final Executor asyncExecutor;

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            QueryExecutionEngine executionEngine,
            SqlDialect dialect
    ) {
        this(sourceModel, relation, registry, executionEngine, dialect, DataLoaderMetricsListener.NO_OP, null);
    }

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            QueryExecutionEngine executionEngine,
            SqlDialect dialect,
            DataLoaderMetricsListener metricsListener
    ) {
        this(sourceModel, relation, registry, executionEngine, dialect, metricsListener, null);
    }

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            QueryExecutionEngine executionEngine,
            SqlDialect dialect,
            DataLoaderMetricsListener metricsListener,
            Executor asyncExecutor
    ) {
        this(sourceModel, relation, registry, new BatchRelationLoader(executionEngine, registry), metricsListener, asyncExecutor);
    }

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            BatchRelationLoader batchRelationLoader
    ) {
        this(sourceModel, relation, registry, batchRelationLoader, DataLoaderMetricsListener.NO_OP, null);
    }

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            BatchRelationLoader batchRelationLoader,
            DataLoaderMetricsListener metricsListener
    ) {
        this(sourceModel, relation, registry, batchRelationLoader, metricsListener, null);
    }

    public BatchRelationDataLoader(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            ModelRegistry registry,
            BatchRelationLoader batchRelationLoader,
            DataLoaderMetricsListener metricsListener,
            Executor asyncExecutor
    ) {
        this.sourceModel = Objects.requireNonNull(sourceModel, "Source model must not be null");
        this.relation = Objects.requireNonNull(relation, "Relation metadata must not be null");
        this.registry = Objects.requireNonNull(registry, "ModelRegistry must not be null");
        this.batchRelationLoader = Objects.requireNonNull(batchRelationLoader, "BatchRelationLoader must not be null");
        this.metricsListener = metricsListener != null ? metricsListener : DataLoaderMetricsListener.NO_OP;
        this.asyncExecutor = asyncExecutor;
    }

    /**
     * Context payload attached to each DataLoader key carrying the GraphQL selection set
     * and the request's active {@link FieldAuthorizer}.
     */
    public record RelationLoadContext(
            DataFetchingFieldSelectionSet selectionSet,
            FieldAuthorizer authorizer
    ) {}

    @Override
    public CompletionStage<Map<Object, Object>> load(Set<Object> keys, BatchLoaderEnvironment environment) {
        if (keys == null || keys.isEmpty()) {
            return CompletableFuture.completedFuture(Collections.emptyMap());
        }

        log.debug("Batch loading relation '{}.{}' for {} keys", sourceModel.name(), relation.relationName(), keys.size());

        FieldAuthorizer authorizer = extractAuthorizer(environment);
        EntityMetadata targetEntity = registry.findEntity(relation.targetModel()).orElse(null);

        try {
            SecurityPlannerInterceptor.verifyRelationAccess(sourceModel, relation, targetEntity, authorizer);
        } catch (Exception e) {
            CompletableFuture<Map<Object, Object>> failedFuture = new CompletableFuture<>();
            failedFuture.completeExceptionally(e);
            return failedFuture;
        }

        Set<String> selectedFields = new LinkedHashSet<>();
        Set<String> requestedScalars = new LinkedHashSet<>();
        Set<String> analyzedHiddenFields = new LinkedHashSet<>();
        boolean hasSelectionSet = false;
        boolean hasRequestedRelations = false;
        if (environment != null && environment.getKeyContexts() != null && !environment.getKeyContexts().isEmpty()) {
            for (Object context : environment.getKeyContexts().values()) {
                DataFetchingFieldSelectionSet selectionSet = extractSelectionSet(context);
                if (selectionSet != null) {
                    hasSelectionSet = true;
                    if (targetEntity != null) {
                        AnalyzedSelectionSet analyzed = SelectionSetAnalyzer.analyze(selectionSet, targetEntity, registry, authorizer);
                        try {
                            SecurityPlannerInterceptor.verifySelectionAccess(targetEntity, analyzed, registry, authorizer);
                        } catch (Exception e) {
                            CompletableFuture<Map<Object, Object>> failedFuture = new CompletableFuture<>();
                            failedFuture.completeExceptionally(e);
                            return failedFuture;
                        }
                        selectedFields.addAll(analyzed.completeProjectedFields());
                        requestedScalars.addAll(analyzed.requestedScalarFields());
                        analyzedHiddenFields.addAll(analyzed.hiddenDependencyFields());
                        if (!analyzed.requestedRelations().isEmpty()) {
                            hasRequestedRelations = true;
                        }
                    } else {
                        Map<String, FieldTreeNode> tree = SelectionSetAnalyzer.extractTree(selectionSet);
                        tree.values().stream().map(FieldTreeNode::name).forEach(selectedFields::add);
                    }
                }
            }
        }

        if (targetEntity != null && !hasSelectionSet && selectedFields.isEmpty()) {
            selectedFields.addAll(authorizedNonPrivateFields(targetEntity, authorizer));
        }

        final Set<String> effectiveSelectedFields = Collections.unmodifiableSet(selectedFields);
        final Set<String> hiddenToStrip = collectHiddenFieldsToStrip(
                targetEntity,
                authorizer,
                hasSelectionSet,
                requestedScalars,
                analyzedHiddenFields,
                hasRequestedRelations
        );
        if (asyncExecutor != null) {
            return CompletableFuture.supplyAsync(() -> doBatchLoad(keys, effectiveSelectedFields, hiddenToStrip), asyncExecutor);
        } else {
            try {
                return CompletableFuture.completedFuture(doBatchLoad(keys, effectiveSelectedFields, hiddenToStrip));
            } catch (Exception e) {
                CompletableFuture<Map<Object, Object>> failedFuture = new CompletableFuture<>();
                failedFuture.completeExceptionally(e);
                return failedFuture;
            }
        }
    }

    private Map<Object, Object> doBatchLoad(Set<Object> keys, Set<String> selectedFields, Set<String> hiddenToStrip) {
        long start = System.nanoTime();
        try {
            Map<Object, Object> results = batchRelationLoader.loadByKeys(
                    sourceModel,
                    relation,
                    keys,
                    selectedFields
            );
            long duration = System.nanoTime() - start;
            metricsListener.onBatchLoaded(sourceModel.name(), relation.relationName(), keys.size(), duration);
            if (hiddenToStrip == null || hiddenToStrip.isEmpty() || results == null || results.isEmpty()) {
                return results;
            }
            Map<Object, Object> sanitized = new java.util.LinkedHashMap<>(results.size());
            for (Map.Entry<Object, Object> entry : results.entrySet()) {
                sanitized.put(entry.getKey(), sanitizeRelationValue(entry.getValue(), hiddenToStrip));
            }
            return Collections.unmodifiableMap(sanitized);
        } catch (Exception e) {
            long duration = System.nanoTime() - start;
            metricsListener.onBatchLoaded(sourceModel.name(), relation.relationName(), keys.size(), duration);
            log.error("Failed to batch load relation '{}.{}': {}", sourceModel.name(), relation.relationName(), e.getMessage(), e);
            throw (e instanceof RuntimeException re) ? re : new RuntimeException(e);
        }
    }

    private DataFetchingFieldSelectionSet extractSelectionSet(Object context) {
        if (context instanceof RelationLoadContext rlc) {
            return rlc.selectionSet();
        } else if (context instanceof DataFetchingFieldSelectionSet ss) {
            return ss;
        }
        return null;
    }

    private FieldAuthorizer extractAuthorizer(BatchLoaderEnvironment environment) {
        if (environment != null && environment.getKeyContexts() != null) {
            for (Object context : environment.getKeyContexts().values()) {
                if (context instanceof RelationLoadContext rlc && rlc.authorizer() != null) {
                    return rlc.authorizer();
                }
            }
        }
        return FieldAuthorizerContext.resolve(null);
    }

    /**
     * Collects all scalar fields on {@code targetEntity} that are neither {@code @private}
     * nor restricted by an unauthorized {@code @auth} role for the active caller.
     */
    public static Set<String> authorizedNonPrivateFields(EntityMetadata targetEntity, FieldAuthorizer authorizer) {
        if (targetEntity == null) {
            return Set.of();
        }
        FieldAuthorizer effectiveAuthorizer = authorizer != null ? authorizer : FieldAuthorizerContext.resolve(null);
        Set<String> allowed = new LinkedHashSet<>();
        for (FieldMetadata field : targetEntity.fields()) {
            if (field.isRelation() || field.isPrivate()) {
                continue;
            }
            if (field.hasAuthRoles() && !effectiveAuthorizer.isAuthorized(field.authRoles())) {
                continue;
            }
            allowed.add(field.name());
        }
        return allowed;
    }

    /**
     * Computes hidden, unrequested, private, or unauthorized field/column names to strip from
     * loaded relation payloads before returning from DataLoader or synchronous relation fetchers.
     */
    public static Set<String> collectHiddenFieldsToStrip(
            EntityMetadata targetEntity,
            FieldAuthorizer authorizer,
            boolean hasSelectionSet,
            Set<String> requestedScalars,
            Set<String> analyzedHiddenFields,
            boolean hasRequestedRelations
    ) {
        if (hasRequestedRelations) {
            return Set.of();
        }
        FieldAuthorizer effectiveAuthorizer = authorizer != null ? authorizer : FieldAuthorizerContext.resolve(null);
        Set<String> hiddenToStrip = new LinkedHashSet<>();
        hiddenToStrip.add(SelectionSetAnalyzer.EMPTY_PROJECTION_ALIAS);
        if (analyzedHiddenFields != null) {
            hiddenToStrip.addAll(analyzedHiddenFields);
        }
        if (targetEntity != null) {
            for (FieldMetadata field : targetEntity.fields()) {
                if (field.isRelation()) {
                    continue;
                }
                boolean disallowed = field.isPrivate()
                        || (field.hasAuthRoles() && !effectiveAuthorizer.isAuthorized(field.authRoles()));
                boolean unrequestedWithSelection = hasSelectionSet
                        && (requestedScalars == null || !requestedScalars.contains(field.name()));
                if (disallowed || unrequestedWithSelection) {
                    hiddenToStrip.add(field.name());
                    hiddenToStrip.add(field.dbColumnName());
                }
            }
        }
        return hiddenToStrip;
    }

    /**
     * Strips hidden or unauthorized fields from a loaded to-one ({@link Map}) or to-many ({@link java.util.List})
     * relation result without collapsing empty matched objects to {@code null}.
     */
    @SuppressWarnings("unchecked")
    public static Object sanitizeRelationValue(Object value, Set<String> hiddenToStrip) {
        if (value == null || hiddenToStrip == null || hiddenToStrip.isEmpty()) {
            return value;
        }
        if (value instanceof Map<?, ?> mapVal) {
            return ResponseAssembler.stripHidden((Map<String, Object>) mapVal, hiddenToStrip);
        }
        if (value instanceof java.util.List<?> listVal) {
            return ResponseAssembler.stripHiddenList((java.util.List<Map<String, Object>>) listVal, hiddenToStrip);
        }
        return value;
    }

    public ModelMetadata sourceModel() {
        return sourceModel;
    }

    public RelationMetadata relation() {
        return relation;
    }

    public Executor asyncExecutor() {
        return asyncExecutor;
    }
}
