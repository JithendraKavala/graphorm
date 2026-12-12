package com.graphorm.graphql.security;

import com.graphorm.core.exception.AccessDeniedException;
import com.graphorm.core.metadata.EntityMetadata;
import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.RelationMetadata;
import com.graphorm.graphql.planner.AnalyzedSelectionSet;
import com.graphorm.graphql.planner.FieldTreeNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.List;

/**
 * Security interceptor inspecting requested fields and relationships during query planning
 * to enforce {@code @private} exposure restrictions and field/model-level authorization
 * declared via {@code @auth(roles: [...])} (TASK-15.2).
 */
public final class SecurityPlannerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(SecurityPlannerInterceptor.class);

    private SecurityPlannerInterceptor() {}

    /**
     * Verifies that the current caller holds sufficient privileges to access all requested fields
     * on the target entity.
     *
     * @param entity          the target model or view model metadata
     * @param requestedFields the field names requested by the client
     * @param authorizer      the active field authorizer
     * @throws AccessDeniedException if a private or unauthorized field is requested
     */
    public static void verifyFieldAccess(
            EntityMetadata entity,
            Collection<String> requestedFields,
            FieldAuthorizer authorizer
    ) {
        if (entity == null || requestedFields == null || requestedFields.isEmpty()) {
            return;
        }

        FieldAuthorizer auth = authorizer != null ? authorizer : FieldAuthorizer.DENY_ALL;

        for (String fieldName : requestedFields) {
            FieldMetadata field = resolveField(entity, fieldName);
            if (field != null) {
                verifySingleFieldAccess(entity, field, auth);
            }
        }
    }

    /**
     * Verifies access to a relationship field on {@code sourceModel} (enforcing {@code @private}
     * and {@code @auth} on the relation field itself) as well as model-level {@code @auth}
     * on {@code targetEntity}.
     *
     * @param sourceModel  the source model declaring the relation
     * @param relation     the relation metadata
     * @param targetEntity the resolved target entity metadata (may be null)
     * @param authorizer   the active field authorizer
     * @throws AccessDeniedException if the relation is private or unauthorized
     */
    public static void verifyRelationAccess(
            ModelMetadata sourceModel,
            RelationMetadata relation,
            EntityMetadata targetEntity,
            FieldAuthorizer authorizer
    ) {
        if (sourceModel == null || relation == null) {
            return;
        }

        FieldAuthorizer auth = authorizer != null ? authorizer : FieldAuthorizer.DENY_ALL;
        FieldMetadata relField = resolveField(sourceModel, relation.relationName());
        if (relField != null) {
            verifySingleFieldAccess(sourceModel, relField, auth);
        }

        if (targetEntity != null && targetEntity.hasAuthRoles()) {
            if (!auth.isAuthorized(targetEntity.authRoles())) {
                log.warn("Access denied to relation target entity '{}' via '{}.{}'. Required roles: {}, user roles: {}",
                        targetEntity.name(), sourceModel.name(), relation.relationName(),
                        targetEntity.authRoles(), auth.getCurrentRoles());
                throw new AccessDeniedException(
                        "ACCESS_DENIED",
                        "Access denied to model '" + targetEntity.name() + "' via relation '"
                                + sourceModel.name() + "." + relation.relationName()
                                + "'. Required roles: " + targetEntity.authRoles()
                );
            }
        }
    }

    /**
     * Verifies access across the entire analyzed GraphQL selection set, including scalar fields,
     * relationship fields, target entities, and nested child selections recursively.
     *
     * @param entity     the root entity metadata for this selection
     * @param analyzed   the analyzed selection set
     * @param registry   the model registry for resolving nested relation targets
     * @param authorizer the active field authorizer
     * @throws AccessDeniedException if any selected scalar, relation, or nested field is private or unauthorized
     */
    public static void verifySelectionAccess(
            EntityMetadata entity,
            AnalyzedSelectionSet analyzed,
            ModelRegistry registry,
            FieldAuthorizer authorizer
    ) {
        if (entity == null || analyzed == null) {
            return;
        }

        FieldAuthorizer auth = authorizer != null ? authorizer : FieldAuthorizer.DENY_ALL;
        verifyFieldAccess(entity, analyzed.requestedScalarFields(), auth);
        if (!analyzed.requestedRelations().isEmpty()) {
            verifyRelationNodesAccess(entity, analyzed.requestedRelations().values(), registry, auth);
        }
    }

    private static void verifyRelationNodesAccess(
            EntityMetadata entity,
            Collection<FieldTreeNode> relationNodes,
            ModelRegistry registry,
            FieldAuthorizer auth
    ) {
        if (entity == null || relationNodes == null || relationNodes.isEmpty()) {
            return;
        }

        for (FieldTreeNode relNode : relationNodes) {
            String relFieldName = relNode.name();
            FieldMetadata relField = resolveField(entity, relFieldName);
            if (relField != null) {
                verifySingleFieldAccess(entity, relField, auth);
            }

            if (entity instanceof ModelMetadata model) {
                RelationMetadata relation = model.relations().stream()
                        .filter(r -> r.relationName().equalsIgnoreCase(relFieldName))
                        .findFirst()
                        .orElse(null);
                if (relation != null) {
                    EntityMetadata targetEntity = registry != null
                            ? registry.findEntity(relation.targetModel()).orElse(null)
                            : null;
                    verifyRelationAccess(model, relation, targetEntity, auth);

                    if (targetEntity != null && relNode.hasChildren()) {
                        verifyChildTreeAccess(targetEntity, relNode.children().values(), registry, auth);
                    }
                }
            }
        }
    }

    private static void verifyChildTreeAccess(
            EntityMetadata entity,
            Collection<FieldTreeNode> childNodes,
            ModelRegistry registry,
            FieldAuthorizer auth
    ) {
        if (entity == null || childNodes == null || childNodes.isEmpty()) {
            return;
        }

        for (FieldTreeNode node : childNodes) {
            String fieldName = node.name();
            FieldMetadata field = resolveField(entity, fieldName);
            boolean isRel = (field != null && field.isRelation())
                    || (entity instanceof ModelMetadata mm && mm.relations().stream()
                    .anyMatch(r -> r.relationName().equalsIgnoreCase(fieldName)));

            if (isRel) {
                verifyRelationNodesAccess(entity, List.of(node), registry, auth);
            } else if (field != null) {
                verifySingleFieldAccess(entity, field, auth);
            }
        }
    }

    private static void verifySingleFieldAccess(EntityMetadata entity, FieldMetadata field, FieldAuthorizer auth) {
        if (field.isPrivate()) {
            String kind = field.isRelation() ? "relation" : "field";
            log.warn("Access denied to @private {} '{}.{}'", kind, entity.name(), field.name());
            throw new AccessDeniedException(
                    "ACCESS_DENIED",
                    "Access denied to private " + kind + " '" + field.name() + "' on '" + entity.name() + "'"
            );
        }
        if (field.hasAuthRoles()) {
            List<String> required = field.authRoles();
            if (!auth.isAuthorized(required)) {
                log.warn("Access denied to field '{}.{}'. Required roles: {}, user roles: {}",
                        entity.name(), field.name(), required, auth.getCurrentRoles());
                throw new AccessDeniedException(
                        "ACCESS_DENIED",
                        "Access denied to field '" + field.name() + "' on '" + entity.name()
                                + "'. Required roles: " + required
                );
            }
        }
    }

    /**
     * Resolves a field or relation field on the entity by exact name, case-insensitive name,
     * database column name, or declared relation name.
     */
    public static FieldMetadata resolveField(EntityMetadata entity, String fieldName) {
        if (entity == null || fieldName == null || fieldName.isBlank()) {
            return null;
        }
        FieldMetadata exact = entity.findField(fieldName).orElse(null);
        if (exact != null) {
            return exact;
        }
        for (FieldMetadata f : entity.fields()) {
            if (f.name().equalsIgnoreCase(fieldName)) {
                return f;
            }
            if (f.dbColumnName() != null && f.dbColumnName().equalsIgnoreCase(fieldName)) {
                return f;
            }
            if (f.isRelation() && f.relationName() != null && f.relationName().equalsIgnoreCase(fieldName)) {
                return f;
            }
        }
        return null;
    }
}
