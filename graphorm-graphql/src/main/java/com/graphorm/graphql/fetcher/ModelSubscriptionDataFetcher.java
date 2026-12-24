package com.graphorm.graphql.fetcher;

import com.graphorm.core.event.EntityEvent;
import com.graphorm.core.event.EntityEventBroker;
import com.graphorm.core.event.NotifyEventType;
import com.graphorm.core.execution.QueryExecutionEngine;
import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.exception.TenantContextMissingException;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.query.ProjectedColumn;
import com.graphorm.core.query.SelectQuery;
import com.graphorm.core.query.WherePredicate;
import com.graphorm.core.tenant.TenantBypassContext;
import com.graphorm.core.tenant.TenantContext;
import com.graphorm.graphql.planner.AnalyzedSelectionSet;
import com.graphorm.graphql.planner.SelectionSetAnalyzer;
import com.graphorm.graphql.response.ResponseAssembler;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.graphql.security.FieldAuthorizerContext;
import com.graphorm.graphql.security.SecurityPlannerInterceptor;
import graphql.schema.DataFetcher;
import graphql.schema.DataFetchingEnvironment;
import org.reactivestreams.FlowAdapters;
import org.reactivestreams.Publisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Flow;

/**
 * Generic GraphQL {@link DataFetcher} for real-time model subscriptions (e.g. {@code Subscription.studentCreated},
 * {@code Subscription.studentUpdated(id: ID)}, {@code Subscription.studentDeleted}).
 * Returns a reactive stream {@link Publisher} filtered by tenant and optional ID, dynamically re-querying
 * entities via {@link QueryExecutionEngine} to satisfy GraphQL selection sets.
 */
public class ModelSubscriptionDataFetcher implements DataFetcher<Publisher<Object>> {

    private static final Logger log = LoggerFactory.getLogger(ModelSubscriptionDataFetcher.class);

    private final ModelMetadata model;
    private final ModelRegistry registry;
    private final QueryExecutionEngine executionEngine;
    private final NotifyEventType eventType;
    private final String idArgumentName;

    public ModelSubscriptionDataFetcher(
            ModelMetadata model,
            ModelRegistry registry,
            QueryExecutionEngine executionEngine,
            NotifyEventType eventType,
            String idArgumentName
    ) {
        this.model = Objects.requireNonNull(model, "ModelMetadata must not be null");
        this.registry = registry;
        this.executionEngine = Objects.requireNonNull(executionEngine, "QueryExecutionEngine must not be null");
        this.eventType = Objects.requireNonNull(eventType, "NotifyEventType must not be null");
        this.idArgumentName = idArgumentName != null ? idArgumentName : "id";
    }

    public ModelSubscriptionDataFetcher(
            ModelMetadata model,
            ModelRegistry registry,
            QueryExecutionEngine executionEngine,
            NotifyEventType eventType
    ) {
        this(model, registry, executionEngine, eventType, "id");
    }

