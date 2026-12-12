package com.graphorm.schema.transformer;

import com.graphorm.schema.ast.*;
import java.util.List;

import com.graphorm.core.exception.ReadOnlyViewException;
import com.graphorm.core.metadata.*;
import com.graphorm.core.query.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SchemaToMetadataTransformer Unit Tests")
class SchemaToMetadataTransformerTest {

    @Test
    @DisplayName("Milestone 3 Deliverable: Parse, validate, and transform full schema with Student, Department, StudentDashboard, and Address")
    void shouldTransformFullMilestoneSchema() {
        String schema = """
                datasource db {
                    provider = "postgresql"
                }

                model Student {
                    id           Int         @id @default(autoincrement())
                    name         String
                    email        String      @unique
                    departmentId Int?
                    department   Department? @relation(fields: [departmentId], references: [id])
                    enrollments  Enrollment[]

                    @@map("students")
                    @@index([departmentId])
                }

                model Department {
                    id       Int       @id @default(autoincrement())
                    name     String
                    students Student[]

                    @@map("departments")
                }

                model Enrollment {
                    id          Int   @id @default(autoincrement())
                    studentId   Int
                    gradePoints Float

                    @@map("enrollments")
                }

                view StudentDashboard {
                    studentId      Int     @map("s.id")
                    studentName    String  @map("s.name")
                    departmentName String? @map("d.name")
                    courseCount    Int     @aggregate(count: "e.id")
                    gpa            Float?  @expression("AVG(e.grade_points)")
                    primaryAddress Address?

                    @@from(Student, as: "s")
                    @@leftJoin(Department, as: "d", on: "s.departmentId == d.id")
                    @@leftJoin(Enrollment, as: "e", on: "s.id == e.studentId")
                    @@groupBy(["s.id", "s.name", "d.name"])
                }

                type Address {
                    street String
                    city   String
                    state  String
                }

                enum Status {
                    ACTIVE
                    INACTIVE
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);

        // 1. Verify ModelRegistry general contents
        assertThat(registry.size()).isEqualTo(5); // 3 models + 1 view + 1 composite type
        assertThat(registry.getAllModels()).hasSize(3);
        assertThat(registry.getAllViewModels()).hasSize(1);
        assertThat(registry.getAllCompositeTypes()).hasSize(1);
        assertThat(registry.getAllEnums()).hasSize(1);

        // 2. Verify Student Model
        ModelMetadata student = registry.getModel("Student");
        assertThat(student.name()).isEqualTo("Student");
        assertThat(student.tableName()).isEqualTo("students");
        assertThat(student.entityType()).isEqualTo(EntityType.MODEL);
        assertThat(student.isReadOnly()).isFalse();
        assertThat(student.primaryKeyFields()).containsExactly("id");
        assertThat(student.isPrimaryKey("id")).isTrue();

        FieldMetadata studentId = student.getField("id");
        assertThat(studentId.javaType()).isEqualTo(Integer.class);
        assertThat(studentId.isPrimaryKey()).isTrue();
        assertThat(studentId.isGenerated()).isTrue();
        assertThat(studentId.defaultValue()).isEqualTo("autoincrement()");

        FieldMetadata email = student.getField("email");
        assertThat(email.isUnique()).isTrue();

        FieldMetadata deptRelField = student.getField("department");
        assertThat(deptRelField.isRelation()).isTrue();
        assertThat(student.hasRelation("department")).isTrue();
        RelationMetadata deptRel = student.getRelation("department");
        assertThat(deptRel.sourceModel()).isEqualTo("Student");
        assertThat(deptRel.targetModel()).isEqualTo("Department");
        assertThat(deptRel.foreignKeyFields()).containsExactly("departmentId");
        assertThat(deptRel.referenceFields()).containsExactly("id");

        // 3. Verify Department Model
        ModelMetadata dept = registry.getModel("Department");
        assertThat(dept.tableName()).isEqualTo("departments");
        assertThat(dept.primaryKeyFields()).containsExactly("id");

        // 4. Verify StudentDashboard View Model
        ViewModelMetadata dashboard = registry.getViewModel("StudentDashboard");
        assertThat(dashboard.name()).isEqualTo("StudentDashboard");
        assertThat(dashboard.entityType()).isEqualTo(EntityType.VIEW);
        assertThat(dashboard.isReadOnly()).isTrue();
        assertThat(dashboard.isDatabaseBacked()).isFalse();
        assertThat(dashboard.sourceModelName()).isEqualTo("Student");
        assertThat(dashboard.sourceAlias()).isEqualTo("s");
        assertThat(dashboard.joinDefinitions()).hasSize(2);

        ViewJoinMetadata join1 = dashboard.joinDefinitions().get(0);
        assertThat(join1.joinType()).isEqualTo(JoinType.LEFT);
        assertThat(join1.targetModel()).isEqualTo("Department");
        assertThat(join1.alias()).isEqualTo("d");
        assertThat(join1.onCondition()).isEqualTo("s.departmentId == d.id");

        ViewJoinMetadata join2 = dashboard.joinDefinitions().get(1);
        assertThat(join2.joinType()).isEqualTo(JoinType.LEFT);
        assertThat(join2.targetModel()).isEqualTo("Enrollment");
        assertThat(join2.alias()).isEqualTo("e");
        assertThat(join2.onCondition()).isEqualTo("s.id == e.studentId");

        assertThat(dashboard.groupByColumns()).containsExactly("s.id", "s.name", "d.name");

        FieldMetadata studentIdField = dashboard.getField("studentId");
        assertThat(studentIdField.dbColumnName()).isEqualTo("s.id");

        FieldMetadata courseCount = dashboard.getField("courseCount");
        assertThat(courseCount.isAggregate()).isTrue();
        assertThat(courseCount.aggregateFunction()).isEqualTo("COUNT");
        assertThat(courseCount.expression()).isEqualTo("e.id");

        FieldMetadata gpa = dashboard.getField("gpa");
        assertThat(gpa.expression()).isEqualTo("AVG(e.grade_points)");

        // 5. Verify Composite Type Address
        CompositeTypeMetadata address = registry.getCompositeType("Address");
        assertThat(address.name()).isEqualTo("Address");
        assertThat(address.entityType()).isEqualTo(EntityType.COMPOSITE_TYPE);
        assertThat(address.isReadOnly()).isFalse();
        assertThat(address.fields()).hasSize(3);
        assertThat(address.hasField("street")).isTrue();
        assertThat(address.hasField("city")).isTrue();
        assertThat(address.hasField("state")).isTrue();

        // 6. Verify Enum Status
        EnumMetadata status = registry.getEnum("Status");
        assertThat(status.enumName()).isEqualTo("Status");
        assertThat(status.values()).containsExactly("ACTIVE", "INACTIVE");
        assertThat(status.hasValue("ACTIVE")).isTrue();
        assertThat(status.hasValue("DELETED")).isFalse();
    }

    @Test
    @DisplayName("Should transform database-backed view with @@view and @@map")
    void shouldTransformDatabaseBackedView() {
        String schema = """
                view StudentSummary {
                    id             Int    @id
                    name           String
                    departmentName String @map("dept_name")

                    @@view
                    @@map("vw_student_summary")
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);

        assertThat(registry.containsViewModel("StudentSummary")).isTrue();
        ViewModelMetadata view = registry.getViewModel("StudentSummary");
        assertThat(view.isDatabaseBacked()).isTrue();
        assertThat(view.viewName()).isEqualTo("vw_student_summary");
        assertThat(view.isReadOnly()).isTrue();
        assertThat(view.getField("departmentName").dbColumnName()).isEqualTo("dept_name");
    }

