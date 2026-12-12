package com.graphorm.spring.boot.graphql;

import com.graphorm.core.metadata.FieldMetadata;
import com.graphorm.core.metadata.ModelMetadata;
import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.core.metadata.ViewModelMetadata;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import com.graphorm.spring.boot.autoconfigure.GraphOrmProperties;
import graphql.language.ObjectTypeDefinition;
import graphql.schema.idl.SchemaParser;
import graphql.schema.idl.TypeDefinitionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.graphql.execution.GraphQlSource;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("GraphQL AutoConfiguration Customizer Tests")
class GraphQlAutoConfigurationCustomizerTest {

    @Test
    @DisplayName("hasAuthDirectives returns true when model has authRoles")
    void testHasAuthDirectivesWhenModelHasRoles() {
        ModelMetadata model = ModelMetadata.builder("SecretDoc")
                .tableName("secret_docs")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .authRoles(List.of("ADMIN"))
                .build();

        ModelRegistry registry = ModelRegistry.builder().addModel(model).build();
        assertThat(GraphQlAutoConfigurationCustomizer.hasAuthDirectives(registry)).isTrue();
    }

    @Test
    @DisplayName("hasAuthDirectives returns true when view has authRoles")
    void testHasAuthDirectivesWhenViewHasRoles() {
        ViewModelMetadata view = ViewModelMetadata.builder("SecretSummary")
                .viewName("vw_secret")
                .databaseBacked(true)
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .authRoles(List.of("AUDITOR"))
                .build();

        ModelRegistry registry = ModelRegistry.builder().addViewModel(view).build();
        assertThat(GraphQlAutoConfigurationCustomizer.hasAuthDirectives(registry)).isTrue();
    }

    @Test
    @DisplayName("hasAuthDirectives returns true when field has authRoles")
    void testHasAuthDirectivesWhenFieldHasRoles() {
        ModelMetadata model = ModelMetadata.builder("User")
                .tableName("users")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("ssn", String.class).authRoles(List.of("ADMIN")).build())
                .build();

        ModelRegistry registry = ModelRegistry.builder().addModel(model).build();
        assertThat(GraphQlAutoConfigurationCustomizer.hasAuthDirectives(registry)).isTrue();
    }

    @Test
    @DisplayName("hasAuthDirectives returns false when no auth roles exist anywhere")
    void testHasAuthDirectivesWhenNoRoles() {
        ModelMetadata model = ModelMetadata.builder("PublicInfo")
                .tableName("public_info")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("text", String.class).build())
                .build();

        ModelRegistry registry = ModelRegistry.builder().addModel(model).build();
        assertThat(GraphQlAutoConfigurationCustomizer.hasAuthDirectives(registry)).isFalse();
        assertThat(GraphQlAutoConfigurationCustomizer.hasAuthDirectives((ModelRegistry) null)).isFalse();
    }

    @Test
    @DisplayName("Does not re-add fields intentionally omitted from custom schema.graphqls while preserving @auth directive merging")
    void testDoesNotReAddOmittedFieldsFromCustomSdl() {
        ModelMetadata user = ModelMetadata.builder("User")
                .tableName("users")
                .addField(FieldMetadata.builder("id", Long.class).primaryKey(true).build())
                .addField(FieldMetadata.builder("name", String.class).build())
                .addField(FieldMetadata.builder("ssn", String.class).authRoles(List.of("ADMIN")).build())
                .addField(FieldMetadata.builder("passwordHash", String.class).build())
                .build();

        ModelRegistry registry = ModelRegistry.builder().addModel(user).build();
        DataSource dummyDs = (DataSource) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{DataSource.class},
                (p, m, args) -> null
        );
        GraphQlAutoConfigurationCustomizer customizer = new GraphQlAutoConfigurationCustomizer(
                registry,
                new JdbcExecutor(dummyDs, new PostgreSqlDialect()),
                new PostgreSqlDialect(),
                new GraphOrmProperties(),
                null,
                roles -> roles.contains("ADMIN"),
                null
        );

        String customSdl = """
                type User {
                  id: ID!
                  name: String!
                  ssn: String
                }
                type Query {
                  users: [User!]!
                }
                """;
        TypeDefinitionRegistry target = new SchemaParser().parse(customSdl);
        GraphQlSource.SchemaResourceBuilder mockBuilder = (GraphQlSource.SchemaResourceBuilder) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{GraphQlSource.SchemaResourceBuilder.class},
                (p, m, args) -> {
                    if ("configureTypeDefinitions".equals(m.getName())) {
                        ((org.springframework.graphql.execution.TypeDefinitionConfigurer) args[0]).configure(target);
                    }
                    return p;
                }
        );

        customizer.customize(mockBuilder);

        ObjectTypeDefinition userType = target.getType("User", ObjectTypeDefinition.class).orElseThrow();
        List<String> fieldNames = userType.getFieldDefinitions().stream()
                .map(graphql.language.FieldDefinition::getName)
                .toList();
        assertThat(fieldNames).containsExactly("id", "name", "ssn");
        assertThat(fieldNames).doesNotContain("passwordHash");
        assertThat(userType.getFieldDefinitions().stream()
                .filter(f -> f.getName().equals("ssn"))
                .findFirst().orElseThrow()
                .hasDirective("auth")).isTrue();
    }
}
