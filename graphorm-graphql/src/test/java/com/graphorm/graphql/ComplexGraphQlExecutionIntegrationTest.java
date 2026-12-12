package com.graphorm.graphql;

import com.graphorm.core.metadata.ModelRegistry;
import com.graphorm.graphql.engine.GraphOrmGraphQlEngine;
import com.graphorm.graphql.security.FieldAuthorizer;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import com.graphorm.jdbc.executor.JdbcExecutor;
import com.graphorm.schema.transformer.SchemaToMetadataTransformer;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import graphql.GraphQLError;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration tests for complex GraphQL operations in GraphORM:
 * <ul>
 *     <li>Multi-root queries with field aliases, filters, sorting, and pagination</li>
 *     <li>Deep nested relationship resolution with automatic DataLoader batching (anti-N+1)</li>
 *     <li>GraphQL directives (@include and @skip) with dynamic variable bindings</li>
 *     <li>Complex filter criteria with nested comparison operators and multi-column ordering</li>
 *     <li>Relay-spec keyset cursor pagination (Connection, Edge, PageInfo, totalCount)</li>
 *     <li>Unified execution across physical tables, database-backed views, and virtual aggregation views</li>
 *     <li>Field-level authorization enforcement with role contexts</li>
 *     <li>DoS query depth limit rejection</li>
 *     <li>Mutations returning complex selection sets</li>
 * </ul>
 */