    @Override
    public Publisher<Object> get(DataFetchingEnvironment env) {
        log.debug("Subscribing to {}.{} with event type {}", model.name(), env.getField().getName(), eventType);

        final FieldAuthorizer authorizer = FieldAuthorizerContext.resolve(env);
        if (model.hasAuthRoles()) {
            if (!authorizer.isAuthorized(model.authRoles())) {
                log.warn("Access denied to model '{}'. Required roles: {}, user roles: {}",
                        model.name(), model.authRoles(), authorizer.getCurrentRoles());
                throw new AccessDeniedException(
                        "ACCESS_DENIED",
                        "Access denied to model '" + model.name() + "'. Required roles: " + model.authRoles()
                );
            }
        }

        final AnalyzedSelectionSet analyzed = SelectionSetAnalyzer.analyze(env, model, registry);
        if (analyzed != null) {
            SecurityPlannerInterceptor.verifySelectionAccess(model, analyzed, registry, authorizer);
        }

        final List<String> pkFieldNames = resolvePrimaryKeyFieldNames(model);
        if (eventType == NotifyEventType.DELETE && !pkFieldNames.isEmpty()) {
            SecurityPlannerInterceptor.verifyFieldAccess(model, pkFieldNames, authorizer);
        }

        String pkField = pkFieldNames.isEmpty() ? "id" : pkFieldNames.getFirst();
        FieldMetadata pkFieldMeta = model.findField(pkField).orElse(null);

        Object rawFilterId = null;
        if (env.containsArgument(idArgumentName) && env.getArgument(idArgumentName) != null) {
            rawFilterId = env.getArgument(idArgumentName);
        } else if (env.containsArgument("id") && env.getArgument("id") != null) {
            rawFilterId = env.getArgument("id");
        }
        if (rawFilterId != null && !pkFieldNames.isEmpty()) {
            SecurityPlannerInterceptor.verifyFieldAccess(model, pkFieldNames, authorizer);
        }
        final Object filterId = (rawFilterId != null && pkFieldMeta != null)
                ? EntityRowNormalizer.coerceToFieldType(rawFilterId, pkFieldMeta)
                : rawFilterId;

        final String activeTenantId = resolveActiveTenantId(env);

        EntityEventBroker broker = executionEngine.eventBroker()
                .orElseThrow(() -> new IllegalStateException("EntityEventBroker is not available on execution engine for subscriptions"));

        Flow.Publisher<EntityEvent> sourceFlowPublisher = broker.publisher(model.name(), eventType);

        Flow.Publisher<Object> transformedFlowPublisher = new Flow.Publisher<>() {
            @Override
            public void subscribe(Flow.Subscriber<? super Object> downstream) {
                sourceFlowPublisher.subscribe(new Flow.Subscriber<>() {
                    private Flow.Subscription subscription;

                    @Override
                    public void onSubscribe(Flow.Subscription sub) {
                        this.subscription = sub;
                        downstream.onSubscribe(sub);
                    }

                    @Override
                    public void onNext(EntityEvent event) {
                        try {
                            if (!matchesFilter(event, filterId, activeTenantId)) {
                                subscription.request(1);
                                return;
                            }

                            Object mapped = resolveEventPayload(event, activeTenantId, analyzed, authorizer);
                            if (mapped == null) {
                                subscription.request(1);
                                return;
                            }
                            downstream.onNext(mapped);
                        } catch (Throwable t) {
                            log.error("Error processing subscription event for {}: {}", model.name(), t.getMessage(), t);
                            downstream.onError(t);
                        }
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        downstream.onError(throwable);
                    }

                    @Override
                    public void onComplete() {
                        downstream.onComplete();
                    }
                });
            }
        };

        return FlowAdapters.toPublisher(transformedFlowPublisher);
    }

    private boolean matchesFilter(EntityEvent event, Object filterId, String activeTenantId) {
        if (event == null) {
            return false;
        }

        // 1. Zero cross-tenant event leak check
        if (model.isMultiTenant()) {
            if (activeTenantId != null && !activeTenantId.equals(event.tenantId())) {
                return false;
            }
            if (activeTenantId == null && event.tenantId() != null) {
                return false;
            }
        }

        // 2. ID filter check
        if (filterId != null) {
            if (event.entityId() == null) {
                return false;
            }
            String filterStr = String.valueOf(filterId);
            String eventIdStr = String.valueOf(event.entityId());
            if (!filterStr.equals(eventIdStr)) {
                return false;
            }
        }

        return true;
    }

    private Object resolveEventPayload(
            EntityEvent event,
            String activeTenantId,
            AnalyzedSelectionSet analyzed,
            FieldAuthorizer authorizer
    ) {
        if (eventType == NotifyEventType.DELETE) {
            List<String> pkFieldNames = resolvePrimaryKeyFieldNames(model);
            if (!pkFieldNames.isEmpty()) {
                SecurityPlannerInterceptor.verifyFieldAccess(model, pkFieldNames, authorizer);
            }
            return event.entityId();
        }

        String pkField = model.primaryKeyFields().isEmpty() ? "id" : model.primaryKeyFields().getFirst();
        String pkColumn = model.findField(pkField).map(FieldMetadata::dbColumnName).orElse(pkField);

        if (event.entityId() != null) {
            WherePredicate where = WherePredicate.eq(pkColumn, event.entityId());
            if (model.isMultiTenant() && activeTenantId != null) {
                where = where.and(WherePredicate.eq(model.tenantColumn(), activeTenantId));
            }

            List<ProjectedColumn> projectedColumns = resolveProjectedColumns(analyzed, authorizer);
            if (!projectedColumns.isEmpty()) {
                SelectQuery selectQuery = SelectQuery.from(model.tableName())
                        .columns(projectedColumns)
                        .where(where)
                        .limit(1)
                        .build();

                try {
                    Optional<Map<String, Object>> entityRow;
                    if (model.isMultiTenant() && activeTenantId != null) {
                        entityRow = TenantContext.supplyAsTenant(activeTenantId, () -> executionEngine.executeSelectOne(selectQuery));
                    } else {
                        entityRow = executionEngine.executeSelectOne(selectQuery);
                    }

                    if (entityRow.isPresent()) {
                        Map<String, Object> normalized = EntityRowNormalizer.normalize(entityRow.get(), model);
                        return filterAuthorizedPayload(normalized, analyzed, authorizer);
                    }
                } catch (Exception e) {
                    log.warn("Failed to re-query entity {} with ID {}: {}. Falling back to event payload.",
                            model.name(), event.entityId(), e.getMessage());
                }
            }
        }

        if (event.payload() != null && !event.payload().isEmpty()) {
            Map<String, Object> normalized = EntityRowNormalizer.normalize(event.payload(), model);
            return filterAuthorizedPayload(normalized, analyzed, authorizer);
        }

        return null;
    }

