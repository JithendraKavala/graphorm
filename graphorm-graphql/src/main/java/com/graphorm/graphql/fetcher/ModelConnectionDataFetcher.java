package com.graphorm.graphql.fetcher;

import com.graphorm.jdbc.dialect.PostgreSqlDialect;

import com.graphorm.core.execution.QueryExecutionEngine;

import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.exception.GraphOrmException;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.pagination.CursorCodec;
import com.graphorm.core.pagination.KeysetPredicateGenerator;
import com.graphorm.core.query.OrderByClause;
import com.graphorm.core.query.ProjectedColumn;
import com.graphorm.core.query.QueryGuards;
import com.graphorm.core.query.SelectQuery;
import com.graphorm.core.query.WherePredicate;
import com.graphorm.graphql.binding.ArgumentBinder;
import com.graphorm.graphql.loader.BatchRelationDataLoader;
import com.graphorm.graphql.pagination.Connection;
import com.graphorm.graphql.pagination.Edge;
import com.graphorm.graphql.pagination.PageInfo;
import com.graphorm.graphql.planner.AnalyzedSelectionSet;
import com.graphorm.graphql.planner.SelectionSetAnalyzer;
import com.graphorm.graphql.response.ResponseAssembler;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.graphql.security.FieldAuthorizerContext;
import com.graphorm.graphql.security.SecurityPlannerInterceptor;
import com.graphorm.jdbc.builder.SelectBuilder;
import com.graphorm.jdbc.dialect.SqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import graphql.schema.DataFetcher;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.SelectedField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Relay-spec compliant GraphQL {@link DataFetcher} for keyset cursor-paginated queries
 * returning a {@link Connection}.
 */
public class ModelConnectionDataFetcher implements DataFetcher<Connection<Map<String, Object>>> {

    private static final Logger log = LoggerFactory.getLogger(ModelConnectionDataFetcher.class);
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final ModelMetadata model;
    private final ModelRegistry registry;
    private final QueryExecutionEngine executor;
    private final ArgumentBinder argumentBinder;
    private final SqlDialect dialect;

    public ModelConnectionDataFetcher(
            ModelMetadata model,
            ModelRegistry registry,
            QueryExecutionEngine executor,
            ArgumentBinder argumentBinder,
            SqlDialect dialect
    ) {
        this.model = Objects.requireNonNull(model, "ModelMetadata must not be null");
        this.registry = registry;
        this.executor = Objects.requireNonNull(executor, "QueryExecutionEngine must not be null");
        this.argumentBinder = argumentBinder != null ? argumentBinder : new ArgumentBinder();
        this.dialect = dialect != null ? dialect : (executor instanceof JdbcExecutor je ? je.dialect() : new PostgreSqlDialect());
    }

