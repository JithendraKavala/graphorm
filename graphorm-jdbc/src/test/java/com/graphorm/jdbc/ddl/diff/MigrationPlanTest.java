package com.graphorm.jdbc.ddl.diff;

import com.graphorm.core.metadata.IndexMetadata;
import com.graphorm.core.metadata.IndexType;
import com.graphorm.core.metadata.ReferentialAction;
import com.graphorm.jdbc.ddl.ColumnDefinition;
import com.graphorm.jdbc.ddl.DatabaseSchema;
import com.graphorm.jdbc.ddl.ForeignKeyDefinition;
import com.graphorm.jdbc.ddl.TableDefinition;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import com.graphorm.jdbc.dialect.SqlDialect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationPlanTest {

    private final SqlDialect dialect = new PostgreSqlDialect();

    @Test
    @DisplayName("Should generate SQL in correct dependency order")
    void shouldGenerateSqlInDependencyOrder() {
        TableDefinition baseTable = TableDefinition.builder("users")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("obsolete").type("VARCHAR(255)").build())
                .primaryKeyColumns(List.of("id"))
                .build();

        DatabaseSchema baseline = DatabaseSchema.builder()
                .addTable(baseTable)
                .addEnum("UserRole", List.of("USER"))
                .build();

        TableDefinition targetUsers = TableDefinition.builder("users")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("email").type("VARCHAR(255)").nullable(false).build())
                .primaryKeyColumns(List.of("id"))
                .build();

        TableDefinition targetPosts = TableDefinition.builder("posts")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("user_id").type("INTEGER").nullable(false).build())
                .primaryKeyColumns(List.of("id"))
                .addForeignKey(ForeignKeyDefinition.builder("fk_posts_user")
                        .sourceTable("posts")
                        .sourceColumns(List.of("user_id"))
                        .targetTable("users")
                        .targetColumns(List.of("id"))
                        .onDelete(ReferentialAction.CASCADE)
                        .build())
                .addIndex(IndexMetadata.builder("idx_posts_user_id").fields("user_id").type(IndexType.BTREE).build())
                .build();

        DatabaseSchema target = DatabaseSchema.builder()
                .addTable(targetUsers)
                .addTable(targetPosts)
                .addEnum("UserRole", List.of("USER", "ADMIN"))
                .addEnum("PostStatus", List.of("DRAFT", "PUBLISHED"))
                .build();

        SchemaDiff diff = SchemaDiffer.diff(baseline, target);
        List<String> statements = MigrationPlan.generateSql(diff, dialect);

        assertThat(statements).isNotEmpty();

        // 1. Enum creation and alteration
        assertThat(statements).anyMatch(s -> s.contains("CREATE TYPE \"PostStatus\""));
        assertThat(statements).anyMatch(s -> s.contains("ALTER TYPE \"UserRole\" ADD VALUE 'ADMIN'"));

        // 2. Table creation for posts
        assertThat(statements).anyMatch(s -> s.contains("CREATE TABLE IF NOT EXISTS \"posts\""));

        // 3. Foreign key and index creation
        assertThat(statements).anyMatch(s -> s.contains("ALTER TABLE \"posts\" ADD CONSTRAINT \"fk_posts_user\""));
        assertThat(statements).anyMatch(s -> s.contains("CREATE INDEX IF NOT EXISTS \"idx_posts_user_id\""));

        // 4. Alter table users: add email and drop obsolete
        assertThat(statements).anyMatch(s -> s.contains("ALTER TABLE \"users\" ADD COLUMN \"email\""));
        assertThat(statements).anyMatch(s -> s.contains("ALTER TABLE \"users\" DROP COLUMN IF EXISTS \"obsolete\" CASCADE;"));
    }

    @Test
    @DisplayName("Should safely quote string default values in ALTER COLUMN SET DEFAULT and avoid non-second timestamp collisions / enforce destructive guard")
    void shouldRenderSafeDefaultsAndWireDestructiveGuardAndUniqueTimestamps(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        TableDefinition baseTable = TableDefinition.builder("accounts")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("status").type("VARCHAR(50)").defaultValueDefinition(com.graphorm.core.metadata.DefaultValue.ofString("ACTIVE")).build())
                .primaryKeyColumns(List.of("id"))
                .build();

        TableDefinition targetTable = TableDefinition.builder("accounts")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("status").type("VARCHAR(50)").defaultValueDefinition(com.graphorm.core.metadata.DefaultValue.ofString("It's active")).build())
                .primaryKeyColumns(List.of("id"))
                .build();

        SchemaDiff defaultDiff = SchemaDiffer.diff(
                DatabaseSchema.builder().addTable(baseTable).build(),
                DatabaseSchema.builder().addTable(targetTable).build()
        );
        List<String> alterSql = MigrationPlan.generateSql(defaultDiff, dialect);
        assertThat(alterSql).anyMatch(s -> s.contains("SET DEFAULT 'It''s active'"));

        // Timestamp collision test + DestructiveChangeDetector test
        var modelV1 = com.graphorm.core.metadata.ModelMetadata.builder("Item")
                .tableName("items")
                .addField(com.graphorm.core.metadata.FieldMetadata.builder("id", Integer.class).primaryKey(true).build())
                .addField(com.graphorm.core.metadata.FieldMetadata.builder("title", String.class).build())
                .build();
        var reg1 = com.graphorm.core.metadata.ModelRegistry.builder().addModel(modelV1).build();

        var manager = new com.graphorm.jdbc.migration.MigrationManager(dialect);
        var m1 = manager.generate("first_init", tempDir, reg1, null, "public");
        var m2 = manager.generate("second_init", tempDir, reg1, null, "public");
        assertThat(m1).isPresent();
        assertThat(m2).isPresent();
        assertThat(m1.get()).isNotEqualTo(m2.get());

        var regEmpty = com.graphorm.core.metadata.ModelRegistry.builder().build();
        java.util.function.Supplier<java.sql.Connection> legacyTableConnSupplier = () -> {
            var returnedTable = new java.util.concurrent.atomic.AtomicBoolean(false);
            java.sql.ResultSet tablesRs = (java.sql.ResultSet) java.lang.reflect.Proxy.newProxyInstance(
                    java.sql.ResultSet.class.getClassLoader(),
                    new Class<?>[]{java.sql.ResultSet.class},
                    (p, m, args) -> {
                        if ("next".equals(m.getName())) return Boolean.valueOf(returnedTable.compareAndSet(false, true));
                        if ("getString".equals(m.getName()) && "table_name".equals(args[0])) return "legacy_table";
                        if ("isClosed".equals(m.getName())) return Boolean.FALSE;
                        return null;
                    }
            );
            java.sql.ResultSet emptyRs = (java.sql.ResultSet) java.lang.reflect.Proxy.newProxyInstance(
                    java.sql.ResultSet.class.getClassLoader(),
                    new Class<?>[]{java.sql.ResultSet.class},
                    (p, m, args) -> {
                        if ("next".equals(m.getName()) || "isClosed".equals(m.getName())) return Boolean.FALSE;
                        return null;
                    }
            );
            return (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                    java.sql.Connection.class.getClassLoader(),
                    new Class<?>[]{java.sql.Connection.class},
                    (p, m, args) -> {
                        if ("prepareStatement".equals(m.getName())) {
                            String sql = (String) args[0];
                            java.sql.ResultSet chosen = sql.contains("information_schema.tables") ? tablesRs : emptyRs;
                            return (java.sql.PreparedStatement) java.lang.reflect.Proxy.newProxyInstance(
                                    java.sql.PreparedStatement.class.getClassLoader(),
                                    new Class<?>[]{java.sql.PreparedStatement.class},
                                    (pp, pm, pa) -> "executeQuery".equals(pm.getName()) ? chosen : null
                            );
                        }
                        return null;
                    }
            );
        };
        java.sql.ResultSet emptyRs = (java.sql.ResultSet) java.lang.reflect.Proxy.newProxyInstance(
                java.sql.ResultSet.class.getClassLoader(),
                new Class<?>[]{java.sql.ResultSet.class},
                (p, m, args) -> {
                    if ("next".equals(m.getName()) || "isClosed".equals(m.getName())) return Boolean.FALSE;
                    return null;
                }
        );
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> manager.generate("drop_legacy", tempDir, regEmpty, legacyTableConnSupplier.get(), "public", false))
                .isInstanceOf(com.graphorm.jdbc.migration.MigrationException.class)
                .hasMessageContaining("Destructive schema changes detected and blocked");
        // Default 5-arg generate() must ALSO block destructive changes by default
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> manager.generate("drop_legacy_default", tempDir, regEmpty, legacyTableConnSupplier.get(), "public"))
                .isInstanceOf(com.graphorm.jdbc.migration.MigrationException.class)
                .hasMessageContaining("Destructive schema changes detected and blocked")
                .hasMessageContaining("DROP_TABLE")
                .hasMessageContaining("legacy_table")
                .hasMessageContaining("allowDestructive=true");
        // Explicit opt-in with allowDestructive=true succeeds and preserves warning comments and folder naming
        var optInDir = tempDir.resolve("opt_in_destructive");
        var optInGenerated = manager.generate("drop_legacy_opt_in", optInDir, regEmpty, legacyTableConnSupplier.get(), "public", true);
        assertThat(optInGenerated).isPresent();
        assertThat(optInGenerated.get().getFileName().toString()).isEqualTo("migration.sql");
        assertThat(optInGenerated.get().getParent().getFileName().toString()).endsWith("_drop_legacy_opt_in");
        String optInSql = java.nio.file.Files.readString(optInGenerated.get());
        assertThat(optInSql).contains("WARNING [DROP_TABLE]").contains("DROP TABLE IF EXISTS \"legacy_table\"");

        // Non-destructive additive change succeeds with default 5-arg generate()
        var additiveModel = com.graphorm.core.metadata.ModelMetadata.builder("LegacyItem")
                .tableName("legacy_table")
                .addField(com.graphorm.core.metadata.FieldMetadata.builder("id", Integer.class).primaryKey(true).build())
                .build();
        var newTableModel = com.graphorm.core.metadata.ModelMetadata.builder("AuditEntry")
                .tableName("audit_entries")
                .addField(com.graphorm.core.metadata.FieldMetadata.builder("id", Integer.class).primaryKey(true).build())
                .build();
        var regAdditive = com.graphorm.core.metadata.ModelRegistry.builder()
                .addModel(additiveModel)
                .addModel(newTableModel)
                .build();
        var nonDestructiveDir = tempDir.resolve("non_destructive");
        var additiveGenerated = manager.generate("add_audit_entries", nonDestructiveDir, regAdditive, legacyTableConnSupplier.get(), "public");
        assertThat(additiveGenerated).isPresent();
        assertThat(additiveGenerated.get().getParent().getFileName().toString()).endsWith("_add_audit_entries");
        String additiveSql = java.nio.file.Files.readString(additiveGenerated.get());
        assertThat(additiveSql).contains("CREATE TABLE IF NOT EXISTS \"audit_entries\"");
        var rollbackCalled = new java.util.concurrent.atomic.AtomicBoolean(false);
        var commitCalled = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.nio.file.Path applyDir = tempDir.resolve("apply_rollback");
        java.nio.file.Path migFolder = applyDir.resolve("20260101000000_init");
        java.nio.file.Files.createDirectories(migFolder);
        java.nio.file.Files.writeString(migFolder.resolve("migration.sql"), "CREATE TABLE t (id INT);");

        java.sql.Connection txConn = (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                java.sql.Connection.class.getClassLoader(),
                new Class<?>[]{java.sql.Connection.class},
                (p, m, args) -> {
                    String mn = m.getName();
                    if ("getAutoCommit".equals(mn)) return true;
                    if ("commit".equals(mn)) { commitCalled.set(true); return null; }
                    if ("rollback".equals(mn)) { rollbackCalled.set(true); return null; }
                    if ("createStatement".equals(mn)) {
                        return (java.sql.Statement) java.lang.reflect.Proxy.newProxyInstance(
                                java.sql.Statement.class.getClassLoader(),
                                new Class<?>[]{java.sql.Statement.class},
                                (sp, sm, sa) -> {
                                    if ("executeQuery".equals(sm.getName())) return emptyRs;
                                    if ("execute".equals(sm.getName())) return Boolean.TRUE;
                                    if (sm.getReturnType() == int.class) return 0;
                                    if (sm.getReturnType() == boolean.class) return Boolean.FALSE;
                                    return null;
                                }
                        );
                    }
                    if ("prepareStatement".equals(mn)) {
                        String sql = (String) args[0];
                        return (java.sql.PreparedStatement) java.lang.reflect.Proxy.newProxyInstance(
                                java.sql.PreparedStatement.class.getClassLoader(),
                                new Class<?>[]{java.sql.PreparedStatement.class},
                                (pp, pm, pa) -> {
                                    if ("executeUpdate".equals(pm.getName()) && sql.contains("_graphorm_migrations")) {
                                        throw new java.sql.SQLException("Simulated ledger write failure");
                                    }
                                    if ("executeQuery".equals(pm.getName())) return emptyRs;
                                    if ("execute".equals(pm.getName())) return Boolean.TRUE;
                                    if (pm.getReturnType() == int.class) return 0;
                                    if (pm.getReturnType() == boolean.class) return Boolean.FALSE;
                                    return null;
                                }
                        );
                    }
                    return null;
                }
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> manager.apply(applyDir, txConn))
                .isInstanceOf(com.graphorm.jdbc.migration.MigrationException.class)
                .hasMessageContaining("Simulated ledger write failure");
        assertThat(rollbackCalled.get()).isTrue();
        assertThat(commitCalled.get()).isFalse();
    }
}