    @Test
    @DisplayName("Should verify unified query AST construction against transformed ModelRegistry")
    void shouldConstructQueryAstFromTransformedRegistry() {
        String schema = """
                model Student {
                    id   Int    @id @default(autoincrement())
                    name String
                }
                view StudentDashboard {
                    id   Int    @map("s.id")
                    name String @map("s.name")
                    @@from(Student, as: "s")
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);
        ViewModelMetadata vm = registry.getViewModel("StudentDashboard");

        // Construct SelectQuery AST for the view model
        SelectQuery query = SelectQuery.from(vm.sourceModelName())
                .as(vm.sourceAlias())
                .column("s.id", "id")
                .column("s.name", "name")
                .build();

        assertThat(query.source().identifier()).isEqualTo("Student");
        assertThat(query.tableAlias()).isEqualTo("s");
        assertThat(query.columns()).hasSize(2);

        // Assert query safety guards prevent writing to read-only views
        assertThatThrownBy(() -> QueryGuards.assertWritable(vm, "INSERT"))
                .isInstanceOf(ReadOnlyViewException.class)
                .hasMessageContaining("Cannot perform INSERT on read-only view 'StudentDashboard'");

        assertThatThrownBy(() -> QueryGuards.createInsert(vm, Map.of("name", "Test")))
                .isInstanceOf(ReadOnlyViewException.class);
    }

    @Test
    @DisplayName("Should transform @auth directive on fields with multiple or single roles")
    void shouldTransformAuthDirectiveOnFields() {
        String schema = """
                model Employee {
                    id         Int    @id @default(autoincrement())
                    name       String
                    ssn        String @auth(roles: ["ADMIN"])
                    salary     Float  @auth(roles: ["ADMIN", "HR"])
                    notes      String @auth("MANAGER")
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);
        ModelMetadata employee = registry.getModel("Employee");

        FieldMetadata name = employee.getField("name");
        assertThat(name.hasAuthRoles()).isFalse();
        assertThat(name.authRoles()).isEmpty();

        FieldMetadata ssn = employee.getField("ssn");
        assertThat(ssn.hasAuthRoles()).isTrue();
        assertThat(ssn.authRoles()).containsExactly("ADMIN");

        FieldMetadata salary = employee.getField("salary");
        assertThat(salary.hasAuthRoles()).isTrue();
        assertThat(salary.authRoles()).containsExactly("ADMIN", "HR");

        FieldMetadata notes = employee.getField("notes");
        assertThat(notes.hasAuthRoles()).isTrue();
        assertThat(notes.authRoles()).containsExactly("MANAGER");
    }

