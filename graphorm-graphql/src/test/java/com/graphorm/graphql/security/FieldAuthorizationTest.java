package com.graphorm.graphql.security;

import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.RelationMetadata;
import com.graphorm.core.metadata.RelationType;
import com.graphorm.core.metadata.ViewModelMetadata;
import com.graphorm.core.query.ProjectedColumn;
import com.graphorm.core.query.SelectQuery;
import com.graphorm.core.tenant.TenantContext;
import com.graphorm.graphql.binding.ArgumentBinder;
import com.graphorm.graphql.engine.GraphOrmGraphQlEngine;
import com.graphorm.graphql.fetcher.ModelCreateDataFetcher;
import com.graphorm.graphql.fetcher.ModelRelationDataFetcher;
import com.graphorm.graphql.fetcher.ModelUpdateDataFetcher;
import com.graphorm.graphql.fetcher.ViewListDataFetcher;
import com.graphorm.jdbc.relation.BatchRelationLoader;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.schema.DataFetchingEnvironment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("TASK-15.2: Field-Level Authorization Tests (@auth)")
class FieldAuthorizationTest {

    private final String sdl = """
            directive @auth(roles: [String!]!) on FIELD_DEFINITION

            type Student {
              id: ID!
              name: String!
              ssn: String @auth(roles: ["ADMIN"])
            }

            type Query {
              students: [Student!]!
            }
            """;

    private final ModelMetadata studentModel = ModelMetadata.builder("Student")
            .tableName("students")
            .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
            .addField(FieldMetadata.builder("name", String.class).build())
            .addField(FieldMetadata.builder("ssn", String.class).nullable(true).authRoles(List.of("ADMIN")).build())
            .addPrimaryKeyField("id")
            .build();

    private final ModelRegistry registry = ModelRegistry.builder()
            .addModel(studentModel)
            .build();

