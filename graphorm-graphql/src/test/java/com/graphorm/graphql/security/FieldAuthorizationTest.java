package com.graphorm.graphql.security;

import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.RelationMetadata;
import com.graphorm.core.metadata.RelationType;
import com.graphorm.core.metadata.ViewModelMetadata;
import com.graphorm.core.query.SelectQuery;
import com.graphorm.graphql.binding.ArgumentBinder;
import com.graphorm.graphql.engine.GraphOrmGraphQlEngine;
import com.graphorm.graphql.fetcher.ViewListDataFetcher;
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
import java.util.List;
import java.util.Map;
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
}
