package com.graphorm.graphql.planner;

import com.graphorm.core.metadata.EntityMetadata;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.RelationMetadata;
import com.graphorm.core.metadata.ViewModelMetadata;
import com.graphorm.core.query.OrderByClause;
import com.graphorm.core.query.ProjectedColumn;
import com.graphorm.core.query.SelectQuery;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.graphql.security.FieldAuthorizerContext;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingFieldSelectionSet;
import graphql.schema.SelectedField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Traverses GraphQL {@link DataFetchingFieldSelectionSet} to construct an AST-level field tree,
 * project only requested database columns (TASK-11.2), and auto-inject hidden foreign key dependencies
 * required for downstream relationship fetching (TASK-11.3).
 */
public final class SelectionSetAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(SelectionSetAnalyzer.class);

    private static final Set<String> META_FIELDS = Set.of(
            "__typename",
            "__schema",
            "__type"
    );

    public static final String EMPTY_PROJECTION_ALIAS = "_graphorm_empty";

    public static final ProjectedColumn EMPTY_PROJECTION_MARKER =
            ProjectedColumn.hidden("COALESCE(1, 1)", EMPTY_PROJECTION_ALIAS);

    private SelectionSetAnalyzer() {}

    private static List<SelectedField> extractRawFields(DataFetchingFieldSelectionSet selectionSet) {
        if (selectionSet == null) {
            return Collections.emptyList();
        }
        List<SelectedField> fields = selectionSet.getImmediateFields();
        if (fields == null || fields.isEmpty()) {
            fields = selectionSet.getFields();
        }
        return fields != null ? fields : Collections.emptyList();
    }

    /**
     * Traverses the GraphQL {@link DataFetchingFieldSelectionSet} and builds a clean field tree,
     * stripping introspection meta-fields.
     *
     * @param selectionSet the GraphQL Java selection set (may be null)
     * @return map of field name to {@link FieldTreeNode}
     */
    public static Map<String, FieldTreeNode> extractTree(DataFetchingFieldSelectionSet selectionSet) {
        if (selectionSet == null) {
            return Collections.emptyMap();
        }

        Map<String, FieldTreeNode> tree = new LinkedHashMap<>();
        List<SelectedField> fields = extractRawFields(selectionSet);

        if (!fields.isEmpty()) {
            for (SelectedField field : fields) {
                String fieldName = field.getName();
                if (META_FIELDS.contains(fieldName)) {
                    continue;
                }

                String alias = field.getAlias();
                Map<String, FieldTreeNode> children = Collections.emptyMap();
                if (field.getSelectionSet() != null) {
                    children = extractTree(field.getSelectionSet());
                }

                FieldTreeNode node = FieldTreeNode.of(fieldName, alias, field.getArguments(), children);
                tree.put(node.resultKey(), node);
            }
        }

        return Collections.unmodifiableMap(tree);
    }

    /**
     * Convenience overload accepting {@link DataFetchingEnvironment}.
     */
    public static AnalyzedSelectionSet analyze(
            DataFetchingEnvironment env,
            EntityMetadata entity,
            ModelRegistry registry
    ) {
        FieldAuthorizer authorizer = env != null ? FieldAuthorizerContext.resolve(env) : FieldAuthorizerContext.resolve(null);
        return analyze(env != null ? env.getSelectionSet() : null, entity, registry, authorizer);
    }

    /**
     * Analyzes the selection set against the entity metadata and model registry,
     * determining requested scalar fields, requested relations, and injecting required hidden FK dependencies.
     *
     * @param selectionSet the selection set from {@link graphql.schema.DataFetchingEnvironment}
     * @param entity       the target model or view model metadata
     * @param registry     the model registry (for relation key lookups)
     * @return analyzed selection set containing projection columns and hidden dependencies
     */
    public static AnalyzedSelectionSet analyze(
            DataFetchingFieldSelectionSet selectionSet,
            EntityMetadata entity,
            ModelRegistry registry
    ) {
        return analyze(selectionSet, entity, registry, FieldAuthorizerContext.resolve(null));
    }

    /**
     * Analyzes the selection set against the entity metadata, model registry, and active authorizer,
     * distinguishing unavailable, genuinely empty, and metadata-only selections so that private
     * or unauthorized fields are never implicitly added to {@code requestedScalarFields}.
     *
     * @param selectionSet the selection set from {@link graphql.schema.DataFetchingEnvironment}
     * @param entity       the target model or view model metadata
     * @param registry     the model registry (for relation key lookups)
     * @param authorizer   the active field authorizer used to filter fallback projections
     * @return analyzed selection set containing projection columns and hidden dependencies
     */
    public static AnalyzedSelectionSet analyze(
            DataFetchingFieldSelectionSet selectionSet,
            EntityMetadata entity,
            ModelRegistry registry,
            FieldAuthorizer authorizer
    ) {
        if (entity == null) {
            Map<String, FieldTreeNode> tree = extractTree(selectionSet);
            return new AnalyzedSelectionSet(null, tree, Set.of(), Map.of(), Set.of(), List.of());
        }

        boolean selectionUnavailable = (selectionSet == null);
        List<SelectedField> rawFields = extractRawFields(selectionSet);
        boolean genuinelyEmpty = !selectionUnavailable && rawFields.isEmpty();
        Map<String, FieldTreeNode> tree = extractTree(selectionSet);
        boolean metadataOnly = !selectionUnavailable && !rawFields.isEmpty() && tree.isEmpty();

        Set<String> requestedScalarFields = new LinkedHashSet<>();
        Map<String, FieldTreeNode> requestedRelations = new LinkedHashMap<>();
        List<ProjectedColumn> projectedColumns = new ArrayList<>();
        Set<String> hiddenDependencyFields = new LinkedHashSet<>();

        // Unavailable or genuinely empty selection sets fall back ONLY to non-private, authorized fields.
        if (selectionUnavailable || genuinelyEmpty) {
            populateSafeFallbackFields(entity, authorizer, requestedScalarFields, projectedColumns);
            if (projectedColumns.isEmpty()) {
                addMinimalProjection(entity, hiddenDependencyFields, projectedColumns);
            }
            return new AnalyzedSelectionSet(
                    entity,
                    tree,
                    requestedScalarFields,
                    requestedRelations,
                    hiddenDependencyFields,
                    projectedColumns
            );
        }

        // Metadata-only selection (e.g. __typename): do NOT request all entity fields; project only minimal column(s).
        if (metadataOnly) {
            addMinimalProjection(entity, hiddenDependencyFields, projectedColumns);
            return new AnalyzedSelectionSet(
                    entity,
                    tree,
                    requestedScalarFields,
                    requestedRelations,
                    hiddenDependencyFields,
                    projectedColumns
            );
        }

        // 1. Separate direct scalar fields and relations
        for (FieldTreeNode node : tree.values()) {
            String fieldName = node.name();

            if (isRelationField(entity, fieldName)) {
                FieldTreeNode existing = requestedRelations.get(fieldName);
                if (existing == null) {
                    requestedRelations.put(fieldName, node);
                } else {
                    Map<String, FieldTreeNode> mergedChildren = new LinkedHashMap<>(existing.children());
                    mergedChildren.putAll(node.children());
                    requestedRelations.put(fieldName, FieldTreeNode.of(
                            existing.name(), existing.alias(), existing.arguments(), mergedChildren
                    ));
                }
            } else if (entity.hasField(fieldName)) {
                FieldMetadata field = entity.getField(fieldName);
                if (requestedScalarFields.add(fieldName)) {
                    // Always project under canonical field name so EntityRowNormalizer and GraphQL PropertyDataFetcher resolve all client aliases
                    String colAlias = !field.name().equals(field.dbColumnName()) ? field.name() : null;
                    projectedColumns.add(ProjectedColumn.of(field.dbColumnName(), colAlias));
                }
            }
        }

        // If tree was non-empty (e.g. custom/unmapped GraphQL fields) but matched no entity scalars or relations,
        // project only minimal column(s) instead of requesting all entity fields.
        if (requestedScalarFields.isEmpty() && requestedRelations.isEmpty()) {
            addMinimalProjection(entity, hiddenDependencyFields, projectedColumns);
        }

        // 2. Hidden Dependency Foreign Key Injection (TASK-11.3)
        for (String relationName : requestedRelations.keySet()) {
            RelationMetadata relation = findRelation(entity, relationName);
            if (relation == null) {
                continue;
            }

            String sourceJoinField = determineSourceJoinField(entity, relation, registry);
            if (sourceJoinField != null && !requestedScalarFields.contains(sourceJoinField)) {
                if (entity.hasField(sourceJoinField)) {
                    FieldMetadata joinField = entity.getField(sourceJoinField);
                    String dbCol = joinField.dbColumnName();

                    // Check if already in projected columns (e.g. via column name)
                    boolean alreadyProjected = projectedColumns.stream()
                            .anyMatch(c -> c.expression().equalsIgnoreCase(dbCol));

                    if (!alreadyProjected) {
                        log.debug("Auto-injecting hidden dependency column '{}' ({}) for downstream relation '{}'",
                                dbCol, sourceJoinField, relationName);
                        projectedColumns.add(ProjectedColumn.hidden(dbCol, null));
                        hiddenDependencyFields.add(sourceJoinField);
                        if (!sourceJoinField.equalsIgnoreCase(dbCol)) {
                            hiddenDependencyFields.add(dbCol);
                        }
                    }
                }
            }
        }

        return new AnalyzedSelectionSet(
                entity,
                tree,
                requestedScalarFields,
                requestedRelations,
                hiddenDependencyFields,
                projectedColumns
        );
    }

    private static boolean isRelationField(EntityMetadata entity, String fieldName) {
        if (entity.hasField(fieldName) && entity.getField(fieldName).isRelation()) {
            return true;
        }
        if (entity instanceof ModelMetadata model) {
            return model.relations().stream().anyMatch(r -> r.relationName().equalsIgnoreCase(fieldName));
        }
        return false;
    }

    private static RelationMetadata findRelation(EntityMetadata entity, String relationName) {
        if (entity instanceof ModelMetadata model) {
            return model.relations().stream()
                    .filter(r -> r.relationName().equalsIgnoreCase(relationName))
                    .findFirst()
                    .orElse(null);
        }
        return null;
    }

    private static String determineSourceJoinField(EntityMetadata entity, RelationMetadata relation, ModelRegistry registry) {
        // Direct foreign key fields on relation (only if present on source entity)
        if (!relation.foreignKeyFields().isEmpty() && entity.hasField(relation.foreignKeyFields().getFirst())) {
            return relation.foreignKeyFields().getFirst();
        }

        if (registry != null) {
            Optional<ModelMetadata> targetOpt = registry.findModel(relation.targetModel());
            if (targetOpt.isPresent()) {
                ModelMetadata target = targetOpt.get();
                for (RelationMetadata inv : target.relations()) {
                    if (inv.targetModel().equalsIgnoreCase(entity.name()) && !inv.foreignKeyFields().isEmpty()) {
                        return !inv.referenceFields().isEmpty()
                                ? inv.referenceFields().getFirst()
                                : (entity instanceof ModelMetadata m && !m.primaryKeyFields().isEmpty() ? m.primaryKeyFields().getFirst() : "id");
                    }
                }

                // Check conventional field name on target: e.g. <entityNameLower>Id
                String entityFkOnTarget = entity.name().toLowerCase(Locale.ROOT) + "Id";
                if (target.hasField(entityFkOnTarget)) {
                    return entity instanceof ModelMetadata m && !m.primaryKeyFields().isEmpty() ? m.primaryKeyFields().getFirst() : "id";
                }

                // Check conventional field name on source: e.g. <targetNameLower>Id
                String targetFkOnSource = target.name().toLowerCase(Locale.ROOT) + "Id";
                if (entity.hasField(targetFkOnSource)) {
                    return targetFkOnSource;
                }
            }
        }

        // Default to primary key
        return entity instanceof ModelMetadata m && !m.primaryKeyFields().isEmpty() ? m.primaryKeyFields().getFirst() : "id";
    }

    /**
     * Selects the minimal safe scalar field on an entity for queries that request no scalar fields
     * (such as metadata-only {@code __typename} queries).
     *
     * <p>Returns {@link Optional#empty()} when no non-relation, non-private, unrestricted field exists
     * so callers never fall back to implicitly projecting {@code @private} or {@code @auth}-protected columns.
     */
    public static Optional<FieldMetadata> selectMinimalField(EntityMetadata entity) {
        if (entity == null) {
            return Optional.empty();
        }
        if (entity instanceof ModelMetadata model && !model.primaryKeyFields().isEmpty()) {
            for (String pk : model.primaryKeyFields()) {
                FieldMetadata pkField = model.findField(pk).orElse(null);
                if (pkField != null && !pkField.isRelation() && !pkField.isPrivate() && !pkField.hasAuthRoles()) {
                    return Optional.of(pkField);
                }
            }
        }
        for (FieldMetadata field : entity.fields()) {
            if (!field.isRelation() && !field.isPrivate() && !field.hasAuthRoles()) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }

    /**
     * Resolves a declared unique key (single or composite) whose fields are all non-relation,
     * non-private, and authorized for the caller so keyset cursors remain deterministic without
     * leaking {@code @private} or unauthorized {@code @auth} values.
     *
     * <p>Order of preference:
     * <ol>
     *   <li>The entity's declared primary key (single or composite), if all key fields are safe.</li>
     *   <li>A declared single-column non-nullable unique field (via {@link FieldMetadata#isUnique()}
     *       or a single-column entry in {@link ModelMetadata#uniqueConstraints()}).</li>
     *   <li>A declared composite {@link ModelMetadata#uniqueConstraints()} entry where all fields
     *       are non-nullable and safe.</li>
     * </ol>
     *
     * @param entity     the target model or view metadata
     * @param authorizer the active field authorizer (defaults to {@link FieldAuthorizer#DENY_ALL} when null)
     * @return immutable list of tie-breaker fields, or an empty list if no safe unique key exists
     */
    public static List<FieldMetadata> resolveCursorTieBreakerFields(
            EntityMetadata entity,
            FieldAuthorizer authorizer
    ) {
        if (entity == null) {
            return List.of();
        }
        FieldAuthorizer auth = authorizer != null ? authorizer : FieldAuthorizer.DENY_ALL;

        // 1. Primary key (single or composite)
        if (entity instanceof ModelMetadata model && !model.primaryKeyFields().isEmpty()) {
            List<FieldMetadata> pkFields = resolveAllSafeFields(model, model.primaryKeyFields(), auth, false);
            if (!pkFields.isEmpty()) {
                return pkFields;
            }
        } else {
            List<FieldMetadata> pkFields = new ArrayList<>();
            boolean allSafe = true;
            for (FieldMetadata field : entity.fields()) {
                if (field.isPrimaryKey()) {
                    if (!isSafeCursorField(field, auth)) {
                        allSafe = false;
                        break;
                    }
                    pkFields.add(field);
                }
            }
            if (allSafe && !pkFields.isEmpty()) {
                return List.copyOf(pkFields);
            }
        }

        // 2. Single-column non-nullable @unique field
        for (FieldMetadata field : entity.fields()) {
            if (field.isUnique() && !field.isNullable() && isSafeCursorField(field, auth)) {
                return List.of(field);
            }
        }

        if (entity instanceof ModelMetadata model) {
            for (List<String> constraint : model.uniqueConstraints()) {
                if (constraint.size() == 1) {
                    List<FieldMetadata> uniqueFields = resolveAllSafeFields(model, constraint, auth, true);
                    if (!uniqueFields.isEmpty()) {
                        return uniqueFields;
                    }
                }
            }
            // 3. Composite non-nullable unique constraint
            for (List<String> constraint : model.uniqueConstraints()) {
                if (constraint.size() > 1) {
                    List<FieldMetadata> uniqueFields = resolveAllSafeFields(model, constraint, auth, true);
                    if (!uniqueFields.isEmpty()) {
                        return uniqueFields;
                    }
                }
            }
        }

        return List.of();
    }

    /**
     * Extracts the cursor value for an {@link OrderByClause} from a raw row map or normalized entity map,
     * handling qualified column names (e.g. {@code v.item_code}) and differing {@code name}/{@code dbColumnName}.
     */
    public static Object resolveCursorValue(
            Map<String, Object> row,
            Map<String, Object> normalized,
            EntityMetadata entity,
            OrderByClause ob
    ) {
        if (ob == null) {
            return null;
        }
        String col = ob.column();
        Object val = lookupColumnValue(row, normalized, col);
        if (val != null || containsColumnKey(row, normalized, col)) {
            return val;
        }
        String unqualified = col.contains(".") ? col.substring(col.lastIndexOf('.') + 1) : col;
        if (!unqualified.equals(col)) {
            val = lookupColumnValue(row, normalized, unqualified);
            if (val != null || containsColumnKey(row, normalized, unqualified)) {
                return val;
            }
        }
        if (entity != null) {
            FieldMetadata field = findFieldByNameOrColumn(entity, unqualified).orElse(null);
            if (field != null) {
                if (containsColumnKey(row, normalized, field.name())) {
                    return lookupColumnValue(row, normalized, field.name());
                }
                if (containsColumnKey(row, normalized, field.dbColumnName())) {
                    return lookupColumnValue(row, normalized, field.dbColumnName());
                }
            }
        }
        return null;
    }

    /**
     * Resolves a field on an entity by logical field name or mapped database column name
     * (case-insensitive fallback for {@code dbColumnName}).
     */
    public static Optional<FieldMetadata> findFieldByNameOrColumn(EntityMetadata entity, String nameOrColumn) {
        if (entity == null || nameOrColumn == null || nameOrColumn.isBlank()) {
            return Optional.empty();
        }
        Optional<FieldMetadata> direct = entity.findField(nameOrColumn);
        if (direct.isPresent()) {
            return direct;
        }
        String target = nameOrColumn.trim();
        String unqualified = target.contains(".") ? target.substring(target.lastIndexOf('.') + 1) : target;
        return entity.fields().stream()
                .filter(f -> unqualified.equalsIgnoreCase(f.name()) || unqualified.equalsIgnoreCase(f.dbColumnName()))
                .findFirst();
    }

    private static List<FieldMetadata> resolveAllSafeFields(
            EntityMetadata entity,
            List<String> fieldNames,
            FieldAuthorizer auth,
            boolean requireNonNullable
    ) {
        List<FieldMetadata> resolved = new ArrayList<>(fieldNames.size());
        for (String name : fieldNames) {
            FieldMetadata field = entity.findField(name).orElse(null);
            if (field == null || !isSafeCursorField(field, auth)) {
                return List.of();
            }
            if (requireNonNullable && field.isNullable()) {
                return List.of();
            }
            resolved.add(field);
        }
        return List.copyOf(resolved);
    }

    private static boolean isSafeCursorField(FieldMetadata field, FieldAuthorizer auth) {
        return field != null
                && !field.isRelation()
                && !field.isPrivate()
                && (!field.hasAuthRoles() || auth.isAuthorized(field.authRoles()));
    }

    private static boolean containsColumnKey(Map<String, Object> row, Map<String, Object> normalized, String key) {
        return (row != null && row.containsKey(key)) || (normalized != null && normalized.containsKey(key));
    }

    private static Object lookupColumnValue(Map<String, Object> row, Map<String, Object> normalized, String key) {
        if (row != null && row.containsKey(key)) {
            return row.get(key);
        }
        return normalized != null ? normalized.get(key) : null;
    }

    /**
     * Returns the columns to project in SQL for an analyzed selection set.
     *
     * <p>When no scalar or dependency columns are projected (for example a metadata-only query on an
     * entity without any safe scalar field), returns a single hidden constant marker so SQL builders
     * do not fall back to emitting {@code SELECT *}.
     */
    public static List<ProjectedColumn> effectiveProjectedColumns(AnalyzedSelectionSet analyzed) {
        if (analyzed == null || !analyzed.projectedColumns().isEmpty()) {
            return analyzed == null ? List.of() : analyzed.projectedColumns();
        }
        return List.of(EMPTY_PROJECTION_MARKER);
    }

    /**
     * Returns hidden field/marker names that should be stripped from a normalized row map
     * before returning from top-level model or view fetchers.
     */
    public static Set<String> hiddenFieldsToStrip(AnalyzedSelectionSet analyzed) {
        if (analyzed == null) {
            return Set.of();
        }
        if (!analyzed.requestedRelations().isEmpty()) {
            return analyzed.projectedColumns().isEmpty() ? Set.of(EMPTY_PROJECTION_ALIAS) : Set.of();
        }
        if (analyzed.hiddenDependencyFields().isEmpty()) {
            return analyzed.projectedColumns().isEmpty() ? Set.of(EMPTY_PROJECTION_ALIAS) : Set.of();
        }
        Set<String> hidden = new LinkedHashSet<>(analyzed.hiddenDependencyFields());
        hidden.add(EMPTY_PROJECTION_ALIAS);
        return Collections.unmodifiableSet(hidden);
    }

    /**
     * Ensures a built {@link SelectQuery} never has an empty column list, substituting
     * {@link #EMPTY_PROJECTION_MARKER} so SQL dialects do not emit {@code SELECT *}.
     */
    public static SelectQuery withEmptyProjectionMarker(SelectQuery query) {
        if (query == null || !query.columns().isEmpty()) {
            return query;
        }
        return new SelectQuery(
                query.source(),
                query.tableAlias(),
                List.of(EMPTY_PROJECTION_MARKER),
                query.joins(),
                query.where(),
                query.groupBy(),
                query.having(),
                query.orderBy(),
                query.limit(),
                query.offset()
        );
    }

    private static void populateSafeFallbackFields(
            EntityMetadata entity,
            FieldAuthorizer authorizer,
            Set<String> requestedScalarFields,
            List<ProjectedColumn> projectedColumns
    ) {
        FieldAuthorizer auth = authorizer != null ? authorizer : FieldAuthorizer.DENY_ALL;
        for (FieldMetadata field : entity.fields()) {
            if (field.isRelation() || field.isPrivate()) {
                continue;
            }
            if (field.hasAuthRoles() && !auth.isAuthorized(field.authRoles())) {
                continue;
            }
            if (requestedScalarFields.add(field.name())) {
                String colAlias = !field.name().equals(field.dbColumnName()) ? field.name() : null;
                projectedColumns.add(ProjectedColumn.of(field.dbColumnName(), colAlias));
            }
        }
    }

    private static void addMinimalProjection(
            EntityMetadata entity,
            Set<String> hiddenDependencyFields,
            List<ProjectedColumn> projectedColumns
    ) {
        selectMinimalField(entity).ifPresent(field -> {
            String dbCol = field.dbColumnName();
            String colAlias = !field.name().equals(dbCol) ? field.name() : null;
            projectedColumns.add(ProjectedColumn.hidden(dbCol, colAlias));
            hiddenDependencyFields.add(field.name());
            if (!field.name().equalsIgnoreCase(dbCol)) {
                hiddenDependencyFields.add(dbCol);
            }
        });
    }
}