@DisplayName("PostgreSQL Complex GraphQL Query Engine Integration Tests")
public class ComplexGraphQlExecutionIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(ComplexGraphQlExecutionIntegrationTest.class);

    private static PostgreSQLContainer<?> container;
    private static DataSource dataSource;
    private static JdbcExecutor executor;
    private static PostgreSqlDialect dialect;
    private static ModelRegistry registry;
    private static GraphOrmGraphQlEngine engine;
    private static GraphQL graphQL;

    private static final String GRAPHQL_SDL = """
            directive @auth(roles: [String!]!) on FIELD_DEFINITION

            type Student {
                id: ID!
                name: String!
                email: String!
                gpa: Float
                salary: Float @auth(roles: ["ADMIN"])
                departmentId: Int
                status: String!
                department: Department
                enrollments: [Enrollment!]!
            }

            type Department {
                id: ID!
                name: String!
                code: String!
                students: [Student!]!
            }

            type Enrollment {
                id: ID!
                studentId: Int!
                courseName: String!
                gradePoints: Float!
            }

            type StudentSummary {
                studentId: Int!
                studentName: String!
                email: String!
                gpa: Float
                status: String!
            }

            type StudentDashboard {
                studentId: Int!
                studentName: String!
                departmentName: String
                courseCount: Int!
                avgGpa: Float
            }

            type StudentEdge {
                node: Student!
                cursor: String!
            }

            type PageInfo {
                hasNextPage: Boolean!
                hasPreviousPage: Boolean!
                startCursor: String
                endCursor: String
            }

            type StudentConnection {
                edges: [StudentEdge!]!
                pageInfo: PageInfo!
                totalCount: Int
            }

            input FloatFilter {
                gt: Float
                gte: Float
                lt: Float
                lte: Float
                eq: Float
            }

            input StudentFilter {
                id: ID
                name: String
                email: String
                status: String
                gpa: FloatFilter
            }

            input StudentOrderBy {
                name: String
                gpa: String
            }

            input StudentCreateInput {
                name: String!
                email: String!
                gpa: Float
                departmentId: Int
                status: String!
            }

            type Query {
                students(where: StudentFilter, orderBy: StudentOrderBy, limit: Int, offset: Int): [Student!]!
                student(id: ID!): Student
                studentsConnection(first: Int, after: String, last: Int, before: String, where: StudentFilter): StudentConnection!
                departments(limit: Int): [Department!]!
                department(id: ID!): Department
                studentSummaries(limit: Int): [StudentSummary!]!
                studentSummary(studentId: Int!): StudentSummary
                studentDashboards(limit: Int): [StudentDashboard!]!
                studentDashboard(studentId: Int!): StudentDashboard
            }

            type Mutation {
                createStudent(input: StudentCreateInput!): Student!
            }
            """;

    @BeforeAll
    static void setUpAll() throws Exception {
        dialect = new PostgreSqlDialect();

        boolean dockerAvailable = false;
        try {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            log.info("Docker daemon not accessible: {}. Falling back to local PostgreSQL instance.", t.getMessage());
        }

        if (dockerAvailable) {
            log.info("Starting Testcontainers PostgreSQL 16 container for Complex GraphQL Tests...");
            container = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("graphorm_complex_gql")
                    .withUsername("test_user")
                    .withPassword("test_password");
            container.start();

            PGSimpleDataSource ds = new PGSimpleDataSource();
            ds.setUrl(container.getJdbcUrl());
            ds.setUser(container.getUsername());
            ds.setPassword(container.getPassword());
            dataSource = ds;
        } else {
            log.info("Connecting to local PostgreSQL instance on localhost:5432 for Complex GraphQL Tests...");
            PGSimpleDataSource ds = new PGSimpleDataSource();
            ds.setServerNames(new String[]{"localhost"});
            ds.setPortNumbers(new int[]{5432});
            ds.setUser("postgres");
            ds.setPassword("");
            ds.setDatabaseName("postgres");
            dataSource = ds;
        }

        executor = new JdbcExecutor(dataSource, dialect);

        // 1. Initialize Tables, Physical Views, and Seed Data
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("DROP VIEW IF EXISTS vw_student_summary_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS enrollments_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS students_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS departments_cgql CASCADE;");

            stmt.execute("""
                    CREATE TABLE departments_cgql (
                        id SERIAL PRIMARY KEY,
                        name VARCHAR(100) NOT NULL,
                        code VARCHAR(10) NOT NULL
                    );
                    """);

            stmt.execute("""
                    CREATE TABLE students_cgql (
                        id SERIAL PRIMARY KEY,
                        name VARCHAR(100) NOT NULL,
                        email VARCHAR(100) UNIQUE NOT NULL,
                        gpa NUMERIC(3,2),
                        salary NUMERIC(10,2) DEFAULT 75000.00,
                        department_id INT REFERENCES departments_cgql(id) ON DELETE SET NULL,
                        status VARCHAR(20) NOT NULL
                    );
                    """);

            stmt.execute("""
                    CREATE TABLE enrollments_cgql (
                        id SERIAL PRIMARY KEY,
                        student_id INT NOT NULL REFERENCES students_cgql(id) ON DELETE CASCADE,
                        course_name VARCHAR(100) NOT NULL,
                        grade_points NUMERIC(3,2) NOT NULL
                    );
                    """);

            stmt.execute("""
                    CREATE VIEW vw_student_summary_cgql AS
                    SELECT s.id AS student_id, s.name AS student_name, s.email, s.gpa, s.status
                    FROM students_cgql s;
                    """);

            // Seed departments
            stmt.execute("""
                    INSERT INTO departments_cgql (id, name, code) VALUES
                    (1, 'Computer Science', 'CS'),
                    (2, 'Mathematics', 'MATH'),
                    (3, 'Physics', 'PHYS');
                    """);

            // Seed students
            stmt.execute("""
                    INSERT INTO students_cgql (id, name, email, gpa, salary, department_id, status) VALUES
                    (1, 'Ada Lovelace', 'ada@univ.edu', 3.95, 120000.00, 1, 'ACTIVE'),
                    (2, 'Alan Turing', 'alan@univ.edu', 3.90, 115000.00, 1, 'ACTIVE'),
                    (3, 'Claude Shannon', 'claude@univ.edu', 3.85, 95000.00, 2, 'ACTIVE'),
                    (4, 'Grace Hopper', 'grace@univ.edu', 3.40, 85000.00, 1, 'PROBATION'),
                    (5, 'John von Neumann', 'john@univ.edu', 3.98, 140000.00, 2, 'ACTIVE'),
                    (6, 'Katherine Johnson', 'katherine@nasa.gov', 4.00, 150000.00, NULL, 'ACTIVE');
                    """);

            // Seed enrollments
            stmt.execute("""
                    INSERT INTO enrollments_cgql (student_id, course_name, grade_points) VALUES
                    (1, 'Computer Architecture', 4.00),
                    (1, 'Compiler Optimization', 3.90),
                    (2, 'Theory of Computation', 4.00),
                    (3, 'Information Theory', 3.80),
                    (4, 'Intro to Programming', 3.40),
                    (5, 'Quantum Mechanics & Computing', 4.00),
                    (5, 'Functional Analysis', 3.95);
                    """);

            stmt.execute("SELECT setval(pg_get_serial_sequence('departments_cgql', 'id'), (SELECT COALESCE(MAX(id), 1) FROM departments_cgql));");
            stmt.execute("SELECT setval(pg_get_serial_sequence('students_cgql', 'id'), (SELECT COALESCE(MAX(id), 1) FROM students_cgql));");
            stmt.execute("SELECT setval(pg_get_serial_sequence('enrollments_cgql', 'id'), (SELECT COALESCE(MAX(id), 1) FROM enrollments_cgql));");
        }

        // 2. Parse Schema DSL
        String graphOrmSchema = """
                datasource db {
                    provider = "postgresql"
                }

                model Department {
                    id       Int       @id @default(autoincrement())
                    name     String
                    code     String
                    students Student[]

                    @@map("departments_cgql")
                }

                model Student {
                    id           Int          @id @default(autoincrement())
                    name         String
                    email        String       @unique
                    gpa          Float?
                    salary       Float?
                    departmentId Int?         @map("department_id")
                    status       String
                    department   Department?  @relation(fields: [departmentId], references: [id])
                    enrollments  Enrollment[]

                    @@map("students_cgql")
                }

                model Enrollment {
                    id          Int     @id @default(autoincrement())
                    studentId   Int     @map("student_id")
                    courseName  String  @map("course_name")
                    gradePoints Float   @map("grade_points")
                    student     Student @relation(fields: [studentId], references: [id])

                    @@map("enrollments_cgql")
                }

                view StudentSummary {
                    studentId   Int    @map("student_id")
                    studentName String @map("student_name")
                    email       String
                    gpa         Float?
                    status      String

                    @@view
                    @@map("vw_student_summary_cgql")
                }

                view StudentDashboard {
                    studentId      Int     @map("s.id")
                    studentName    String  @map("s.name")
                    departmentName String? @map("d.name")
                    courseCount    Int     @aggregate(count: "e.id")
                    avgGpa         Float?  @expression("AVG(e.grade_points)")

                    @@from(Student, as: "s")
                    @@leftJoin(Department, as: "d", on: "s.departmentId == d.id")
                    @@leftJoin(Enrollment, as: "e", on: "s.id == e.studentId")
                    @@groupBy(["s.id", "s.name", "d.name"])
                }
                """;

        registry = SchemaToMetadataTransformer.transform(graphOrmSchema);

        // Mock field authorizer
        FieldAuthorizer authorizer = roles -> {
            // Default to authorized for general tests; specialized tests configure context
            return true;
        };

        engine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .dialect(dialect)
                .schema(GRAPHQL_SDL)
                .maxQueryDepth(6)
                .maxQueryComplexity(200)
                .fieldAuthorizer(authorizer)
                .build();

        graphQL = engine.graphQL();
    }

    @Test
    @DisplayName("1. Multi-root query with aliases, multiple filters, sorting, and pagination in a single document")
    void shouldExecuteMultiRootQueryWithAliases() {
        String query = """
                query MultiRootStudio {
                    activeCsStudents: students(
                        where: { status: "ACTIVE" }
                        orderBy: { name: "ASC" }
                        limit: 2
                        offset: 0
                    ) {
                        id
                        name
                        status
                    }
                    probationStudents: students(
                        where: { status: "PROBATION" }
                    ) {
                        id
                        name
                        status
                    }
                    csDepartment: department(id: 1) {
                        id
                        name
                        code
                    }
                    topDashboards: studentDashboards(limit: 2) {
                        studentId
                        studentName
                        courseCount
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        assertThat(data).containsKeys("activeCsStudents", "probationStudents", "csDepartment", "topDashboards");

        List<Map<String, Object>> activeStudents = (List<Map<String, Object>>) data.get("activeCsStudents");
        assertThat(activeStudents).hasSize(2);
        assertThat(activeStudents.get(0).get("name")).isEqualTo("Ada Lovelace");
        assertThat(activeStudents.get(1).get("name")).isEqualTo("Alan Turing");

        List<Map<String, Object>> probation = (List<Map<String, Object>>) data.get("probationStudents");
        assertThat(probation).hasSize(1);
        assertThat(probation.get(0).get("name")).isEqualTo("Grace Hopper");

        Map<String, Object> dept = (Map<String, Object>) data.get("csDepartment");
        assertThat(dept.get("name")).isEqualTo("Computer Science");
        assertThat(dept.get("code")).isEqualTo("CS");

        List<Map<String, Object>> dashboards = (List<Map<String, Object>>) data.get("topDashboards");
        assertThat(dashboards).hasSize(2);
        assertThat(dashboards.get(0)).containsKeys("studentId", "studentName", "courseCount");
    }

    @Test
    @DisplayName("2. Deep selection set with DataLoader batching across 1:N and N:1 relations (anti-N+1)")
    void shouldResolveDeepNestedDataLoaderRelations() {
        String query = """
                query NestedBatchingQuery {
                    students(limit: 3) {
                        id
                        name
                        department {
                            id
                            name
                            code
                        }
                        enrollments {
                            id
                            courseName
                            gradePoints
                        }
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        List<Map<String, Object>> students = (List<Map<String, Object>>) data.get("students");
        assertThat(students).hasSize(3);

        for (Map<String, Object> student : students) {
            assertThat(student.get("department")).isNotNull();
            Map<String, Object> dept = (Map<String, Object>) student.get("department");
            assertThat(dept.get("name")).isIn("Computer Science", "Mathematics");

            List<Map<String, Object>> enrollments = (List<Map<String, Object>>) student.get("enrollments");
            assertThat(enrollments).isNotEmpty();
            assertThat(enrollments.get(0).get("courseName")).isNotNull();
        }
    }

    @Test
    @DisplayName("3. Dynamic field directives: @include and @skip evaluate correctly with variable bindings")
    void shouldDynamicallyAdjustProjectionsWithDirectives() {
        String query = """
                query DirectiveQuery($includeDept: Boolean!, $skipGpa: Boolean!) {
                    students(limit: 2) {
                        id
                        name
                        email
                        gpa @skip(if: $skipGpa)
                        department @include(if: $includeDept) {
                            name
                        }
                    }
                }
                """;

        // Case A: includeDept = true, skipGpa = true
        ExecutionInput inputA = ExecutionInput.newExecutionInput()
                .query(query)
                .variables(Map.of("includeDept", true, "skipGpa", true))
                .build();

        ExecutionResult resultA = engine.execute(inputA);
        assertThat(resultA.getErrors()).isEmpty();
        Map<String, Object> dataA = resultA.getData();
        List<Map<String, Object>> listA = (List<Map<String, Object>>) dataA.get("students");
        assertThat(listA.get(0)).containsKey("department");
        assertThat(listA.get(0)).doesNotContainKey("gpa");

        // Case B: includeDept = false, skipGpa = false
        ExecutionInput inputB = ExecutionInput.newExecutionInput()
                .query(query)
                .variables(Map.of("includeDept", false, "skipGpa", false))
                .build();

        ExecutionResult resultB = engine.execute(inputB);
        assertThat(resultB.getErrors()).isEmpty();
        Map<String, Object> dataB = resultB.getData();
        List<Map<String, Object>> listB = (List<Map<String, Object>>) dataB.get("students");
        assertThat(listB.get(0)).doesNotContainKey("department");
        assertThat(listB.get(0)).containsKey("gpa");
    }

    @Test
    @DisplayName("4. Complex nested filter tree: combined status, GPA range (gte/lte), and descending sort")
    void shouldFilterAndSortWithComplexCriteria() {
        String query = """
                query FilterAndSort {
                    students(
                        where: {
                            status: "ACTIVE"
                            gpa: { gte: 3.90, lte: 4.00 }
                        }
                        orderBy: { gpa: "DESC" }
                    ) {
                        id
                        name
                        gpa
                        status
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        List<Map<String, Object>> students = (List<Map<String, Object>>) data.get("students");

        // Katherine Johnson (4.00), John von Neumann (3.98), Ada Lovelace (3.95), Alan Turing (3.90)
        assertThat(students).hasSize(4);
        assertThat(students.get(0).get("name")).isEqualTo("Katherine Johnson");
        assertThat(students.get(1).get("name")).isEqualTo("John von Neumann");
        assertThat(students.get(2).get("name")).isEqualTo("Ada Lovelace");
        assertThat(students.get(3).get("name")).isEqualTo("Alan Turing");
    }

    @Test
    @DisplayName("5. Relay keyset cursor pagination (Connection, Edge, PageInfo) forward traversal")
    void shouldTraverseRelayKeysetCursorConnection() {
        String firstPageQuery = """
                query KeysetFirstPage {
                    studentsConnection(first: 2) {
                        totalCount
                        pageInfo {
                            hasNextPage
                            hasPreviousPage
                            startCursor
                            endCursor
                        }
                        edges {
                            cursor
                            node {
                                id
                                name
                            }
                        }
                    }
                }
                """;

        ExecutionResult res1 = engine.execute(firstPageQuery);
        assertThat(res1.getErrors()).isEmpty();

        Map<String, Object> data1 = res1.getData();
        Map<String, Object> conn1 = (Map<String, Object>) data1.get("studentsConnection");
        assertThat(conn1.get("totalCount")).isEqualTo(6);

        List<Map<String, Object>> edges1 = (List<Map<String, Object>>) conn1.get("edges");
        assertThat(edges1).hasSize(2);

        Map<String, Object> pageInfo1 = (Map<String, Object>) conn1.get("pageInfo");
        assertThat(pageInfo1.get("hasNextPage")).isEqualTo(true);
        String endCursor = (String) pageInfo1.get("endCursor");
        assertThat(endCursor).isNotNull();

        // Query second page using after cursor
        String secondPageQuery = """
                query KeysetSecondPage($after: String) {
                    studentsConnection(first: 2, after: $after) {
                        pageInfo {
                            hasNextPage
                            startCursor
                            endCursor
                        }
                        edges {
                            cursor
                            node {
                                id
                                name
                            }
                        }
                    }
                }
                """;

        ExecutionInput input2 = ExecutionInput.newExecutionInput()
                .query(secondPageQuery)
                .variables(Map.of("after", endCursor))
                .build();

        ExecutionResult res2 = engine.execute(input2);
        assertThat(res2.getErrors()).isEmpty();

        Map<String, Object> data2 = res2.getData();
        Map<String, Object> conn2 = (Map<String, Object>) data2.get("studentsConnection");
        List<Map<String, Object>> edges2 = (List<Map<String, Object>>) conn2.get("edges");
        assertThat(edges2).hasSize(2);

        // Ensure distinct items from page 1
        String page1FirstStudent = (String) ((Map<String, Object>) edges1.get(0).get("node")).get("name");
        String page2FirstStudent = (String) ((Map<String, Object>) edges2.get(0).get("node")).get("name");
        assertThat(page2FirstStudent).isNotEqualTo(page1FirstStudent);
    }

    @Test
    @DisplayName("6. Simultaneous query of physical model, database view, and virtual aggregation view")
    void shouldSimultaneouslyQueryModelAndBothViewTypes() {
        String query = """
                query UnifiedModelsAndViews {
                    student(id: 1) {
                        id
                        name
                        email
                    }
                    studentSummary(studentId: 1) {
                        studentId
                        studentName
                        gpa
                    }
                    studentDashboard(studentId: 1) {
                        studentId
                        studentName
                        departmentName
                        courseCount
                        avgGpa
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        assertThat(data).containsKeys("student", "studentSummary", "studentDashboard");

        Map<String, Object> student = (Map<String, Object>) data.get("student");
        assertThat(student.get("name")).isEqualTo("Ada Lovelace");

        Map<String, Object> summary = (Map<String, Object>) data.get("studentSummary");
        assertThat(summary.get("studentName")).isEqualTo("Ada Lovelace");

        Map<String, Object> dashboard = (Map<String, Object>) data.get("studentDashboard");
        assertThat(dashboard.get("studentName")).isEqualTo("Ada Lovelace");
        assertThat(dashboard.get("departmentName")).isEqualTo("Computer Science");
        assertThat(dashboard.get("courseCount")).isEqualTo(2);
    }

    @Test
    @DisplayName("7. Selective minimal projection: unselected columns are omitted from results")
    void shouldOmitUnrequestedColumnsFromProjection() {
        String query = """
                query MinimalProjection {
                    student(id: 1) {
                        name
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> student = (Map<String, Object>) data.get("student");

        assertThat(student).containsOnlyKeys("name");
        assertThat(student.get("name")).isEqualTo("Ada Lovelace");
    }

    @Test
    @DisplayName("8. Field-level security: @auth prevents unauthorized access while returning un-guarded fields")
    void shouldEnforceFieldSecurityWithRoleAuthorization() {
        FieldAuthorizer rejectingAuthorizer = roles -> false; // Deny all roles

        GraphOrmGraphQlEngine securedEngine = GraphOrmGraphQlEngine.builder()
                .modelRegistry(registry)
                .executor(executor)
                .dialect(dialect)
                .schema(GRAPHQL_SDL)
                .fieldAuthorizer(rejectingAuthorizer)
                .build();

        String query = """
                query SecuredSalaryQuery {
                    student(id: 1) {
                        id
                        name
                        salary
                    }
                }
                """;

        ExecutionResult result = securedEngine.execute(query);

        // Should return errors for salary field
        assertThat(result.getErrors()).isNotEmpty();
        GraphQLError authError = result.getErrors().get(0);
        assertThat(authError.getMessage()).containsIgnoringCase("access denied");

        // Un-guarded fields (id, name) should still be returned
        Map<String, Object> data = result.getData();
        assertThat(data).isNotNull();
        Map<String, Object> student = (Map<String, Object>) data.get("student");
        assertThat(student.get("name")).isEqualTo("Ada Lovelace");
        assertThat(student.get("salary")).isNull();
    }

    @Test
    @DisplayName("9. DoS query depth limit: aborts deeply nested queries before execution")
    void shouldRejectDeeplyNestedQuery() {
        String deepQuery = """
                query MaliciousDeepQuery {
                    departments {
                        students {
                            department {
                                students {
                                    department {
                                        students {
                                            name
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                """;

        ExecutionResult result = engine.execute(deepQuery);
        assertThat(result.getErrors()).isNotEmpty();
        GraphQLError error = result.getErrors().get(0);
        assertThat(error.getMessage()).containsIgnoringCase("depth");
    }

    @Test
    @DisplayName("10. Mutation with nested return selection set inserts record and retrieves generated fields")
    void shouldExecuteMutationWithComplexReturnSet() {
        String mutation = """
                mutation CreateStudentWithSelection {
                    createStudent(input: {
                        name: "Margaret Hamilton"
                        email: "margaret@apollo.nasa.gov"
                        gpa: 3.99
                        departmentId: 1
                        status: "ACTIVE"
                    }) {
                        id
                        name
                        email
                        gpa
                        status
                    }
                }
                """;

        ExecutionResult result = engine.execute(mutation);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> created = (Map<String, Object>) data.get("createStudent");
        assertThat(created.get("id")).isNotNull();
        assertThat(created.get("name")).isEqualTo("Margaret Hamilton");
        assertThat(created.get("email")).isEqualTo("margaret@apollo.nasa.gov");
        assertThat(created.get("status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("11. Nullable relationship traversal: foreign key NULL resolves to null without NullPointerException")
    void shouldSafelyHandleNullableRelationshipWhenForeignKeyIsNull() {
        String query = """
                query NullDepartmentRelationship {
                    student(id: 6) {
                        id
                        name
                        departmentId
                        department {
                            id
                            name
                            code
                        }
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> student = (Map<String, Object>) data.get("student");
        assertThat(student).isNotNull();
        assertThat(student.get("name")).isEqualTo("Katherine Johnson");
        assertThat(student.get("departmentId")).isNull();
        assertThat(student.get("department")).isNull();
    }

    @Test
    @DisplayName("12. Empty relationship list: entity with 0 child records returns empty list [] instead of null")
    void shouldReturnEmptyListForEntityWithZeroChildRecords() {
        String query = """
                query ZeroEnrollmentsRelationship {
                    student(id: 6) {
                        id
                        name
                        enrollments {
                            id
                            courseName
                            gradePoints
                        }
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> student = (Map<String, Object>) data.get("student");
        assertThat(student).isNotNull();
        List<Map<String, Object>> enrollments = (List<Map<String, Object>>) student.get("enrollments");
        assertThat(enrollments).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("13. Non-matching filter: query matching zero records returns empty list [] without error")
    void shouldReturnEmptyListWhenFilterMatchesZeroRecords() {
        String query = """
                query NonExistentStudentQuery {
                    students(where: { name: "NonExistentStudent_XYZ_9999" }) {
                        id
                        name
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        List<Map<String, Object>> students = (List<Map<String, Object>>) data.get("students");
        assertThat(students).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("14. SQL injection defense: malicious filter arguments are safely parameterized with 0 side-effects")
    void shouldDefendAgainstSqlInjectionInFilterArguments() {
        // Attempt SQL injection via OR-payload
        String injectionQuery = """
                query SqlInjectionAttempt {
                    students(where: { name: "' OR '1'='1" }) {
                        id
                        name
                    }
                }
                """;

        ExecutionResult result = engine.execute(injectionQuery);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        List<Map<String, Object>> students = (List<Map<String, Object>>) data.get("students");
        assertThat(students).isEmpty();

        // Attempt DROP TABLE injection
        String dropAttempt = """
                query DropTableInjectionAttempt {
                    students(where: { name: "'; DROP TABLE students_cgql; --" }) {
                        id
                        name
                    }
                }
                """;

        ExecutionResult dropResult = engine.execute(dropAttempt);
        assertThat(dropResult.getErrors()).isEmpty();

        // Verify table was NOT dropped and still has records
        String countCheck = "query { students { id } }";
        ExecutionResult countResult = engine.execute(countCheck);
        List<?> allStudents = (List<?>) ((Map<String, Object>) countResult.getData()).get("students");
        assertThat(allStudents).isNotEmpty();
    }

    @Test
    @DisplayName("15. Virtual aggregation view with 0 child rows: COUNT yields 0 and AVG yields NULL")
    void shouldHandleAggregatedVirtualViewOnStudentWithZeroEnrollments() {
        String query = """
                query StudentDashboardZeroEnrollments {
                    studentDashboard(studentId: 6) {
                        studentId
                        studentName
                        departmentName
                        courseCount
                        avgGpa
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> dashboard = (Map<String, Object>) data.get("studentDashboard");
        assertThat(dashboard).isNotNull();
        assertThat(dashboard.get("studentName")).isEqualTo("Katherine Johnson");
        assertThat(dashboard.get("departmentName")).isNull();
        assertThat(dashboard.get("courseCount")).isEqualTo(0);
        assertThat(dashboard.get("avgGpa")).isNull();
    }

    @Test
    @DisplayName("16. Pagination boundary edge cases: limit 0 fallback and offset beyond count")
    void shouldHandlePaginationBoundaryEdgeCases() {
        // limit <= 0 safely falls back to default maxPageSize
        String limitZero = "query { students(limit: 0) { id name } }";
        ExecutionResult res1 = engine.execute(limitZero);
        assertThat(res1.getErrors()).isEmpty();
        List<?> list1 = (List<?>) ((Map<String, Object>) res1.getData()).get("students");
        assertThat(list1).isNotEmpty();

        // offset beyond total count returns empty list
        String offsetBeyond = "query { students(limit: 10, offset: 5000) { id name } }";
        ExecutionResult res2 = engine.execute(offsetBeyond);
        assertThat(res2.getErrors()).isEmpty();
        List<?> list2 = (List<?>) ((Map<String, Object>) res2.getData()).get("students");
        assertThat(list2).isEmpty();

        // connection with first: 0 safely falls back to DEFAULT_PAGE_SIZE
        String connFirstZero = """
                query {
                    studentsConnection(first: 0) {
                        totalCount
                        edges {
                            cursor
                        }
                    }
                }
                """;
        ExecutionResult res3 = engine.execute(connFirstZero);
        assertThat(res3.getErrors()).isEmpty();
        Map<String, Object> connData = (Map<String, Object>) ((Map<String, Object>) res3.getData()).get("studentsConnection");
        assertThat(((Number) connData.get("totalCount")).intValue()).isGreaterThanOrEqualTo(6);
        List<?> edges = (List<?>) connData.get("edges");
        assertThat(edges).isNotEmpty();
    }

    @Test
    @DisplayName("17. Multiple mutations executed sequentially in a single GraphQL document")
    void shouldExecuteMultipleMutationsInSequenceInSingleDocument() {
        String mutation = """
                mutation CreateTwoStudentsSequentially {
                    firstStudent: createStudent(input: {
                        name: "Tim Berners-Lee"
                        email: "tim@w3c.org"
                        gpa: 3.92
                        departmentId: 1
                        status: "ACTIVE"
                    }) {
                        id
                        name
                        email
                    }
                    secondStudent: createStudent(input: {
                        name: "Linus Torvalds"
                        email: "linus@kernel.org"
                        gpa: 3.97
                        departmentId: 1
                        status: "ACTIVE"
                    }) {
                        id
                        name
                        email
                    }
                }
                """;

        ExecutionResult result = engine.execute(mutation);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        Map<String, Object> s1 = (Map<String, Object>) data.get("firstStudent");
        Map<String, Object> s2 = (Map<String, Object>) data.get("secondStudent");

        assertThat(s1).isNotNull();
        assertThat(s2).isNotNull();
        assertThat(s1.get("name")).isEqualTo("Tim Berners-Lee");
        assertThat(s2.get("name")).isEqualTo("Linus Torvalds");
        assertThat(s1.get("id")).isNotEqualTo(s2.get("id"));
    }

    @AfterEach
    void cleanupMutatedRows() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM enrollments_cgql WHERE student_id > 6;");
            stmt.execute("DELETE FROM students_cgql WHERE id > 6;");
            stmt.execute("SELECT setval(pg_get_serial_sequence('students_cgql', 'id'), (SELECT COALESCE(MAX(id), 1) FROM students_cgql));");
        }
    }

    @AfterAll
    static void tearDownAll() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP VIEW IF EXISTS vw_student_summary_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS enrollments_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS students_cgql CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS departments_cgql CASCADE;");
        } catch (Exception ignored) {
        }
        if (container != null && container.isRunning()) {
            container.stop();
        }
    }

    @Test
    @DisplayName("18. Reusable GraphQL fragments and inline fragments expand and project correctly")
    void shouldResolveReusableFragmentsAndInlineFragments() {
        String query = """
                fragment StudentProfile on Student {
                    id
                    name
                    email
                }
                query FragmentStudio {
                    students(limit: 2) {
                        ...StudentProfile
                        ... on Student {
                            status
                            gpa
                        }
                    }
                }
                """;

        ExecutionResult result = engine.execute(query);
        assertThat(result.getErrors()).isEmpty();

        Map<String, Object> data = result.getData();
        List<Map<String, Object>> students = (List<Map<String, Object>>) data.get("students");
        assertThat(students).hasSize(2);

        Map<String, Object> first = students.get(0);
        assertThat(first).containsKeys("id", "name", "email", "status", "gpa");
    }
}
