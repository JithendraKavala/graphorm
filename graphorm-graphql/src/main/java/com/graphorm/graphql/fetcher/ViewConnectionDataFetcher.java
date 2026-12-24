package com.graphorm.graphql.fetcher;

import com.graphorm.jdbc.dialect.PostgreSqlDialect;

import com.graphorm.core.execution.QueryExecutionEngine;

import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.exception.GraphOrmException;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.ViewModelMetadata;
import com.graphorm.core.pagination.CursorCodec;
import com.graphorm.core.pagination.KeysetPredicateGenerator;
import com.graphorm.core.query.OrderByClause;
import com.graphorm.core.query.ProjectedColumn;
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
import com.graphorm.jdbc.dialect.SqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import com.graphorm.jdbc.view.ViewQueryPlanner;
import graphql.schema.DataFetcher;
import graphql.schema.DataFetchingEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Relay-spec compliant GraphQL {@link DataFetcher} for keyset cursor-paginated queries
 * on View Models returning a {@link Connection}.
 */
public class ViewConnectionDataFetcher implements DataFetcher<Connection<Map<String, Object>>> {

    private static final Logger log = LoggerFactory.getLogger(ViewConnectionDataFetcher.class);
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final ViewModelMetadata view;
    private final ModelRegistry registry;
    private final QueryExecutionEngine executor;
    private final ArgumentBinder argumentBinder;
    private final SqlDialect dialect;

    public ViewConnectionDataFetcher(
            ViewModelMetadata view,
            ModelRegistry registry,
            QueryExecutionEngine executor,
            ArgumentBinder argumentBinder,
            SqlDialect dialect
    ) {
        this.view = Objects.requireNonNull(view, "ViewModelMetadata must not be null");
        this.registry = registry;
        this.executor = Objects.requireNonNull(executor, "QueryExecutionEngine must not be null");
        this.argumentBinder = argumentBinder != null ? argumentBinder : new ArgumentBinder();
        this.dialect = dialect != null ? dialect : (executor instanceof JdbcExecutor je ? je.dialect() : new PostgreSqlDialect());
    }