    private final DataSource dummyDataSource = (DataSource) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[]{DataSource.class},
            (proxy, method, args) -> {
                if ("getConnection".equals(method.getName())) {
                    return Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[]{Connection.class},
                            (cProxy, cMethod, cArgs) -> null
                    );
                }
                return null;
            }
    );

    private final JdbcExecutor executor = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
        @Override
        public List<Map<String, Object>> queryForList(SelectQuery query) {
            return List.of(Map.of("id", 1L, "name", "John Doe", "ssn", "000-11-2222"));
        }
    };

    @Test
    @DisplayName("Allows access to unannotated fields for all users")
    void testUnannotatedFieldAccessAllowed() {
        GraphOrmGraphQlEngine engine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .schema(sdl)
                .fieldAuthorizer(FieldAuthorizer.DENY_ALL)
                .build();

        ExecutionResult result = engine.execute("query { students { id name } }");
        assertThat(result.getErrors()).isEmpty();
    }

    @Test
    @DisplayName("Blocks access to protected @auth field when authorizer denies role")
    void testProtectedFieldDenied() {
        // Authorizer lacking ADMIN role
        FieldAuthorizer regularUserAuth = roles -> false;
        GraphOrmGraphQlEngine engine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .schema(sdl)
                .fieldAuthorizer(regularUserAuth)
                .build();

        ExecutionResult result = engine.execute("query { students { id name ssn } }");
        assertThat(result.getErrors()).isNotEmpty();
        assertThat(result.getErrors().get(0).getMessage()).contains("Access denied");
        assertThat(result.getErrors().get(0).getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");
    }

    @Test
    @DisplayName("Permits access to protected @auth field when authorizer grants role")
    void testProtectedFieldPermitted() {
        // 1. Privileged admin user execution
        FieldAuthorizer adminAuth = roles -> roles.contains("ADMIN");
        GraphOrmGraphQlEngine adminEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .schema(sdl)
                .fieldAuthorizer(adminAuth)
                .build();

        ExecutionResult allowedResult = adminEngine.execute("query { students { id name ssn } }");
        assertThat(allowedResult.getErrors()).isEmpty();
        Object data = allowedResult.getData();
        assertThat(data).isNotNull();
    }

    @Test
    @DisplayName("Default GraphOrmGraphQlEngine denies @auth fields when no authorizer configured and respects FieldAuthorizerContext")
    void testDefaultAuthorizerDeniesAndRespectsContext() {
        GraphOrmGraphQlEngine defaultEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .schema(sdl)
                .build();

        ExecutionResult denied = defaultEngine.execute("query { students { id name ssn } }");
        assertThat(denied.getErrors()).isNotEmpty();
        assertThat(denied.getErrors().get(0).getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // Respects per-request GraphQLContext FieldAuthorizer
        FieldAuthorizer adminAuth = roles -> roles.contains("ADMIN");
        ExecutionInput adminInput = ExecutionInput.newExecutionInput("query { students { id name ssn } }")
                .graphQLContext(ctx -> ctx.put(FieldAuthorizer.class, adminAuth))
                .build();
        ExecutionResult allowedViaContext = defaultEngine.execute(adminInput);
        assertThat(allowedViaContext.getErrors()).isEmpty();

        // Respects ThreadLocal FieldAuthorizerContext
        FieldAuthorizerContext.set(adminAuth);
        try {
            ExecutionResult allowedViaThreadLocal = defaultEngine.execute("query { students { id name ssn } }");
            assertThat(allowedViaThreadLocal.getErrors()).isEmpty();
        } finally {
            FieldAuthorizerContext.clear();
        }
    }

    @Test
    @DisplayName("Enforces @auth on where and orderBy arguments and @private fields")
    void testAuthAndPrivateOnWhereOrderByAndNestedRelation() {
        ModelMetadata dept = ModelMetadata.builder("Department")
                .tableName("departments")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addRelation(RelationMetadata.builder("students")
                        .relationType(RelationType.ONE_TO_MANY)
                        .sourceModel("Department")
                        .targetModel("Student")
                        .foreignKeyField("departmentId")
                        .referenceField("id")
                        .build())
                .build();

        ModelMetadata studentWithPrivate = ModelMetadata.builder("Student")
                .tableName("students")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("departmentId", Long.class).dbColumnName("department_id").build())
                .addField(FieldMetadata.builder("ssn", String.class).nullable(true).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("secretNote", String.class).nullable(true).isPrivate(true).build())
                .build();

        ModelRegistry relRegistry = ModelRegistry.builder()
                .addModel(dept)
                .addModel(studentWithPrivate)
                .build();

        String relSdl = """
                directive @auth(roles: [String!]!) on FIELD_DEFINITION
                type Department {
                    id: ID!
                    name: String!
                    students: [Student!]!
                }
                type Student {
                    id: ID!
                    name: String!
                    ssn: String @auth(roles: ["ADMIN"])
                    secretNote: String
                }
                type Query {
                    departments: [Department!]!
                    students: [Student!]!
                }
                """;

        JdbcExecutor stubExec = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                return List.of(Map.of("id", 1L, "name", "CS", "department_id", 1L));
            }
        };

        GraphOrmGraphQlEngine engine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(relRegistry)
                .executor(stubExec)
                .schema(relSdl)
                .fieldAuthorizer(roles -> false)
                .build();

        // Nested BatchRelationDataLoader selection must deny ssn
        ExecutionResult nestedDenied = engine.execute("query { departments { id students { name ssn } } }");
        assertThat(nestedDenied.getErrors()).isNotEmpty();
        assertThat(nestedDenied.getErrors().get(0).getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // @private field must be rejected even if exposed in custom SDL
        ExecutionResult privateDenied = engine.execute("query { students { id secretNote } }");
        assertThat(privateDenied.getErrors()).isNotEmpty();
        assertThat(privateDenied.getErrors().get(0).getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // ArgumentBinder must enforce @auth on where/orderBy and clamp negative offset
        ArgumentBinder binder = new ArgumentBinder();
        DataFetchingEnvironment mockEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getArgument" -> switch ((String) args[0]) {
                        case "where" -> Map.of("AND", List.of(Map.of("ssn", Map.of("eq", "123"))));
                        case "orderBy" -> Map.of("ssn", "ASC");
                        case "offset" -> -25;
                        default -> null;
                    };
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> false)
                            .build();
                    default -> null;
                }
        );

        assertThatThrownBy(() -> binder.bindWhere(mockEnv, studentWithPrivate))
                .isInstanceOf(com.graphorm.core.exception.AccessDeniedException.class);
        assertThatThrownBy(() -> binder.bindOrderBy(mockEnv, studentWithPrivate))
                .isInstanceOf(com.graphorm.core.exception.AccessDeniedException.class);
        assertThat(binder.bindOffset(mockEnv)).isEqualTo(0);
    }

    @Test
    @DisplayName("ViewListDataFetcher enforces maxPageSize limit cap")
    void testViewListDataFetcherEnforcesMaxPageSize() {
        ViewModelMetadata view = ViewModelMetadata.builder("StudentSummary")
                .viewName("vw_student_summary")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .build();
        ModelRegistry vmReg = ModelRegistry.builder().addViewModel(view).build();

        AtomicReference<SelectQuery> captured = new AtomicReference<>();
        JdbcExecutor capturingExecutor = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                captured.set(query);
                return List.of();
            }
        };

        ViewListDataFetcher fetcher = new ViewListDataFetcher(view, vmReg, capturingExecutor, new ArgumentBinder(), new PostgreSqlDialect(), 50);
        DataFetchingEnvironment envWithHugeLimit = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getArgument" -> "limit".equals(args[0]) ? 10000 : null;
                    default -> null;
                }
        );

        fetcher.get(envWithHugeLimit);
        assertThat(captured.get().limit()).isEqualTo(50);
    }

    @Test
    @DisplayName("P1: Enforces @private on to-one, to-many, nested, and @private+@auth relationships at runtime while preserving public relationships")
    void testPrivateRelationshipsEnforcedAtRuntime() throws Exception {
        ModelMetadata profile = ModelMetadata.builder("Profile")
                .tableName("profiles")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("bio", String.class).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata audit = ModelMetadata.builder("AuditLog")
                .tableName("audit_logs")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("userId", Long.class).dbColumnName("user_id").build())
                .addField(FieldMetadata.builder("entry", String.class).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata dept = ModelMetadata.builder("Department")
                .tableName("departments")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("users", Object.class).typeName("User")
                        .relation("users").build())
                .addRelation(RelationMetadata.builder("users")
                        .relationType(RelationType.ONE_TO_MANY)
                        .sourceModel("Department")
                        .targetModel("User")
                        .foreignKeyField("departmentId")
                        .referenceField("id")
                        .build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata user = ModelMetadata.builder("User")
                .tableName("users")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("departmentId", Long.class).dbColumnName("department_id").build())
                .addField(FieldMetadata.builder("profileId", Long.class).dbColumnName("profile_id").isPrivate(true).build())
                .addField(FieldMetadata.builder("department", Object.class).typeName("Department")
                        .relation("department").build())
                .addField(FieldMetadata.builder("secretProfile", Object.class).typeName("Profile")
                        .relation("secretProfile").isPrivate(true).build())
                .addField(FieldMetadata.builder("secretAudits", Object.class).typeName("AuditLog")
                        .relation("secretAudits").isPrivate(true).build())
                .addField(FieldMetadata.builder("privateAdminAudits", Object.class).typeName("AuditLog")
                        .relation("privateAdminAudits").isPrivate(true).authRoles(List.of("ADMIN")).build())
                .addRelation(RelationMetadata.builder("department")
                        .relationType(RelationType.MANY_TO_ONE).sourceModel("User").targetModel("Department")
                        .foreignKeyField("departmentId").referenceField("id").build())
                .addRelation(RelationMetadata.builder("secretProfile")
                        .relationType(RelationType.ONE_TO_ONE).sourceModel("User").targetModel("Profile")
                        .foreignKeyField("profileId").referenceField("id").build())
                .addRelation(RelationMetadata.builder("secretAudits")
                        .relationType(RelationType.ONE_TO_MANY).sourceModel("User").targetModel("AuditLog")
                        .foreignKeyField("userId").referenceField("id").build())
                .addRelation(RelationMetadata.builder("privateAdminAudits")
                        .relationType(RelationType.ONE_TO_MANY).sourceModel("User").targetModel("AuditLog")
                        .foreignKeyField("userId").referenceField("id").build())
                .addPrimaryKeyField("id")
                .build();

        ModelRegistry reg = ModelRegistry.builder()
                .addModel(profile)
                .addModel(audit)
                .addModel(dept)
                .addModel(user)
                .build();

        // Intentionally expose private relations in custom SDL to verify runtime enforcement
        String customSdl = """
                directive @auth(roles: [String!]!) on FIELD_DEFINITION
                type Profile { id: ID! bio: String! }
                type AuditLog { id: ID! entry: String! }
                type Department { id: ID! name: String! users: [User!]! }
                type User {
                  id: ID!
                  name: String!
                  department: Department
                  secretProfile: Profile
                  secretAudits: [AuditLog!]!
                  privateAdminAudits: [AuditLog!]! @auth(roles: ["ADMIN"])
                }
                type Query {
                  users: [User!]!
                  departments: [Department!]!
                }
                """;

        JdbcExecutor stubExec = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                if ("departments".equals(query.source().identifier())) {
                    return List.of(Map.of("id", 10L, "name", "Engineering"));
                }
                if ("users".equals(query.source().identifier())) {
                    return List.of(Map.of("id", 1L, "name", "Alice", "department_id", 10L, "profile_id", 99L));
                }
                return List.of(Map.of("id", 99L, "bio", "Secret", "entry", "Secret", "user_id", 1L));
            }
        };

        // Even an ADMIN caller must be blocked from @private relationships
        GraphOrmGraphQlEngine adminEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(reg)
                .executor(stubExec)
                .schema(customSdl)
                .fieldAuthorizer(roles -> true)
                .build();

        // 1. Private to-one relationship
        ExecutionResult toOne = adminEngine.execute("query { users { id secretProfile { id bio } } }");
        assertThat(toOne.getErrors()).isNotEmpty();
        assertThat(toOne.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 2. Private to-many relationship
        ExecutionResult toMany = adminEngine.execute("query { users { id secretAudits { id entry } } }");
        assertThat(toMany.getErrors()).isNotEmpty();
        assertThat(toMany.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 3. Relationship with both @private and @auth (denied even to ADMIN)
        ExecutionResult privateAndAuth = adminEngine.execute("query { users { id privateAdminAudits { id entry } } }");
        assertThat(privateAndAuth.getErrors()).isNotEmpty();
        assertThat(privateAndAuth.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 4. Nested private relationship traversal
        ExecutionResult nested = adminEngine.execute("query { departments { id name users { id secretProfile { bio } } } }");
        assertThat(nested.getErrors()).isNotEmpty();
        assertThat(nested.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 5. Public relationship still works cleanly
        ExecutionResult publicRel = adminEngine.execute("query { users { id name department { id name } } }");
        assertThat(publicRel.getErrors()).isEmpty();
        Map<String, Object> data = publicRel.getData();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> users = (List<Map<String, Object>>) data.get("users");
        assertThat(users).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> userDept = (Map<String, Object>) users.getFirst().get("department");
        assertThat(userDept).containsEntry("name", "Engineering");

        // 6. Direct ModelRelationDataFetcher enforcement (outside GraphQL query planner)
        BatchRelationLoader batchLoader = new BatchRelationLoader(stubExec, reg);
        ModelRelationDataFetcher directPrivateFetcher = new ModelRelationDataFetcher(
                user, user.getRelation("secretProfile"), reg, batchLoader
        );
        DataFetchingEnvironment directEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getSource" -> Map.of("id", 1L, "profile_id", 99L);
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> true)
                            .build();
                    default -> null;
                }
        );
        assertThatThrownBy(() -> directPrivateFetcher.get(directEnv))
                .isInstanceOf(com.graphorm.core.exception.AccessDeniedException.class)
                .hasMessageContaining("secretProfile");
    }

    @Test
    @DisplayName("P2: Metadata-only (__typename) queries succeed without ACCESS_DENIED and project only minimal columns across list, single, connection, relation, and view fetchers")
    void testMetadataOnlyTypenameQueriesWithPrivateAndAuthFields() {
        ModelMetadata dept = ModelMetadata.builder("Department")
                .tableName("departments")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("budget", Double.class).authRoles(List.of("FINANCE")).build())
                .addField(FieldMetadata.builder("internalCode", String.class).isPrivate(true).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata user = ModelMetadata.builder("User")
                .tableName("users")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("username", String.class).build())
                .addField(FieldMetadata.builder("ssn", String.class).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("passwordHash", String.class).dbColumnName("password_hash").isPrivate(true).build())
                .addField(FieldMetadata.builder("departmentId", Long.class).dbColumnName("department_id").build())
                .addField(FieldMetadata.builder("department", Object.class).typeName("Department")
                        .relation("department").build())
                .addRelation(RelationMetadata.builder("department")
                        .relationType(RelationType.MANY_TO_ONE).sourceModel("User").targetModel("Department")
                        .foreignKeyField("departmentId").referenceField("id").build())
                .addPrimaryKeyField("id")
                .build();

        ViewModelMetadata userView = ViewModelMetadata.builder("UserSummary")
                .viewName("vw_user_summary")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("username", String.class).build())
                .addField(FieldMetadata.builder("adminNotes", String.class).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("internalSecret", String.class).isPrivate(true).build())
                .build();

        ModelRegistry reg = ModelRegistry.builder()
                .addModel(dept)
                .addModel(user)
                .addViewModel(userView)
                .build();

        String customSdl = """
                directive @auth(roles: [String!]!) on FIELD_DEFINITION
                type Department { id: ID! name: String! budget: Float @auth(roles: ["FINANCE"]) }
                type User {
                  id: ID!
                  username: String!
                  ssn: String @auth(roles: ["ADMIN"])
                  department: Department
                }
                type UserEdge { node: User! cursor: String! }
                type PageInfo { hasNextPage: Boolean! hasPreviousPage: Boolean! startCursor: String endCursor: String }
                type UserConnection { edges: [UserEdge!]! pageInfo: PageInfo! totalCount: Int }
                type UserSummary {
                  id: ID!
                  username: String!
                  adminNotes: String @auth(roles: ["ADMIN"])
                }
                type UserSummaryEdge { node: UserSummary! cursor: String! }
                type UserSummaryConnection { edges: [UserSummaryEdge!]! pageInfo: PageInfo! totalCount: Int }
                type Query {
                  users: [User!]!
                  user(id: ID!): User
                  usersConnection(first: Int): UserConnection!
                  userSummaries: [UserSummary!]!
                  userSummary(id: ID!): UserSummary
                  userSummariesConnection(first: Int): UserSummaryConnection!
                }
                """;

        List<SelectQuery> executedQueries = Collections.synchronizedList(new ArrayList<>());
        JdbcExecutor trackingExec = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                executedQueries.add(query);
                if ("departments".equals(query.source().identifier())) {
                    return List.of(Map.of("id", 5L));
                }
                return List.of(Map.of("id", 1L, "department_id", 5L));
            }

            @Override
            public Optional<Map<String, Object>> queryForObject(SelectQuery query) {
                executedQueries.add(query);
                return Optional.of(Map.of("id", 1L));
            }
        };

        GraphOrmGraphQlEngine unprivEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(reg)
                .executor(trackingExec)
                .schema(customSdl)
                .fieldAuthorizer(roles -> false)
                .build();

        // 1. ModelListDataFetcher: { users { __typename } }
        executedQueries.clear();
        ExecutionResult listRes = unprivEngine.execute("query { users { __typename } }");
        assertThat(listRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 2. ModelSingleDataFetcher: { user(id: 1) { __typename } }
        executedQueries.clear();
        ExecutionResult singleRes = unprivEngine.execute("query { user(id: 1) { __typename } }");
        assertThat(singleRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 3. ModelConnectionDataFetcher: { usersConnection { __typename edges { node { __typename } } } }
        executedQueries.clear();
        ExecutionResult connRes = unprivEngine.execute("query { usersConnection { __typename edges { node { __typename } } } }");
        assertThat(connRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 4. ModelRelationDataFetcher + BatchRelationDataLoader: { users { id department { __typename } } }
        executedQueries.clear();
        ExecutionResult relRes = unprivEngine.execute("query { users { id department { __typename } } }");
        assertThat(relRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(2);
        SelectQuery deptQuery = executedQueries.get(1);
        assertThat(deptQuery.columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 5. ViewListDataFetcher: { userSummaries { __typename } }
        executedQueries.clear();
        ExecutionResult viewListRes = unprivEngine.execute("query { userSummaries { __typename } }");
        assertThat(viewListRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 6. ViewSingleDataFetcher: { userSummary(id: 1) { __typename } }
        executedQueries.clear();
        ExecutionResult viewSingleRes = unprivEngine.execute("query { userSummary(id: 1) { __typename } }");
        assertThat(viewSingleRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 7. ViewConnectionDataFetcher: { userSummariesConnection { __typename edges { node { __typename } } } }
        executedQueries.clear();
        ExecutionResult viewConnRes = unprivEngine.execute("query { userSummariesConnection { __typename edges { node { __typename } } } }");
        assertThat(viewConnRes.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");

        // 8. Normal queries continue enforcing @auth and @private
        ExecutionResult deniedSsn = unprivEngine.execute("query { users { id ssn } }");
        assertThat(deniedSsn.getErrors()).isNotEmpty();
        assertThat(deniedSsn.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        ExecutionResult deniedViewAuth = unprivEngine.execute("query { userSummaries { id adminNotes } }");
        assertThat(deniedViewAuth.getErrors()).isNotEmpty();
        assertThat(deniedViewAuth.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 9. Security audit: ArgumentBinder blocks @private via dbColumnName & mutations reject @private input
        ArgumentBinder binder = new ArgumentBinder();
        DataFetchingEnvironment dbColEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getArgument" -> "where".equals(args[0]) ? Map.of("password_hash", Map.of("eq", "x")) : null;
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> true)
                            .build();
                    default -> null;
                }
        );
        assertThatThrownBy(() -> binder.bindWhere(dbColEnv, user))
                .isInstanceOf(com.graphorm.core.exception.AccessDeniedException.class);

        ModelCreateDataFetcher createFetcher = new ModelCreateDataFetcher(user, trackingExec);
        DataFetchingEnvironment createEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getArgument" -> "input".equals(args[0]) ? Map.of("username", "bob", "passwordHash", "tampered") : null;
                    case "containsArgument" -> "input".equals(args[0]);
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> true)
                            .build();
                    default -> null;
                }
        );
        assertThatThrownBy(() -> createFetcher.get(createEnv))
                .isInstanceOf(com.graphorm.core.exception.AccessDeniedException.class);
    }

    @Test
    @DisplayName("Metadata-only and unavailable projections remain safe when models/views have no safe scalar fields")
    void shouldHandleModelsAndViewsWithoutSafeScalarsOnMetadataOnlyAndRelationQueries() throws Exception {
        ModelMetadata privateOnly = ModelMetadata.builder("PrivateSecret")
                .tableName("private_secrets")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("secretValue", String.class).dbColumnName("secret_value").isPrivate(true).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata protectedPk = ModelMetadata.builder("ProtectedAccount")
                .tableName("protected_accounts")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("ownerId", Long.class).dbColumnName("owner_id").authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("secretKey", String.class).dbColumnName("secret_key").isPrivate(true).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata holder = ModelMetadata.builder("Holder")
                .tableName("holders")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("accountId", Long.class).dbColumnName("account_id").build())
                .addField(FieldMetadata.builder("account", Object.class).typeName("ProtectedAccount").relation("account").build())
                .addField(FieldMetadata.builder("accounts", Object.class).typeName("ProtectedAccount").relation("accounts").build())
                .addPrimaryKeyField("id")
                .addRelation(RelationMetadata.builder("account")
                        .relationType(RelationType.MANY_TO_ONE)
                        .sourceModel("Holder")
                        .targetModel("ProtectedAccount")
                        .foreignKeyField("accountId")
                        .referenceField("id")
                        .build())
                .addRelation(RelationMetadata.builder("accounts")
                        .relationType(RelationType.ONE_TO_MANY)
                        .sourceModel("Holder")
                        .targetModel("ProtectedAccount")
                        .foreignKeyField("id")
                        .referenceField("ownerId")
                        .build())
                .build();

        ViewModelMetadata restrictedView = ViewModelMetadata.builder("RestrictedView")
                .viewName("restricted_view")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("internalFlag", String.class).dbColumnName("internal_flag").isPrivate(true).build())
                .build();

        ModelRegistry secRegistry = ModelRegistry.builder()
                .addModel(privateOnly)
                .addModel(protectedPk)
                .addModel(holder)
                .addViewModel(restrictedView)
                .build();

        String fullSdl = """
                directive @auth(roles: [String!]!) on FIELD_DEFINITION

                type PrivateSecret {
                  _available: Boolean
                }

                type ProtectedAccount {
                  id: ID! @auth(roles: ["ADMIN"])
                  ownerId: Int @auth(roles: ["ADMIN"])
                }

                type PrivateSecretEdge { cursor: String! node: PrivateSecret! }
                type PrivateSecretConnection { edges: [PrivateSecretEdge!]! pageInfo: PageInfo! totalCount: Int! }
                type ProtectedAccountEdge { cursor: String! node: ProtectedAccount! }
                type ProtectedAccountConnection { edges: [ProtectedAccountEdge!]! pageInfo: PageInfo! totalCount: Int! }

                type RestrictedView {
                  id: ID! @auth(roles: ["ADMIN"])
                }
                type RestrictedViewEdge { cursor: String! node: RestrictedView! }
                type RestrictedViewConnection { edges: [RestrictedViewEdge!]! pageInfo: PageInfo! totalCount: Int! }

                type PageInfo { hasNextPage: Boolean! hasPreviousPage: Boolean! startCursor: String endCursor: String }

                type Holder {
                  id: ID!
                  account: ProtectedAccount
                  accounts: [ProtectedAccount!]!
                }

                type Query {
                  privateSecrets: [PrivateSecret!]!
                  privateSecret(id: ID!): PrivateSecret
                  privateSecretsConnection(first: Int, after: String): PrivateSecretConnection!
                  protectedAccounts: [ProtectedAccount!]!
                  protectedAccountsConnection(first: Int, after: String): ProtectedAccountConnection!
                  restrictedViews: [RestrictedView!]!
                  restrictedView(id: ID!): RestrictedView
                  restrictedViewsConnection(first: Int, after: String): RestrictedViewConnection!
                  holders: [Holder!]!
                }
                """;

        List<SelectQuery> executedQueries = Collections.synchronizedList(new ArrayList<>());
        PostgreSqlDialect dialect = new PostgreSqlDialect();
        JdbcExecutor trackingExec = new JdbcExecutor(dummyDataSource, dialect) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                executedQueries.add(query);
                String table = query.source().identifier();
                if ("holders".equals(table)) {
                    return List.of(Map.of("id", 1L, "accountId", 10L));
                }
                if ("protected_accounts".equals(table)) {
                    return List.of(Map.of("id", 10L, "ownerId", 1L));
                }
                return List.of(Map.of("_graphorm_empty", 1));
            }

            @Override
            public Optional<Map<String, Object>> queryForObject(SelectQuery query) {
                executedQueries.add(query);
                return Optional.of(Map.of("_graphorm_empty", 1));
            }
        };

        GraphOrmGraphQlEngine unprivEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(secRegistry)
                .executor(trackingExec)
                .schema(fullSdl)
                .fieldAuthorizer(roles -> false)
                .build();

        // 1. Model with only @private fields -> metadata-only __typename
        executedQueries.clear();
        ExecutionResult privList = unprivEngine.execute("query { privateSecrets { __typename } }");
        assertThat(privList.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::alias)
                .containsExactly("_graphorm_empty");
        assertThat(dialect.buildSelect(executedQueries.getFirst()).sql())
                .doesNotContain("SELECT *")
                .doesNotContain("secret_value");

        // 2. Model with role-protected PK + @private field -> list, single, and connection metadata-only __typename
        executedQueries.clear();
        ExecutionResult protList = unprivEngine.execute("query { protectedAccounts { __typename } }");
        assertThat(protList.getErrors()).isEmpty();
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::alias)
                .containsExactly("_graphorm_empty");
        assertThat(dialect.buildSelect(executedQueries.getFirst()).sql())
                .doesNotContain("SELECT *")
                .doesNotContain("secret_key");

        executedQueries.clear();
        ExecutionResult privSingle = unprivEngine.execute("query { privateSecret(id: 1) { __typename } }");
        assertThat(privSingle.getErrors()).isEmpty();
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::alias)
                .containsExactly("_graphorm_empty");

        executedQueries.clear();
        ExecutionResult protConn = unprivEngine.execute("query { protectedAccountsConnection { __typename edges { cursor node { __typename } } } }");
        assertThat(protConn.getErrors()).isNotEmpty();
        assertThat(protConn.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "CURSOR_PAGINATION_UNSUPPORTED");
        assertThat(executedQueries).isEmpty();

        // 3. View with no safe scalar fields -> list and single metadata-only __typename succeed; connection rejected cleanly
        executedQueries.clear();
        ExecutionResult viewList = unprivEngine.execute("query { restrictedViews { __typename } }");
        assertThat(viewList.getErrors()).isEmpty();
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::alias)
                .containsExactly("_graphorm_empty");
        assertThat(dialect.buildSelect(executedQueries.getFirst()).sql()).doesNotContain("SELECT *");

        executedQueries.clear();
        ExecutionResult viewSingle = unprivEngine.execute("query { restrictedView(id: 1) { __typename } }");
        assertThat(viewSingle.getErrors()).isEmpty();
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::alias)
                .containsExactly("_graphorm_empty");

        executedQueries.clear();
        ExecutionResult viewConn = unprivEngine.execute("query { restrictedViewsConnection { __typename edges { node { __typename } } } }");
        assertThat(viewConn.getErrors()).isNotEmpty();
        assertThat(viewConn.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "CURSOR_PAGINATION_UNSUPPORTED");
        assertThat(executedQueries).isEmpty();

        // 4. DataLoader relationship loading onto target model with role-protected PK & @private field
        executedQueries.clear();
        ExecutionResult relDataLoader = unprivEngine.execute("query { holders { id account { __typename } accounts { __typename } } }");
        assertThat(relDataLoader.getErrors()).isEmpty();
        assertThat(executedQueries).hasSize(3);
        List<List<String>> relCols = executedQueries.subList(1, 3).stream()
                .map(q -> q.columns().stream().map(ProjectedColumn::expression).toList())
                .toList();
        assertThat(relCols).containsExactlyInAnyOrder(List.of("id"), List.of("owner_id"));

        // 5. Synchronous ModelRelationDataFetcher fallback (no DataLoader in env)
        BatchRelationLoader batchLoader = new BatchRelationLoader(trackingExec, secRegistry);
        ModelRelationDataFetcher toOneSync = new ModelRelationDataFetcher(
                holder, holder.getRelation("account"), secRegistry, batchLoader);
        ModelRelationDataFetcher toManySync = new ModelRelationDataFetcher(
                holder, holder.getRelation("accounts"), secRegistry, batchLoader);

        graphql.schema.SelectedField typenameField = (graphql.schema.SelectedField) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{graphql.schema.SelectedField.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getName", "getQualifiedName", "getFullyQualifiedName", "getResultKey" -> "__typename";
                    case "getArguments" -> Map.of();
                    default -> null;
                }
        );
        graphql.schema.DataFetchingFieldSelectionSet metadataSs = (graphql.schema.DataFetchingFieldSelectionSet) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{graphql.schema.DataFetchingFieldSelectionSet.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getImmediateFields", "getFields" -> List.of(typenameField);
                    default -> null;
                }
        );

        // Synchronous metadata-only __typename
        executedQueries.clear();
        DataFetchingEnvironment syncMetaEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getSource" -> Map.of("id", 1L, "accountId", 10L);
                    case "getSelectionSet" -> metadataSs;
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> false)
                            .build();
                    default -> null;
                }
        );
        Object syncToOneVal = ((java.util.concurrent.CompletableFuture<?>) toOneSync.get(syncMetaEnv)).get();
        Object syncToManyVal = ((java.util.concurrent.CompletableFuture<?>) toManySync.get(syncMetaEnv)).get();
        assertThat(executedQueries).hasSize(2);
        assertThat(executedQueries.get(0).columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");
        assertThat(executedQueries.get(1).columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("owner_id");
        assertThat((Map<?, ?>) syncToOneVal).isNotNull().isEmpty();
        assertThat((List<?>) syncToManyVal).hasSize(1);
        assertThat((Map<?, ?>) ((List<?>) syncToManyVal).getFirst()).isEmpty();

        // Synchronous unavailable selectionSet (env.getSelectionSet() == null)
        executedQueries.clear();
        DataFetchingEnvironment syncNullSsEnv = (DataFetchingEnvironment) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataFetchingEnvironment.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getSource" -> Map.of("id", 1L, "accountId", 10L);
                    case "getSelectionSet" -> null;
                    case "getGraphQlContext" -> graphql.GraphQLContext.newContext()
                            .of(FieldAuthorizer.class, (FieldAuthorizer) roles -> false)
                            .build();
                    default -> null;
                }
        );
        Object syncNullToOne = ((java.util.concurrent.CompletableFuture<?>) toOneSync.get(syncNullSsEnv)).get();
        assertThat(executedQueries).hasSize(1);
        assertThat(executedQueries.getFirst().columns())
                .extracting(ProjectedColumn::expression)
                .containsExactly("id");
        assertThat((Map<?, ?>) syncNullToOne).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("PR #6 #1: Connection pagination uses declared unique safe key when PK is private, handles duplicates across pages, and rejects entities without a safe unique key")
    @SuppressWarnings("unchecked")
    void shouldUseDeclaredSafeUniqueTieBreakerAndRejectWhenNoneExists() {
        ModelMetadata itemWithUnique = ModelMetadata.builder("ItemWithUnique")
                .tableName("items_unique")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("itemCode", String.class).dbColumnName("item_code").unique(true).nullable(false).build())
                .addPrimaryKeyField("id")
                .build();

        ModelMetadata itemNoSafeUnique = ModelMetadata.builder("ItemNoSafeUnique")
                .tableName("items_no_unique")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addPrimaryKeyField("id")
                .build();

        ViewModelMetadata viewWithUnique = ViewModelMetadata.builder("ItemUniqueView")
                .viewName("vw_items_unique")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("itemCode", String.class).dbColumnName("item_code").unique(true).nullable(false).build())
                .build();

        ViewModelMetadata viewNoSafeUnique = ViewModelMetadata.builder("ItemNoUniqueView")
                .viewName("vw_items_no_unique")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .build();

        ModelRegistry testRegistry = ModelRegistry.builder()
                .addModel(itemWithUnique)
                .addModel(itemNoSafeUnique)
                .addViewModel(viewWithUnique)
                .addViewModel(viewNoSafeUnique)
                .build();

        String connSdl = """
                type PageInfo { hasNextPage: Boolean! hasPreviousPage: Boolean! startCursor: String endCursor: String }
                type ItemWithUnique { name: String! itemCode: String! }
                type ItemWithUniqueEdge { cursor: String! node: ItemWithUnique! }
                type ItemWithUniqueConnection { edges: [ItemWithUniqueEdge!]! pageInfo: PageInfo! totalCount: Int }
                type ItemNoSafeUnique { name: String! }
                type ItemNoSafeUniqueEdge { cursor: String! node: ItemNoSafeUnique! }
                type ItemNoSafeUniqueConnection { edges: [ItemNoSafeUniqueEdge!]! pageInfo: PageInfo! }
                type ItemUniqueView { name: String! itemCode: String! }
                type ItemUniqueViewEdge { cursor: String! node: ItemUniqueView! }
                type ItemUniqueViewConnection { edges: [ItemUniqueViewEdge!]! pageInfo: PageInfo! }
                type ItemNoUniqueView { name: String! }
                type ItemNoUniqueViewEdge { cursor: String! node: ItemNoUniqueView! }
                type ItemNoUniqueViewConnection { edges: [ItemNoUniqueViewEdge!]! pageInfo: PageInfo! }
                type Query {
                  itemWithUniquesConnection(first: Int, after: String): ItemWithUniqueConnection!
                  itemNoSafeUniquesConnection(first: Int, after: String): ItemNoSafeUniqueConnection!
                  itemUniqueViewsConnection(first: Int, after: String): ItemUniqueViewConnection!
                  itemNoUniqueViewsConnection(first: Int, after: String): ItemNoUniqueViewConnection!
                }
                """;

        // 4 rows with duplicate "name" values, distinct non-null unique item_code values
        List<Map<String, Object>> dataset = List.of(
                Map.of("name", "DupName", "itemCode", "CODE-01"),
                Map.of("name", "DupName", "itemCode", "CODE-02"),
                Map.of("name", "DupName", "itemCode", "CODE-03"),
                Map.of("name", "Other", "itemCode", "CODE-04")
        );

        PostgreSqlDialect dialect = new PostgreSqlDialect();
        List<SelectQuery> capturedQueries = Collections.synchronizedList(new ArrayList<>());
        JdbcExecutor pagedExec = new JdbcExecutor(dummyDataSource, dialect) {
            @Override
            public List<Map<String, Object>> queryForList(SelectQuery query) {
                capturedQueries.add(query);
                String afterCode = extractGtStringParam(query.where());
                List<Map<String, Object>> sorted = dataset.stream()
                        .filter(r -> afterCode == null || ((String) r.get("itemCode")).compareTo(afterCode) > 0)
                        .sorted(java.util.Comparator.comparing(r -> (String) r.get("itemCode")))
                        .toList();
                int lim = query.limit() != null ? Math.min(query.limit(), sorted.size()) : sorted.size();
                return sorted.subList(0, lim);
            }

            @Override
            public Optional<Map<String, Object>> queryForObject(SelectQuery query) {
                return Optional.of(Map.of("cnt", dataset.size()));
            }
        };

        GraphOrmGraphQlEngine engine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(testRegistry)
                .executor(pagedExec)
                .schema(connSdl)
                .fieldAuthorizer(roles -> false)
                .build();

        // Paginate 2 pages of size 2 over Model with duplicate names & private PK
        List<String> seenCodes = new ArrayList<>();
        List<String> seenNames = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 2; page++) {
            String queryStr = after == null
                    ? "query { itemWithUniquesConnection(first: 2) { totalCount edges { cursor node { name } } pageInfo { hasNextPage endCursor } } }"
                    : "query { itemWithUniquesConnection(first: 2, after: \"" + after + "\") { totalCount edges { cursor node { name } } pageInfo { hasNextPage endCursor } } }";
            ExecutionResult res = engine.execute(queryStr);
            assertThat(res.getErrors()).isEmpty();
            Map<String, Object> conn = (Map<String, Object>) ((Map<String, Object>) res.getData()).get("itemWithUniquesConnection");
            assertThat(conn.get("totalCount")).isEqualTo(4);
            List<Map<String, Object>> edges = (List<Map<String, Object>>) conn.get("edges");
            assertThat(edges).hasSize(2);
            for (Map<String, Object> edge : edges) {
                String cursor = (String) edge.get("cursor");
                List<Object> decoded = com.graphorm.core.pagination.CursorCodec.decode(cursor);
                assertThat(decoded).hasSize(1);
                seenCodes.add(String.valueOf(decoded.getFirst()));
                Map<String, Object> node = (Map<String, Object>) edge.get("node");
                assertThat(node).containsOnlyKeys("name"); // hidden itemCode is NOT exposed
                seenNames.add((String) node.get("name"));
            }
            Map<String, Object> pageInfo = (Map<String, Object>) conn.get("pageInfo");
            assertThat(pageInfo.get("hasNextPage")).isEqualTo(page == 0);
            after = (String) pageInfo.get("endCursor");
        }

        assertThat(seenCodes).containsExactly("CODE-01", "CODE-02", "CODE-03", "CODE-04");
        assertThat(seenNames).containsExactly("DupName", "DupName", "DupName", "Other");
        String sql = dialect.buildSelect(capturedQueries.getFirst()).sql();
        assertThat(sql).contains("ORDER BY \"item_code\" ASC");
        assertThat(sql).doesNotContain("\"id\"");

        // View with duplicate names & private PK + unique safe item_code
        capturedQueries.clear();
        List<String> viewSeenCodes = new ArrayList<>();
        String viewAfter = null;
        for (int page = 0; page < 2; page++) {
            String queryStr = viewAfter == null
                    ? "query { itemUniqueViewsConnection(first: 2) { edges { cursor node { name } } pageInfo { hasNextPage endCursor } } }"
                    : "query { itemUniqueViewsConnection(first: 2, after: \"" + viewAfter + "\") { edges { cursor node { name } } pageInfo { hasNextPage endCursor } } }";
            ExecutionResult res = engine.execute(queryStr);
            assertThat(res.getErrors()).isEmpty();
            Map<String, Object> conn = (Map<String, Object>) ((Map<String, Object>) res.getData()).get("itemUniqueViewsConnection");
            List<Map<String, Object>> edges = (List<Map<String, Object>>) conn.get("edges");
            assertThat(edges).hasSize(2);
            for (Map<String, Object> edge : edges) {
                List<Object> decoded = com.graphorm.core.pagination.CursorCodec.decode((String) edge.get("cursor"));
                assertThat(decoded).hasSize(1);
                viewSeenCodes.add(String.valueOf(decoded.getFirst()));
                assertThat((Map<String, Object>) edge.get("node")).containsOnlyKeys("name");
            }
            Map<String, Object> pageInfo = (Map<String, Object>) conn.get("pageInfo");
            assertThat(pageInfo.get("hasNextPage")).isEqualTo(page == 0);
            viewAfter = (String) pageInfo.get("endCursor");
        }
        assertThat(viewSeenCodes).containsExactly("CODE-01", "CODE-02", "CODE-03", "CODE-04");
        assertThat(dialect.buildSelect(capturedQueries.getFirst()).sql())
                .contains("ORDER BY \"item_code\" ASC")
                .doesNotContain("\"id\"");

        // Model & View with private PK and NO safe unique key must reject cursor pagination with 0 queries
        capturedQueries.clear();
        ExecutionResult modelNoUniqueRes = engine.execute("query { itemNoSafeUniquesConnection(first: 2) { edges { cursor node { name } } } }");
        assertThat(modelNoUniqueRes.getErrors()).isNotEmpty();
        assertThat(modelNoUniqueRes.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "CURSOR_PAGINATION_UNSUPPORTED");
        assertThat(capturedQueries).isEmpty();

        ExecutionResult viewNoUniqueRes = engine.execute("query { itemNoUniqueViewsConnection(first: 2) { edges { cursor node { name } } } }");
        assertThat(viewNoUniqueRes.getErrors()).isNotEmpty();
        assertThat(viewNoUniqueRes.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "CURSOR_PAGINATION_UNSUPPORTED");
        assertThat(capturedQueries).isEmpty();
    }

    private static String extractGtStringParam(com.graphorm.core.query.WherePredicate predicate) {
        if (predicate == null) {
            return null;
        }
        if (predicate instanceof com.graphorm.core.query.WherePredicate.BinaryPredicate bp
                && bp.operator() == com.graphorm.core.query.ComparisonOperator.GREATER_THAN
                && bp.value() != null) {
            return String.valueOf(bp.value());
        }
        if (predicate instanceof com.graphorm.core.query.WherePredicate.AndPredicate ap) {
            for (com.graphorm.core.query.WherePredicate child : ap.predicates()) {
                String found = extractGtStringParam(child);
                if (found != null) {
                    return found;
                }
            }
        }
        if (predicate instanceof com.graphorm.core.query.WherePredicate.OrPredicate op) {
            for (com.graphorm.core.query.WherePredicate child : op.predicates()) {
                String found = extractGtStringParam(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    @DisplayName("PR #6 #2: Delete subscriptions and update ID filters enforce @private and @auth protection on primary key")
    void shouldEnforcePrimaryKeyProtectionOnDeleteAndUpdateSubscriptions() throws Exception {
        ModelMetadata privatePk = ModelMetadata.builder("SecretRecord")
                .tableName("secret_records")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).isPrivate(true).build())
                .addField(FieldMetadata.builder("title", String.class).build())
                .addPrimaryKeyField("id")
                .notifyMetadata(com.graphorm.core.metadata.NotifyMetadata.of(java.util.Set.of(
                        com.graphorm.core.event.NotifyEventType.UPDATE,
                        com.graphorm.core.event.NotifyEventType.DELETE
                )))
                .build();

        ModelMetadata authPk = ModelMetadata.builder("ProtectedRecord")
                .tableName("protected_records")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("title", String.class).build())
                .addPrimaryKeyField("id")
                .notifyMetadata(com.graphorm.core.metadata.NotifyMetadata.of(java.util.Set.of(
                        com.graphorm.core.event.NotifyEventType.UPDATE,
                        com.graphorm.core.event.NotifyEventType.DELETE
                )))
                .build();

        ModelRegistry subRegistry = ModelRegistry.builder()
                .addModel(privatePk)
                .addModel(authPk)
                .build();

        String subSdl = """
                type Query { _empty: Boolean }
                type SecretRecord { title: String! }
                type ProtectedRecord { id: ID! title: String! }
                type Subscription {
                  secretRecordDeleted: ID!
                  secretRecordUpdated(id: ID): SecretRecord!
                  protectedRecordDeleted: ID!
                  protectedRecordUpdated(id: ID): ProtectedRecord!
                }
                """;

        com.graphorm.core.event.InMemoryEntityEventBroker broker = new com.graphorm.core.event.InMemoryEntityEventBroker();
        JdbcExecutor engineExec = new JdbcExecutor(dummyDataSource, new PostgreSqlDialect()) {
            @Override
            public Optional<Map<String, Object>> executeSelectOne(SelectQuery query) {
                return Optional.of(Map.of("title", "Visible"));
            }
        };
        engineExec.setEventBroker(broker);

        GraphOrmGraphQlEngine unprivEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(subRegistry)
                .executor(engineExec)
                .schema(subSdl)
                .fieldAuthorizer(roles -> false)
                .build();

        GraphOrmGraphQlEngine adminEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(subRegistry)
                .executor(engineExec)
                .schema(subSdl)
                .fieldAuthorizer(roles -> roles.contains("ADMIN"))
                .build();

        // 1. @private PK: delete subscription and update ID-filter denied even for admin
        ExecutionResult privDelRes = unprivEngine.execute("subscription { secretRecordDeleted }");
        assertThat(privDelRes.getErrors()).isNotEmpty();
        assertThat(privDelRes.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        ExecutionResult privDelAdminRes = adminEngine.execute("subscription { secretRecordDeleted }");
        assertThat(privDelAdminRes.getErrors()).isNotEmpty();
        assertThat(privDelAdminRes.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        ExecutionResult privUpdateFilterRes = unprivEngine.execute("subscription { secretRecordUpdated(id: \"99\") { title } }");
        assertThat(privUpdateFilterRes.getErrors()).isNotEmpty();
        assertThat(privUpdateFilterRes.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 2. @auth PK: unauthorized caller denied on delete subscription and update ID-filter
        ExecutionResult authDelDenied = unprivEngine.execute("subscription { protectedRecordDeleted }");
        assertThat(authDelDenied.getErrors()).isNotEmpty();
        assertThat(authDelDenied.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        ExecutionResult authUpdateFilterDenied = unprivEngine.execute("subscription { protectedRecordUpdated(id: \"99\") { title } }");
        assertThat(authUpdateFilterDenied.getErrors()).isNotEmpty();
        assertThat(authUpdateFilterDenied.getErrors().getFirst().getExtensions()).containsEntry("errorCode", "ACCESS_DENIED");

        // 3. @auth PK: unauthorized caller CAN subscribe to updates without id filter or selecting id
        ExecutionResult authUpdatePublicAllowed = unprivEngine.execute("subscription { protectedRecordUpdated { title } }");
        assertThat(authUpdatePublicAllowed.getErrors()).isEmpty();

        // 4. @auth PK: authorized ADMIN caller CAN subscribe to delete and receives event ID
        ExecutionResult authDelAllowed = adminEngine.execute("subscription { protectedRecordDeleted }");
        assertThat(authDelAllowed.getErrors()).isEmpty();
        org.reactivestreams.Publisher<ExecutionResult> stream = authDelAllowed.getData();
        List<ExecutionResult> received = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        stream.subscribe(new org.reactivestreams.Subscriber<>() {
            @Override
            public void onSubscribe(org.reactivestreams.Subscription s) {
                s.request(1);
            }

            @Override
            public void onNext(ExecutionResult item) {
                received.add(item);
                latch.countDown();
            }

            @Override
            public void onError(Throwable t) {}

            @Override
            public void onComplete() {}
        });
        broker.publish(new com.graphorm.core.event.EntityEvent(
                "ProtectedRecord",
                com.graphorm.core.event.NotifyEventType.DELETE,
                77L,
                Map.of(),
                null,
                java.time.Instant.now()
        ));
        assertThat(latch.await(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(received).hasSize(1);
        assertThat(String.valueOf(((Map<?, ?>) received.getFirst().getData()).get("protectedRecordDeleted"))).isEqualTo("77");
    }
}