    @Override
    public Connection<Map<String, Object>> get(DataFetchingEnvironment env) {
        log.debug("Executing ModelConnectionDataFetcher for model: {}", model.name());

        if (model.hasAuthRoles()) {
            FieldAuthorizer authorizer = FieldAuthorizerContext.resolve(env);
            if (!authorizer.isAuthorized(model.authRoles())) {
                log.warn("Access denied to model '{}'. Required roles: {}, user roles: {}",
                        model.name(), model.authRoles(), authorizer.getCurrentRoles());
                throw new AccessDeniedException(
                        "ACCESS_DENIED",
                        "Access denied to model '" + model.name() + "'. Required roles: " + model.authRoles()
                );
            }
        }

        // Verify field-level authorization for requested fields (including nested under edges/node/*)
        FieldAuthorizer authorizer = FieldAuthorizerContext.resolve(env);
        Set<String> requested = new HashSet<>();
        Set<String> nodeRequested = new HashSet<>();
        AnalyzedSelectionSet analyzedNode = null;
        if (env.getSelectionSet() != null && env.getSelectionSet().getFields() != null) {
            env.getSelectionSet().getFields().stream()
                    .map(SelectedField::getName)
                    .forEach(requested::add);

            try {
                List<SelectedField> edgeNodes = env.getSelectionSet().getFields("edges/node");
                if (edgeNodes != null && !edgeNodes.isEmpty() && edgeNodes.get(0).getSelectionSet() != null) {
                    analyzedNode = SelectionSetAnalyzer.analyze(edgeNodes.get(0).getSelectionSet(), model, registry, authorizer);
                    SecurityPlannerInterceptor.verifySelectionAccess(model, analyzedNode, registry, authorizer);
                }
                List<SelectedField> nodeFields = env.getSelectionSet().getFields("edges/node/*");
                if (nodeFields != null) {
                    nodeFields.stream()
                            .map(SelectedField::getName)
                            .forEach(name -> {
                                requested.add(name);
                                nodeRequested.add(name);
                            });
                }
            } catch (AccessDeniedException ade) {
                throw ade;
            } catch (Exception ignored) {
            }

            for (FieldMetadata field : model.fields()) {
                if ((field.hasAuthRoles() || field.isPrivate()) && requested.contains(field.name())) {
                    SecurityPlannerInterceptor.verifyFieldAccess(model, List.of(field.name()), authorizer);
                }
            }
        }

        List<FieldMetadata> tieBreakerFields = SelectionSetAnalyzer.resolveCursorTieBreakerFields(model, authorizer);
        if (tieBreakerFields.isEmpty()) {
            throw new GraphOrmException(
                    "CURSOR_PAGINATION_UNSUPPORTED",
                    "Cursor pagination requires a safe, authorized unique key on model '" + model.name() + "'"
            );
        }

        SelectQuery.Builder builder = SelectBuilder.forEntity(model, registry);

        WherePredicate filterWhere = argumentBinder.bindWhere(env, model);

        List<OrderByClause> orderBy = argumentBinder.bindOrderBy(env, model);
        List<OrderByClause> effectiveOrderBy = orderBy;
        for (FieldMetadata tbField : tieBreakerFields) {
            effectiveOrderBy = KeysetPredicateGenerator.ensureTieBreaker(effectiveOrderBy, tbField.dbColumnName());
        }
        builder.orderBy(effectiveOrderBy);

        if (analyzedNode != null) {
            List<ProjectedColumn> columns = new ArrayList<>(analyzedNode.projectedColumns());
            appendOrderByColumns(columns, effectiveOrderBy, authorizer);
            builder.columns(columns.isEmpty() ? List.of(SelectionSetAnalyzer.EMPTY_PROJECTION_MARKER) : columns);
        } else if (env.getSelectionSet() != null) {
            List<ProjectedColumn> columns = new ArrayList<>();
            for (String fieldName : nodeRequested) {
                if (model.hasField(fieldName)) {
                    FieldMetadata field = model.getField(fieldName);
                    if (!field.isRelation() && !field.isPrivate()
                            && (!field.hasAuthRoles() || authorizer.isAuthorized(field.authRoles()))) {
                        String alias = !field.name().equals(field.dbColumnName()) ? field.name() : null;
                        columns.add(ProjectedColumn.of(field.dbColumnName(), alias));
                    }
                }
            }
            appendOrderByColumns(columns, effectiveOrderBy, authorizer);
            builder.columns(columns.isEmpty() ? List.of(SelectionSetAnalyzer.EMPTY_PROJECTION_MARKER) : columns);
        } else {
            List<ProjectedColumn> columns = new ArrayList<>();
            for (String allowedField : BatchRelationDataLoader.authorizedNonPrivateFields(model, authorizer)) {
                FieldMetadata field = model.getField(allowedField);
                String alias = !field.name().equals(field.dbColumnName()) ? field.name() : null;
                columns.add(ProjectedColumn.of(field.dbColumnName(), alias));
            }
            appendOrderByColumns(columns, effectiveOrderBy, authorizer);
            builder.columns(columns.isEmpty() ? List.of(SelectionSetAnalyzer.EMPTY_PROJECTION_MARKER) : columns);
        }

        String after = argumentBinder.bindAfter(env);
        String before = argumentBinder.bindBefore(env);
        Integer first = argumentBinder.bindFirst(env);
        Integer last = argumentBinder.bindLast(env);

        int requestedSize = first != null && first > 0 ? first : (last != null && last > 0 ? last : DEFAULT_PAGE_SIZE);
        int pageSize = Math.min(requestedSize, MAX_PAGE_SIZE);

        WherePredicate pageWhere = filterWhere;
        if (after != null) {
            WherePredicate keysetPred = KeysetPredicateGenerator.generatePredicate(
                    effectiveOrderBy, CursorCodec.decode(after), true);
            pageWhere = pageWhere == null ? keysetPred : pageWhere.and(keysetPred);
        } else if (before != null) {
            WherePredicate keysetPred = KeysetPredicateGenerator.generatePredicate(
                    effectiveOrderBy, CursorCodec.decode(before), false);
            pageWhere = pageWhere == null ? keysetPred : pageWhere.and(keysetPred);
        }
        if (pageWhere != null) {
            builder.where(pageWhere);
        }

        // Fetch pageSize + 1 to determine hasNextPage; avoid builder.first(...) so SelectBuilder
        // does not inject a hard-coded "id" tie-breaker when a different unique key is selected.
        builder.limit(pageSize + 1);

        SelectQuery query = builder.build();
        List<Map<String, Object>> rows = executor.queryForList(query);

        boolean hasMore = rows.size() > pageSize;
        List<Map<String, Object>> pageRows = hasMore ? rows.subList(0, pageSize) : rows;

        Set<String> hiddenToStrip = BatchRelationDataLoader.collectHiddenFieldsToStrip(
                model,
                authorizer,
                analyzedNode != null || !nodeRequested.isEmpty(),
                analyzedNode != null ? analyzedNode.requestedScalarFields() : nodeRequested,
                analyzedNode != null ? analyzedNode.hiddenDependencyFields() : Set.of(),
                analyzedNode != null && !analyzedNode.requestedRelations().isEmpty()
        );

        List<Edge<Map<String, Object>>> edges = new ArrayList<>(pageRows.size());
        for (Map<String, Object> row : pageRows) {
            Map<String, Object> normalized = EntityRowNormalizer.normalize(row, model);
            List<Object> cursorValues = new ArrayList<>();
            for (OrderByClause ob : effectiveOrderBy) {
                cursorValues.add(SelectionSetAnalyzer.resolveCursorValue(row, normalized, model, ob));
            }
            String cursor = CursorCodec.encode(cursorValues);
            if (!hiddenToStrip.isEmpty()) {
                normalized = ResponseAssembler.stripHidden(normalized, hiddenToStrip);
            }
            edges.add(new Edge<>(normalized, cursor));
        }

        boolean hasNextPage = (first != null || after != null) ? hasMore : false;
        boolean hasPreviousPage = (last != null || before != null) ? hasMore : (after != null);
        String startCursor = edges.isEmpty() ? null : edges.get(0).cursor();
        String endCursor = edges.isEmpty() ? null : edges.get(edges.size() - 1).cursor();

        PageInfo pageInfo = new PageInfo(hasNextPage, hasPreviousPage, startCursor, endCursor);

        Integer totalCount = null;
        if (env.getSelectionSet() != null && env.getSelectionSet().contains("totalCount")) {
            SelectQuery.Builder countBuilder = SelectQuery.from(model.tableName())
                    .column("COUNT(*)", "cnt")
                    .where(filterWhere);
            if (model.isMultiTenant()) {
                String tenantId = QueryGuards.requireTenantContext(model, "SELECT");
                if (tenantId != null) {
                    countBuilder.tenantWhere(WherePredicate.equal(model.tenantColumn(), tenantId));
                }
            }
            SelectQuery countQuery = countBuilder.build();
            totalCount = executor.queryForObject(countQuery)
                    .map(m -> ((Number) m.get("cnt")).intValue())
                    .orElse(0);
        }

        return new Connection<>(edges, pageInfo, totalCount);
    }

    private void appendOrderByColumns(
            List<ProjectedColumn> columns,
            List<OrderByClause> effectiveOrderBy,
            FieldAuthorizer authorizer
    ) {
        Set<String> projectedExprs = new HashSet<>();
        for (ProjectedColumn pc : columns) {
            projectedExprs.add(pc.expression());
            if (pc.alias() != null) {
                projectedExprs.add(pc.alias());
            }
        }
        for (OrderByClause ob : effectiveOrderBy) {
            FieldMetadata obField = SelectionSetAnalyzer.findFieldByNameOrColumn(model, ob.column()).orElse(null);
            if (obField == null || obField.isPrivate()
                    || (obField.hasAuthRoles() && (authorizer == null || !authorizer.isAuthorized(obField.authRoles())))) {
                continue;
            }
            String obDbCol = obField.dbColumnName();
            if (!projectedExprs.contains(obDbCol) && !projectedExprs.contains(ob.column())) {
                String obAlias = !obField.name().equals(obDbCol) ? obField.name() : null;
                columns.add(ProjectedColumn.hidden(obDbCol, obAlias));
                projectedExprs.add(obDbCol);
            }
        }
    }
}