    @Test
    @DisplayName("Should transform model-level and view-level @@auth, @@readonly, and field @injected")
    void shouldTransformModelViewAuthReadOnlyAndInjected() {
        String schema = """
                model AuditLog {
                    id        Int    @id @default(autoincrement())
                    message   String
                    tenantId  String @injected(from: "tenantId")
                    author    String @injected("auth.username")

                    @@auth(roles: ["ADMIN", "AUDITOR"])
                    @@readonly
                }

                view AuditSummary {
                    id      Int    @map("a.id")
                    message String @map("a.message")

                    @@from(AuditLog, as: "a")
                    @@auth("AUDITOR")
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);

        ModelMetadata logModel = registry.getModel("AuditLog");
        assertThat(logModel.isReadOnly()).isTrue();
        assertThat(logModel.hasAuthRoles()).isTrue();
        assertThat(logModel.authRoles()).containsExactly("ADMIN", "AUDITOR");

        FieldMetadata tenantId = logModel.getField("tenantId");
        assertThat(tenantId.isInjected()).isTrue();
        assertThat(tenantId.injectedFrom()).isEqualTo("tenantId");

        FieldMetadata author = logModel.getField("author");
        assertThat(author.isInjected()).isTrue();
        assertThat(author.injectedFrom()).isEqualTo("auth.username");

        ViewModelMetadata summaryView = registry.getViewModel("AuditSummary");
        assertThat(summaryView.isReadOnly()).isTrue();
        assertThat(summaryView.hasAuthRoles()).isTrue();
        assertThat(summaryView.authRoles()).containsExactly("AUDITOR");
    }

    @Test
    @DisplayName("Verify literal defaults (Int, Float, Boolean, String, Expressions, Null) are extracted into typed DefaultValue")
    void shouldTransformDefaultLiteralValuesAccurately() {
        String schema = """
                datasource db {
                    provider = "postgresql"
                }

                enum Role {
                    USER
                    ADMIN
                }

                model Item {
                    id        Int      @id @default(autoincrement())
                    count     Int      @default(0)
                    offset    Int      @default(-5)
                    price     Float    @default(9.99)
                    negFloat  Float    @default(-3.14)
                    active    Boolean  @default(true)
                    inactive  Boolean  @default(false)
                    status    String   @default("ACTIVE")
                    author    String   @default("John's")
                    empty     String   @default("")
                    role      Role     @default(USER)
                    none      String?  @default(null)
                    createdAt DateTime @default(now())
                    updatedAt DateTime @default(CURRENT_TIMESTAMP)
                    today     DateTime @default(CURRENT_DATE)
                    token     String   @default(gen_random_uuid())
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);
        ModelMetadata item = registry.getModel("Item");

        // Autoincrement
        assertThat(item.getField("id").defaultValue()).isEqualTo("autoincrement()");
        assertThat(item.getField("id").isGenerated()).isTrue();
        assertThat(item.getField("id").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("autoincrement()"));

        // Integers
        assertThat(item.getField("count").defaultValue()).isEqualTo("0");
        assertThat(item.getField("count").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("0"));
        assertThat(item.getField("offset").defaultValue()).isEqualTo("-5");
        assertThat(item.getField("offset").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("-5"));

        // Floats
        assertThat(item.getField("price").defaultValue()).isEqualTo("9.99");
        assertThat(item.getField("price").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("9.99"));
        assertThat(item.getField("negFloat").defaultValue()).isEqualTo("-3.14");
        assertThat(item.getField("negFloat").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("-3.14"));

        // Booleans
        assertThat(item.getField("active").defaultValue()).isEqualTo("true");
        assertThat(item.getField("active").defaultValueDefinition()).isEqualTo(new DefaultValue.BooleanValue(true));
        assertThat(item.getField("inactive").defaultValue()).isEqualTo("false");
        assertThat(item.getField("inactive").defaultValueDefinition()).isEqualTo(new DefaultValue.BooleanValue(false));

        // Strings
        assertThat(item.getField("status").defaultValue()).isEqualTo("ACTIVE");
        assertThat(item.getField("status").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("ACTIVE"));
        assertThat(item.getField("author").defaultValue()).isEqualTo("John's");
        assertThat(item.getField("author").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("John's"));
        assertThat(item.getField("empty").defaultValue()).isEqualTo("");
        assertThat(item.getField("empty").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue(""));

        // Enum identifier
        assertThat(item.getField("role").defaultValue()).isEqualTo("USER");
        assertThat(item.getField("role").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("USER"));

        // Null identifier
        assertThat(item.getField("none").defaultValue()).isEqualTo("NULL");
        assertThat(item.getField("none").defaultValueDefinition()).isEqualTo(new DefaultValue.NullValue());

        // Expressions
        assertThat(item.getField("createdAt").defaultValue()).isEqualTo("now()");
        assertThat(item.getField("createdAt").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("now()"));
        assertThat(item.getField("updatedAt").defaultValue()).isEqualTo("CURRENT_TIMESTAMP");
        assertThat(item.getField("updatedAt").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("CURRENT_TIMESTAMP"));
        assertThat(item.getField("today").defaultValue()).isEqualTo("CURRENT_DATE");
        assertThat(item.getField("today").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("CURRENT_DATE"));
        assertThat(item.getField("token").defaultValue()).isEqualTo("gen_random_uuid()");
        assertThat(item.getField("token").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("gen_random_uuid()"));
    }