    @Override
    public Connection<Map<String, Object>> get(DataFetchingEnvironment env) {
        log.debug("Executing ViewConnectionDataFetcher for view: {}", view.name());

        if (view.hasAuthRoles()) {
            FieldAuthorizer authorizer = FieldAuthorizerContext.resolve(env);
            if (!authorizer.isAuthorized(view.authRoles())) {
                log.warn("Access denied to view '{}'. Required roles: {}, user roles: {}",
                        view.name(), view.authRoles(), authorizer.getCurrentRoles());
                throw new AccessDeniedException(
                        "ACCESS_DENIED",
                        "Access denied to view '" + view.name() + "'. Required roles: " + view.authRoles()
                );
            }
        }

        FieldAuthorizer authorizer = FieldAuthorizerContext.resolve(env);
        Set<String> requested = new HashSet<>();
        Set<String> nodeRequested = new LinkedHashSet<>();
        AnalyzedSelectionSet analyzedNode = null;
        if (env.getSelectionSet() != null && env.getSelectionSet().getFields() != null) {
            env.getSelectionSet().getFields().stream()
                    .map(graphql.schema.SelectedField::getName)
                    .forEach(requested::add);

            try {
                List<graphql.schema.SelectedField> edgeNodes = env.getSelectionSet().getFields("edges/node");
                if (edgeNodes != null && !edgeNodes.isEmpty() && edgeNodes.get(0).getSelectionSet() != null) {
                    analyzedNode = SelectionSetAnalyzer.analyze(edgeNodes.get(0).getSelectionSet(), view, registry, authorizer);
                    SecurityPlannerInterceptor.verifySelectionAccess(view, analyzedNode, registry, authorizer);
                }
                List<graphql.schema.SelectedField> nodeFields = env.getSelectionSet().getFields("edges/node/*");
                if (nodeFields != null) {
                    nodeFields.stream()
                            .map(graphql.schema.SelectedField::getName)
                            .forEach(name -> {
                                requested.add(name);
                                if (view.hasField(name)) {
                                    nodeRequested.add(name);
                                }
                            });
                }
            } catch (AccessDeniedException ade) {
                throw ade;
            } catch (Exception ignored) {
            }

            for (FieldMetadata field : view.fields()) {
                if ((field.hasAuthRoles() || field.isPrivate()) && requested.contains(field.name())) {
                    SecurityPlannerInterceptor.verifyFieldAccess(view, List.of(field.name()), authorizer);
                }
            }
        }

        List<FieldMetadata> tieBreakerFields = SelectionSetAnalyzer.resolveCursorTieBreakerFields(view, authorizer);
        if (tieBreakerFields.isEmpty()) {
            throw new GraphOrmException(
                    "CURSOR_PAGINATION_UNSUPPORTED",
                    "Cursor pagination requires a safe, authorized unique key on view '" + view.name() + "'"
            );
        }

        List<OrderByClause> orderBy = argumentBinder.bindOrderBy(env, view);
        List<OrderByClause> effectiveOrderBy = orderBy;
        for (FieldMetadata tbField : tieBreakerFields) {
            effectiveOrderBy = KeysetPredicateGenerator.ensureTieBreaker(effectiveOrderBy, tbField.dbColumnName());
        }

        Set<String> selectedFieldNames = new LinkedHashSet<>();
        if (analyzedNode != null) {
            selectedFieldNames.addAll(analyzedNode.completeProjectedFields());
        } else if (!nodeRequested.isEmpty()) {
            selectedFieldNames.addAll(nodeRequested);
        } else if (env.getSelectionSet() == null) {
            selectedFieldNames.addAll(BatchRelationDataLoader.authorizedNonPrivateFields(view, authorizer));
        }
        for (OrderByClause ob : effectiveOrderBy) {
            FieldMetadata obField = SelectionSetAnalyzer.findFieldByNameOrColumn(view, ob.column()).orElse(null);
            if (obField != null && !obField.isRelation() && !obField.isPrivate()
                    && (!obField.hasAuthRoles() || authorizer.isAuthorized(obField.authRoles()))) {
                selectedFieldNames.add(obField.name());
            }
        }

        Set<String> planFields = selectedFieldNames.isEmpty()
                ? Set.of(SelectionSetAnalyzer.EMPTY_PROJECTION_ALIAS)
                : selectedFieldNames;

        ViewQueryPlanner.ViewQueryBuilder viewBuilder = ViewQueryPlanner.plan(
                view,
                registry,
                planFields,
                dialect
        );

        WherePredicate where = argumentBinder.bindWhere(env, view);
        if (where != null) {
            viewBuilder.where(where);
        }

        if (!effectiveOrderBy.isEmpty()) {
            viewBuilder.orderBy(effectiveOrderBy.toArray(new OrderByClause[0]));
        }

        String after = argumentBinder.bindAfter(env);
        String before = argumentBinder.bindBefore(env);
        Integer first = argumentBinder.bindFirst(env);
        Integer last = argumentBinder.bindLast(env);

        int requestedSize = first != null && first > 0 ? first : (last != null && last > 0 ? last : DEFAULT_PAGE_SIZE);
        int pageSize = Math.min(requestedSize, MAX_PAGE_SIZE);

        SelectQuery.Builder builder = viewBuilder.toSelectQueryBuilder();
        SelectQuery planned = builder.build();
        List<OrderByClause> queryOrderBy = planned.orderBy().isEmpty() ? effectiveOrderBy : planned.orderBy();
        if (after != null) {
            WherePredicate keysetPred = KeysetPredicateGenerator.generatePredicate(
                    queryOrderBy, CursorCodec.decode(after), true);
            builder.where(planned.where() == null ? keysetPred : planned.where().and(keysetPred));
        } else if (before != null) {
            WherePredicate keysetPred = KeysetPredicateGenerator.generatePredicate(
                    queryOrderBy, CursorCodec.decode(before), false);
            builder.where(planned.where() == null ? keysetPred : planned.where().and(keysetPred));
        }

        // Fetch pageSize + 1 to determine hasNextPage; avoid builder.first(...) so SelectBuilder
        // does not inject a hard-coded "id" tie-breaker when a different unique key is selected.
        builder.limit(pageSize + 1);

        SelectQuery query = SelectionSetAnalyzer.withEmptyProjectionMarker(builder.build());
        List<Map<String, Object>> rows = executor.queryForList(query);

        boolean hasMore = rows.size() > pageSize;
        List<Map<String, Object>> pageRows = hasMore ? rows.subList(0, pageSize) : rows;

        Set<String> hiddenToStrip = BatchRelationDataLoader.collectHiddenFieldsToStrip(
                view,
                authorizer,
                analyzedNode != null || !nodeRequested.isEmpty(),
                analyzedNode != null ? analyzedNode.requestedScalarFields() : nodeRequested,
                analyzedNode != null ? analyzedNode.hiddenDependencyFields() : Set.of(),
                analyzedNode != null && !analyzedNode.requestedRelations().isEmpty()
        );

        List<Edge<Map<String, Object>>> edges = new ArrayList<>(pageRows.size());
        for (Map<String, Object> row : pageRows) {
            Map<String, Object> normalized = EntityRowNormalizer.normalize(row, view);
            List<Object> cursorValues = new ArrayList<>();
            for (OrderByClause ob : queryOrderBy) {
                cursorValues.add(SelectionSetAnalyzer.resolveCursorValue(row, normalized, view, ob));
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
            SelectQuery.Builder countBuilder = viewBuilder.toSelectQueryBuilder();
            SelectQuery countQuery = countBuilder.columns(List.of(ProjectedColumn.of("COUNT(*)", "cnt")))
                    .build();
            totalCount = executor.queryForObject(countQuery)
                    .map(m -> ((Number) m.get("cnt")).intValue())
                    .orElse(0);
        }

        return new Connection<>(edges, pageInfo, totalCount);
    }
}