    private List<ProjectedColumn> resolveProjectedColumns(AnalyzedSelectionSet analyzed, FieldAuthorizer authorizer) {
        if (analyzed != null) {
            return SelectionSetAnalyzer.effectiveProjectedColumns(analyzed);
        }
        List<ProjectedColumn> cols = new ArrayList<>();
        for (FieldMetadata field : model.fields()) {
            if (field.isRelation() || field.isPrivate()) {
                continue;
            }
            if (field.hasAuthRoles() && (authorizer == null || !authorizer.isAuthorized(field.authRoles()))) {
                continue;
            }
            cols.add(ProjectedColumn.of(field.dbColumnName(), null));
        }
        return cols.isEmpty() ? List.of(SelectionSetAnalyzer.EMPTY_PROJECTION_MARKER) : cols;
    }

    private Map<String, Object> filterAuthorizedPayload(
            Map<String, Object> normalized,
            AnalyzedSelectionSet analyzed,
            FieldAuthorizer authorizer
    ) {
        if (normalized == null) {
            return null;
        }
        Map<String, Object> filtered = new LinkedHashMap<>(normalized);
        filtered.remove(SelectionSetAnalyzer.EMPTY_PROJECTION_ALIAS);
        for (FieldMetadata field : model.fields()) {
            if (field.isPrivate() || (field.hasAuthRoles() && (authorizer == null || !authorizer.isAuthorized(field.authRoles())))) {
                filtered.remove(field.name());
                filtered.remove(field.dbColumnName());
            }
        }
        java.util.Set<String> hidden = SelectionSetAnalyzer.hiddenFieldsToStrip(analyzed);
        if (!hidden.isEmpty()) {
            return ResponseAssembler.stripHidden(filtered, hidden);
        }
        return filtered;
    }

    private static List<String> resolvePrimaryKeyFieldNames(ModelMetadata model) {
        if (!model.primaryKeyFields().isEmpty()) {
            return model.primaryKeyFields();
        }
        return model.hasField("id") ? List.of("id") : List.of();
    }

    private String resolveActiveTenantId(DataFetchingEnvironment env) {
        String trustedTenant = null;
        Optional<String> ctxTenant = TenantContext.getCurrentTenantId();
        if (ctxTenant.isPresent() && !ctxTenant.get().isBlank()) {
            trustedTenant = ctxTenant.get();
        } else if (env.getGraphQlContext() != null) {
            Object tenantObj = env.getGraphQlContext().get("tenantId");
            if (tenantObj != null && !tenantObj.toString().isBlank()) {
                trustedTenant = tenantObj.toString().trim();
            }
        }

        // Never treat client-supplied tenantId argument as proof of identity.
        // If provided, ensure it matches the authenticated tenant context.
        if (env.containsArgument("tenantId") && env.getArgument("tenantId") != null) {
            String argTenant = env.getArgument("tenantId").toString().trim();
            if (trustedTenant == null) {
                log.warn("Client supplied tenantId argument '{}' without trusted tenant context", argTenant);
                throw new AccessDeniedException(
                        "UNTRUSTED_TENANT_ARGUMENT",
                        "Client-supplied tenant argument cannot be used as proof of tenant identity"
                );
            }
            if (!trustedTenant.equals(argTenant)) {
                log.warn("Client supplied spoofed tenantId argument '{}' which does not match authenticated tenant '{}'",
                        argTenant, trustedTenant);
                throw new AccessDeniedException(
                        "TENANT_MISMATCH",
                        "Supplied tenantId argument does not match authenticated tenant context"
                );
            }
        }

        if (model.isMultiTenant() && !TenantBypassContext.isBypassed() && (trustedTenant == null || trustedTenant.isBlank())) {
            throw new TenantContextMissingException(model.name(), "SUBSCRIBE");
        }

        return trustedTenant;
    }
}