    @Test
    @DisplayName("extractStringValue should handle all literal, identifier, and expression AST nodes")
    void shouldExtractStringValueFromAllAstNodes() {
        SourcePosition pos = SourcePosition.of(1, 1);

        assertThat(SchemaToMetadataTransformer.extractStringValue(new StringLiteralNode(pos, "hello"))).isEqualTo("hello");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new IntLiteralNode(pos, 42L, "42"))).isEqualTo("42");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new IntLiteralNode(pos, -10L, "-10"))).isEqualTo("-10");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new FloatLiteralNode(pos, 9.99, "9.99"))).isEqualTo("9.99");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new FloatLiteralNode(pos, -0.5, "-0.5"))).isEqualTo("-0.5");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new BooleanLiteralNode(pos, true))).isEqualTo("true");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new BooleanLiteralNode(pos, false))).isEqualTo("false");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new IdentifierNode(pos, "status"))).isEqualTo("status");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new QualifiedIdentifierNode(pos, List.of("user", "name")))).isEqualTo("user.name");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new FunctionCallNode(pos, "now", List.of()))).isEqualTo("now()");
        assertThat(SchemaToMetadataTransformer.extractStringValue(new FunctionCallNode(pos, "concat", List.of(new ArgumentNode(pos, null, new StringLiteralNode(pos, "a")))))).isEqualTo("concat('a')");
        assertThat(SchemaToMetadataTransformer.extractStringValue(null)).isNull();
    }

    @Test
    @DisplayName("serializeSqlExpression should serialize valid SQL expressions for all node types and reject unsupported nodes")
    void shouldSerializeSqlExpressionsAccurately() {
        SourcePosition pos = SourcePosition.of(1, 1);

        // concat('USER-', 42)
        FunctionCallNode concatFunc = new FunctionCallNode(pos, "concat", List.of(
                ArgumentNode.positional(pos, new StringLiteralNode(pos, "USER-")),
                ArgumentNode.positional(pos, new IntLiteralNode(pos, 42L, "42"))
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(concatFunc)).isEqualTo("concat('USER-', 42)");

        // Function calls containing multiple arguments of different types
        FunctionCallNode multiTypeFunc = new FunctionCallNode(pos, "record_event", List.of(
                ArgumentNode.positional(pos, new StringLiteralNode(pos, "order_created")),
                ArgumentNode.positional(pos, new IntLiteralNode(pos, 100L, "100")),
                ArgumentNode.positional(pos, new FloatLiteralNode(pos, 29.99, "29.99")),
                ArgumentNode.positional(pos, new BooleanLiteralNode(pos, true)),
                ArgumentNode.positional(pos, new IdentifierNode(pos, "user_id"))
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(multiTypeFunc))
                .isEqualTo("record_event('order_created', 100, 29.99, TRUE, user_id)");

        // Nested function calls
        FunctionCallNode nestedFunc = new FunctionCallNode(pos, "coalesce", List.of(
                ArgumentNode.positional(pos, new FunctionCallNode(pos, "nullif", List.of(
                        ArgumentNode.positional(pos, new IdentifierNode(pos, "status")),
                        ArgumentNode.positional(pos, new StringLiteralNode(pos, "PENDING"))
                ))),
                ArgumentNode.positional(pos, new StringLiteralNode(pos, "UNKNOWN"))
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(nestedFunc))
                .isEqualTo("coalesce(nullif(status, 'PENDING'), 'UNKNOWN')");

        // String arguments containing apostrophes
        FunctionCallNode apostropheFunc = new FunctionCallNode(pos, "greet", List.of(
                ArgumentNode.positional(pos, new StringLiteralNode(pos, "John's book"))
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(apostropheFunc))
                .isEqualTo("greet('John''s book')");

        // Named arguments: emitted as schema-neutral name: value
        FunctionCallNode namedArgFunc = new FunctionCallNode(pos, "make_interval", List.of(
                ArgumentNode.named(pos, "days", new IntLiteralNode(pos, 7L, "7")),
                ArgumentNode.named(pos, "hours", new IntLiteralNode(pos, 12L, "12"))
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(namedArgFunc))
                .isEqualTo("make_interval(days: 7, hours: 12)");

        // Array/list expressions: emitted as schema-neutral [...]
        ArrayLiteralNode arrayExpr = new ArrayLiteralNode(pos, List.of(
                new StringLiteralNode(pos, "admin"),
                new StringLiteralNode(pos, "user"),
                new StringLiteralNode(pos, "guest's")
        ));
        assertThat(SchemaToMetadataTransformer.serializeSqlExpression(arrayExpr))
                .isEqualTo("['admin', 'user', 'guest''s']");

        // Unsupported expressions producing clear errors
        AstNode unsupportedNode = new AstNode() {
            @Override
            public SourcePosition position() {
                return pos;
            }

            @Override
            public <R> R accept(AstVisitor<R> visitor) {
                return null;
            }
        };
        assertThatThrownBy(() -> SchemaToMetadataTransformer.serializeSqlExpression(unsupportedNode))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Unsupported expression AST node for SQL serialization: ");

        assertThatThrownBy(() -> SchemaToMetadataTransformer.extractStringValue(unsupportedNode))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Unsupported expression AST node for string extraction: ");
    }

    @Test
    @DisplayName("Verify edge case string literals (\"null\", \"true\", \"false\"), exponent notation, and expressions with typed arguments")
    void shouldTransformEdgeCaseDefaultsAccurately() {
        String schema = """
                datasource db {
                    provider = "postgresql"
                }

                model EdgeCases {
                    id         Int      @id @default(autoincrement())
                    strNull    String   @default("null")
                    strTrue    String   @default("true")
                    strFalse   String   @default("false")
                    scientific Float    @default(1.5e-3)
                    expLarge   Float    @default(1e5)
                    negExp     Float    @default(-3.14e-2)
                    prefixed   String   @default(concat("USER-", 42))
                    curDate    DateTime @default(CURRENT_DATE)
                    curTs      DateTime @default(CURRENT_TIMESTAMP)
                    uuid       String   @default(gen_random_uuid())
                }
                """;

        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);
        ModelMetadata model = registry.getModel("EdgeCases");

        // String "null", "true", "false" remain strings
        assertThat(model.getField("strNull").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("null"));
        assertThat(model.getField("strTrue").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("true"));
        assertThat(model.getField("strFalse").defaultValueDefinition()).isEqualTo(new DefaultValue.StringValue("false"));

        // Exponent notation numeric preservation
        assertThat(model.getField("scientific").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("1.5e-3"));
        assertThat(model.getField("expLarge").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("1e5"));
        assertThat(model.getField("negExp").defaultValueDefinition()).isEqualTo(new DefaultValue.NumericValue("-3.14e-2"));

        // Function call with typed string and numeric arguments
        assertThat(model.getField("prefixed").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("concat('USER-', 42)"));

        // Expressions
        assertThat(model.getField("curDate").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("CURRENT_DATE"));
        assertThat(model.getField("curTs").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("CURRENT_TIMESTAMP"));
        assertThat(model.getField("uuid").defaultValueDefinition()).isEqualTo(new DefaultValue.ExpressionValue("gen_random_uuid()"));
    }

    @Test
    @DisplayName("Should map Decimal, Date, Time, and UUID built-in scalars to BigDecimal, LocalDate, LocalTime, UUID")
    void shouldMapDecimalDateTimeAndUuidTypes() {
        String schema = """
                model TypedRecord {
                    id        UUID     @id
                    amount    Decimal
                    birthDate Date?
                    alarmTime Time?
                }
                """;
        ModelRegistry registry = SchemaToMetadataTransformer.transform(schema);
        ModelMetadata model = registry.getModel("TypedRecord");

        assertThat(model.getField("id").javaType()).isEqualTo(java.util.UUID.class);
        assertThat(model.getField("amount").javaType()).isEqualTo(java.math.BigDecimal.class);
        assertThat(model.getField("birthDate").javaType()).isEqualTo(java.time.LocalDate.class);
        assertThat(model.getField("alarmTime").javaType()).isEqualTo(java.time.LocalTime.class);
    }

    @Test
    @DisplayName("Parser facade should safely handle syntax or AST errors without UnsupportedOperationException")
    void shouldHandleParseAndAstErrorsSafely() {
        var res = com.graphorm.schema.parser.GraphOrmParserFacade.parseWithDiagnostics("model Bad { @@@ }", "schema.graphorm");
        assertThat(res.hasErrors()).isTrue();
        assertThat(res.diagnostics()).isNotEmpty();
    }
}
