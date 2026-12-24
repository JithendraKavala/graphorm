package com.graphorm.jdbc.migration;

import com.graphorm.core.metadata.ReferentialAction;
import com.graphorm.jdbc.ddl.ColumnDefinition;
import com.graphorm.jdbc.ddl.DatabaseSchema;
import com.graphorm.jdbc.ddl.ForeignKeyDefinition;
import com.graphorm.jdbc.ddl.TableDefinition;
import com.graphorm.jdbc.ddl.diff.DestructiveChange;
import com.graphorm.jdbc.ddl.diff.DestructiveChangeDetector;
import com.graphorm.jdbc.ddl.diff.SchemaDiff;
import com.graphorm.jdbc.ddl.diff.SchemaDiffer;
import com.graphorm.jdbc.dialect.PostgreSqlDialect;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.ds.PGSimpleDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Comprehensive integration tests for complex migration workflows in GraphORM:
 * <ul>
 *     <li>Multi-phase schema evolution (Enums, tables, check constraints, foreign keys, alter table add/drop column)</li>
 *     <li>Atomic transaction rollback on broken migrations with ledger integrity protection</li>
 *     <li>Strict SHA-256 checksum validation and tamper detection</li>
 *     <li>Idempotent re-runs on fully applied migrations</li>
 *     <li>Advisory lock concurrency control verification in PostgreSQL</li>
 *     <li>Destructive change detection on schema diffs</li>
 * </ul>
 */
@DisplayName("PostgreSQL Complex Migration Engine Integration Tests")
public class PostgresComplexMigrationIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(PostgresComplexMigrationIntegrationTest.class);

    private static PostgreSQLContainer<?> container;
    private static DataSource dataSource;
    private static PostgreSqlDialect dialect;
    private static MigrationManager manager;

    @TempDir
    static Path tempDir;

    @BeforeAll
    static void setUpAll() throws Exception {
        dialect = new PostgreSqlDialect();
        manager = new MigrationManager(dialect);

        boolean dockerAvailable = false;
        try {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            log.info("Docker daemon not accessible: {}. Falling back to local PostgreSQL instance.", t.getMessage());
        }

        if (dockerAvailable) {
            log.info("Starting Testcontainers PostgreSQL 16 container for Complex Migration Tests...");
            container = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("graphorm_complex_migration")
                    .withUsername("test_user")
                    .withPassword("test_password");
            container.start();

            PGSimpleDataSource ds = new PGSimpleDataSource();
            ds.setUrl(container.getJdbcUrl());
            ds.setUser(container.getUsername());
            ds.setPassword(container.getPassword());
            dataSource = ds;
        } else {
            log.info("Connecting to local PostgreSQL instance on localhost:5432 for Complex Migration Tests...");
            PGSimpleDataSource ds = new PGSimpleDataSource();
            ds.setServerNames(new String[]{"localhost"});
            ds.setPortNumbers(new int[]{5432});
            ds.setUser("postgres");
            ds.setPassword("");
            ds.setDatabaseName("postgres");
            dataSource = ds;
        }

        cleanTestEnvironment();
    }

    @BeforeEach
    void resetBeforeEach() throws Exception {
        cleanTestEnvironment();
    }

    @AfterEach
    void resetAfterEach() throws Exception {
        cleanTestEnvironment();
    }

    private static void cleanTestEnvironment() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE IF EXISTS _graphorm_migrations CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_tasks CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_projects CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_organizations CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_failed_table CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_gap_1 CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_gap_42 CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_gap_999 CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_semicolon_test CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_categories CASCADE;");
            stmt.execute("DROP TABLE IF EXISTS cm_project_members CASCADE;");
            stmt.execute("DROP TYPE IF EXISTS \"ProjectStatus\" CASCADE;");
            stmt.execute("DROP TYPE IF EXISTS \"OrgTier\" CASCADE;");
        }
    }

    @AfterAll
    static void tearDownAll() throws Exception {
        try {
            cleanTestEnvironment();
        } catch (Exception ignored) {
        }
        if (container != null && container.isRunning()) {
            container.stop();
        }
    }

    private Path createProgressiveMigrationsDir(String dirName) throws Exception {
        Path migrationsDir = tempDir.resolve(dirName);
        Files.createDirectories(migrationsDir);

        String m1 = """
                CREATE TYPE "OrgTier" AS ENUM ('STANDARD', 'ENTERPRISE', 'GOVERNMENT');
                CREATE TABLE cm_organizations (
                    id SERIAL PRIMARY KEY,
                    slug VARCHAR(64) NOT NULL UNIQUE,
                    name VARCHAR(255) NOT NULL,
                    tier "OrgTier" NOT NULL DEFAULT 'STANDARD',
                    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
                );
                """;
        Files.writeString(migrationsDir.resolve("0001_initial_organizations.sql"), m1);

        String m2 = """
                CREATE TYPE "ProjectStatus" AS ENUM ('PLANNING', 'ACTIVE', 'COMPLETED');
                CREATE TABLE cm_projects (
                    id SERIAL PRIMARY KEY,
                    organization_id INT NOT NULL REFERENCES cm_organizations(id) ON DELETE CASCADE,
                    title VARCHAR(255) NOT NULL,
                    status "ProjectStatus" NOT NULL DEFAULT 'PLANNING',
                    budget NUMERIC(12, 2) NOT NULL CHECK (budget > 0),
                    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
                );
                CREATE INDEX idx_cm_projects_org ON cm_projects(organization_id);
                """;
        Files.writeString(migrationsDir.resolve("0002_create_projects_and_enums.sql"), m2);

        String m3 = """
                CREATE TABLE cm_tasks (
                    id SERIAL PRIMARY KEY,
                    project_id INT NOT NULL REFERENCES cm_projects(id) ON DELETE CASCADE,
                    name VARCHAR(255) NOT NULL,
                    is_completed BOOLEAN NOT NULL DEFAULT FALSE
                );
                CREATE INDEX idx_cm_tasks_proj_comp ON cm_tasks(project_id, is_completed);
                ALTER TABLE cm_projects ADD COLUMN code VARCHAR(32) UNIQUE;
                """;
        Files.writeString(migrationsDir.resolve("0003_add_tasks_and_project_code.sql"), m3);
        return migrationsDir;
    }

    @Test
    @DisplayName("1. Multi-phase schema evolution: creates enums, tables, relations, and alters existing columns")
    void shouldExecuteMultiPhaseSchemaEvolution() throws Exception {
        Path migrationsDir = createProgressiveMigrationsDir("progressive_evolution");

        try (Connection conn = dataSource.getConnection()) {
            // Check status prior to execution
            MigrationStatus initialStatus = manager.status(migrationsDir, conn);
            assertThat(initialStatus.isUpToDate()).isFalse();
            assertThat(initialStatus.pendingMigrations()).hasSize(3);
            assertThat(initialStatus.appliedMigrations()).isEmpty();

            // Apply all 3 migrations
            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.appliedMigrationNames()).containsExactly(
                    "0001_initial_organizations",
                    "0002_create_projects_and_enums",
                    "0003_add_tasks_and_project_code"
            );
            assertThat(result.success()).isTrue();

            // Verify status after application
            MigrationStatus statusAfter = manager.status(migrationsDir, conn);
            assertThat(statusAfter.isUpToDate()).isTrue();
            assertThat(statusAfter.pendingMigrations()).isEmpty();
            assertThat(statusAfter.appliedMigrations()).hasSize(3);

            // Verify database operations work on evolved schema
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("INSERT INTO cm_organizations (slug, name, tier) VALUES ('nasa', 'National Aeronautics and Space Admin', 'GOVERNMENT');");
                stmt.execute("INSERT INTO cm_projects (organization_id, title, status, budget, code) VALUES (1, 'Artemis Lunar Base', 'ACTIVE', 50000000.00, 'ARTEMIS-1');");
                stmt.execute("INSERT INTO cm_tasks (project_id, name, is_completed) VALUES (1, 'Habitation Module Pressurization', true);");

                try (ResultSet rs = stmt.executeQuery("""
                        SELECT o.slug, o.tier, p.title, p.budget, p.code, t.name, t.is_completed
                        FROM cm_organizations o
                        JOIN cm_projects p ON o.id = p.organization_id
                        JOIN cm_tasks t ON p.id = t.project_id
                        WHERE o.slug = 'nasa'
                        """)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("slug")).isEqualTo("nasa");
                    assertThat(rs.getString("tier")).isEqualTo("GOVERNMENT");
                    assertThat(rs.getString("title")).isEqualTo("Artemis Lunar Base");
                    assertThat(rs.getBigDecimal("budget")).isEqualByComparingTo("50000000.00");
                    assertThat(rs.getString("code")).isEqualTo("ARTEMIS-1");
                    assertThat(rs.getString("name")).isEqualTo("Habitation Module Pressurization");
                    assertThat(rs.getBoolean("is_completed")).isTrue();
                }
            }
        }
    }

    @Test
    @DisplayName("2. Idempotency: re-applying when up-to-date executes 0 migrations")
    void shouldBeIdempotentWhenUpToDate() throws Exception {
        Path migrationsDir = createProgressiveMigrationsDir("progressive_idempotency");

        try (Connection conn = dataSource.getConnection()) {
            manager.apply(migrationsDir, conn);
            MigrationStatus status = manager.status(migrationsDir, conn);
            assertThat(status.isUpToDate()).isTrue();

            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.appliedMigrationNames()).isEmpty();
            assertThat(result.success()).isTrue();
        }
    }

    @Test
    @DisplayName("3. Tamper detection: altering applied migration file on disk is detected and blocks execution")
    void shouldDetectTamperingAndBlockExecution() throws Exception {
        Path migrationsDir = createProgressiveMigrationsDir("progressive_tamper");
        Path m1File = migrationsDir.resolve("0001_initial_organizations.sql");

        try (Connection conn = dataSource.getConnection()) {
            manager.apply(migrationsDir, conn);

            // Tamper with migration 1
            String tamperedContent = Files.readString(m1File) + "\n-- Tampered comment or modified query";
            Files.writeString(m1File, tamperedContent);

            MigrationStatus status = manager.status(migrationsDir, conn);
            assertThat(status.hasTampered()).isTrue();
            assertThat(status.tamperedMigrations()).hasSize(1);
            assertThat(status.tamperedMigrations().get(0).migrationName()).isEqualTo("0001_initial_organizations");

            assertThatThrownBy(() -> manager.apply(migrationsDir, conn))
                    .isInstanceOf(MigrationException.class)
                    .hasMessageContaining("Migration checksum mismatch for '0001_initial_organizations'");
        }
    }

    @Test
    @DisplayName("4. Atomic rollback: failed migration within a script rolls back completely and does not record to ledger")
    void shouldRollbackAtomicallyOnMigrationFailure() throws Exception {
        Path migrationsDir = tempDir.resolve("broken_migrations");
        Files.createDirectories(migrationsDir);

        // Script has a valid CREATE TABLE followed by an invalid SQL syntax error
        String brokenMigration = """
                CREATE TABLE cm_failed_table (id SERIAL PRIMARY KEY, name VARCHAR(100));
                ALTER TABLE cm_failed_table ADD COLUMN invalid_syntax_here BROKEN_TYPE_XYZ_NOT_EXIST;
                """;
        Files.writeString(migrationsDir.resolve("0010_broken_script.sql"), brokenMigration);

        try (Connection conn = dataSource.getConnection()) {
            assertThatThrownBy(() -> manager.apply(migrationsDir, conn))
                    .isInstanceOf(MigrationException.class)
                    .hasMessageContaining("Failed to apply migration '0010_broken_script'")
                    .hasCauseInstanceOf(SQLException.class);

            // Assert table cm_failed_table was rolled back and DOES NOT exist in PostgreSQL
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT to_regclass('public.cm_failed_table');")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1)).isNull();
            }

            // Assert _graphorm_migrations does not have entry for 0010_broken_script
            MigrationLedger ledger = new MigrationLedger();
            List<AppliedMigration> applied = ledger.getAppliedMigrations(conn);
            assertThat(applied).noneMatch(m -> m.name().equals("0010_broken_script"));
        }
    }

    @Test
    @DisplayName("5. Schema Differ & Destructive Change Detection on complex schema changes")
    void shouldDetectDestructiveChangesInSchemaDiff() {
        TableDefinition baseUsers = TableDefinition.builder("users")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("username").type("VARCHAR(100)").nullable(false).build())
                .addColumn(ColumnDefinition.builder("legacy_password_hash").type("VARCHAR(255)").nullable(true).build())
                .primaryKeyColumns(List.of("id"))
                .build();

        TableDefinition baseLogs = TableDefinition.builder("old_audit_logs")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .primaryKeyColumns(List.of("id"))
                .build();

        DatabaseSchema baseline = DatabaseSchema.builder()
                .addTable(baseUsers)
                .addTable(baseLogs)
                .addEnum("RoleType", List.of("ADMIN", "MEMBER"))
                .build();

        TableDefinition targetUsers = TableDefinition.builder("users")
                .addColumn(ColumnDefinition.builder("id").type("INTEGER").primaryKey(true).build())
                .addColumn(ColumnDefinition.builder("username").type("VARCHAR(100)").nullable(false).build())
                .addColumn(ColumnDefinition.builder("mfa_secret").type("VARCHAR(64)").nullable(true).build())
                // legacy_password_hash was dropped!
                .primaryKeyColumns(List.of("id"))
                .build();

        // old_audit_logs table was dropped!
        DatabaseSchema target = DatabaseSchema.builder()
                .addTable(targetUsers)
                .addEnum("RoleType", List.of("ADMIN", "MEMBER", "GUEST"))
                .build();

        SchemaDiff diff = SchemaDiffer.diff(baseline, target);
        assertThat(diff.isEmpty()).isFalse();
        assertThat(diff.droppedTables()).extracting(TableDefinition::name).containsExactly("old_audit_logs");
        assertThat(diff.alteredTables()).hasSize(1);
        assertThat(diff.alteredTables().get(0).droppedColumns()).extracting(ColumnDefinition::name).containsExactly("legacy_password_hash");

        List<DestructiveChange> destructive = DestructiveChangeDetector.detect(diff);
        assertThat(destructive).hasSize(2);
        assertThat(destructive).anyMatch(d -> d.type() == DestructiveChange.DestructiveType.DROP_TABLE
                && d.tableName().equals("old_audit_logs"));
        assertThat(destructive).anyMatch(d -> d.type() == DestructiveChange.DestructiveType.DROP_COLUMN
                && d.tableName().equals("users")
                && d.objectName().equals("legacy_password_hash"));
    }

    @Test
    @DisplayName("6. Advisory locking prevents concurrent migration conflict and releases cleanly")
    void shouldSafelyHandleAdvisoryLocking() throws Exception {
        AdvisoryLockManager lockManager = new AdvisoryLockManager(dialect);

        try (Connection conn = dataSource.getConnection()) {
            lockManager.acquireLock(conn);

            // Verify advisory lock is held in pg_locks
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND objid = " + AdvisoryLockManager.DEFAULT_LOCK_KEY)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isGreaterThanOrEqualTo(1);
            }

            lockManager.releaseLock(conn);

            // Verify advisory lock is released
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND objid = " + AdvisoryLockManager.DEFAULT_LOCK_KEY)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(0);
            }
        }
    }

    @Test
    @DisplayName("7. Empty and comment-only migration files execute cleanly and record in ledger")
    void shouldHandleEmptyAndCommentOnlyMigrations() throws Exception {
        Path migrationsDir = tempDir.resolve("empty_migrations");
        Files.createDirectories(migrationsDir);

        String commentOnly = """
                -- This is a comment-only migration file
                /* Multi-line comment block
                   with no executable SQL statements
                */
                """;
        Files.writeString(migrationsDir.resolve("0001_comment_only.sql"), commentOnly);
        Files.writeString(migrationsDir.resolve("0002_whitespace_only.sql"), "   \n\t\n   ");

        try (Connection conn = dataSource.getConnection()) {
            MigrationStatus status = manager.status(migrationsDir, conn);
            assertThat(status.pendingMigrations()).hasSize(2);

            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.success()).isTrue();
            assertThat(result.appliedMigrationNames()).containsExactly("0001_comment_only", "0002_whitespace_only");

            MigrationLedger ledger = new MigrationLedger();
            List<AppliedMigration> applied = ledger.getAppliedMigrations(conn);
            assertThat(applied).anyMatch(m -> m.name().equals("0001_comment_only"));
            assertThat(applied).anyMatch(m -> m.name().equals("0002_whitespace_only"));
        }
    }

    @Test
    @DisplayName("8. Non-contiguous sequence numbers: migrations with gaps apply in strict alphanumeric order")
    void shouldApplyMigrationsWithNumericalGapsInOrder() throws Exception {
        Path migrationsDir = tempDir.resolve("gap_migrations");
        Files.createDirectories(migrationsDir);

        Files.writeString(migrationsDir.resolve("0001_first.sql"), "CREATE TABLE cm_gap_1 (id SERIAL PRIMARY KEY);");
        Files.writeString(migrationsDir.resolve("0042_jump.sql"), "CREATE TABLE cm_gap_42 (id SERIAL PRIMARY KEY);");
        Files.writeString(migrationsDir.resolve("0999_final.sql"), "CREATE TABLE cm_gap_999 (id SERIAL PRIMARY KEY);");

        try (Connection conn = dataSource.getConnection()) {
            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.success()).isTrue();
            assertThat(result.appliedMigrationNames()).containsExactly("0001_first", "0042_jump", "0999_final");

            try (Statement stmt = conn.createStatement()) {
                stmt.execute("DROP TABLE cm_gap_1 CASCADE;");
                stmt.execute("DROP TABLE cm_gap_42 CASCADE;");
                stmt.execute("DROP TABLE cm_gap_999 CASCADE;");
            }
        }
    }

    @Test
    @DisplayName("9. Embedded semicolons in string literals and defaults do not break statement execution")
    void shouldHandleEmbeddedSemicolonsInStringLiterals() throws Exception {
        Path migrationsDir = tempDir.resolve("semicolon_migrations");
        Files.createDirectories(migrationsDir);

        String sql = """
                CREATE TABLE cm_semicolon_test (
                    id SERIAL PRIMARY KEY,
                    config_val VARCHAR(255) NOT NULL DEFAULT 'option_a=1;option_b=2;option_c=3;'
                );
                INSERT INTO cm_semicolon_test (config_val) VALUES ('direct;insert;with;semicolons;');
                """;
        Files.writeString(migrationsDir.resolve("0001_semicolons.sql"), sql);

        try (Connection conn = dataSource.getConnection()) {
            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.success()).isTrue();

            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT config_val FROM cm_semicolon_test;")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("config_val")).isEqualTo("direct;insert;with;semicolons;");
            }

            try (Statement stmt = conn.createStatement()) {
                stmt.execute("DROP TABLE cm_semicolon_test CASCADE;");
            }
        }
    }

    @Test
    @DisplayName("10. Self-referencing table with recursive foreign key and ON DELETE SET NULL")
    void shouldHandleSelfReferencingHierarchicalTable() throws Exception {
        Path migrationsDir = tempDir.resolve("self_ref_migrations");
        Files.createDirectories(migrationsDir);

        String sql = """
                CREATE TABLE cm_categories (
                    id SERIAL PRIMARY KEY,
                    name VARCHAR(100) NOT NULL,
                    parent_id INT REFERENCES cm_categories(id) ON DELETE SET NULL
                );
                INSERT INTO cm_categories (id, name, parent_id) VALUES (1, 'Engineering', NULL);
                INSERT INTO cm_categories (id, name, parent_id) VALUES (2, 'Computer Science', 1);
                INSERT INTO cm_categories (id, name, parent_id) VALUES (3, 'Software Engineering', 2);
                """;
        Files.writeString(migrationsDir.resolve("0001_categories.sql"), sql);

        try (Connection conn = dataSource.getConnection()) {
            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.success()).isTrue();

            // Verify hierarchy in database
            try (Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery("""
                        SELECT child.name AS child_name, parent.name AS parent_name
                        FROM cm_categories child
                        JOIN cm_categories parent ON child.parent_id = parent.id
                        WHERE child.id = 3;
                        """)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("child_name")).isEqualTo("Software Engineering");
                    assertThat(rs.getString("parent_name")).isEqualTo("Computer Science");
                }

                // Delete parent (id=2), child (id=3) parent_id becomes NULL due to ON DELETE SET NULL
                stmt.execute("DELETE FROM cm_categories WHERE id = 2;");
                try (ResultSet rs = stmt.executeQuery("SELECT parent_id FROM cm_categories WHERE id = 3;")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getObject("parent_id")).isNull();
                }

                stmt.execute("DROP TABLE cm_categories CASCADE;");
            }
        }
    }

    @Test
    @DisplayName("11. Multi-column composite primary keys and composite unique constraints")
    void shouldHandleCompositePrimaryKeysAndUniques() throws Exception {
        Path migrationsDir = tempDir.resolve("composite_migrations");
        Files.createDirectories(migrationsDir);

        String sql = """
                CREATE TABLE cm_project_members (
                    project_id INT NOT NULL,
                    user_id INT NOT NULL,
                    role VARCHAR(50) NOT NULL,
                    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (project_id, user_id),
                    CONSTRAINT uq_member_role UNIQUE (user_id, role)
                );
                INSERT INTO cm_project_members (project_id, user_id, role) VALUES (10, 100, 'LEAD');
                """;
        Files.writeString(migrationsDir.resolve("0001_composite_keys.sql"), sql);

        try (Connection conn = dataSource.getConnection()) {
            MigrationResult result = manager.apply(migrationsDir, conn);
            assertThat(result.success()).isTrue();

            try (Statement stmt = conn.createStatement()) {
                // Assert composite primary key rejection on duplicate (project_id, user_id)
                assertThatThrownBy(() -> stmt.execute("INSERT INTO cm_project_members (project_id, user_id, role) VALUES (10, 100, 'CONTRIBUTOR');"))
                        .isInstanceOf(SQLException.class);

                // Assert composite unique constraint rejection on duplicate (user_id, role)
                assertThatThrownBy(() -> stmt.execute("INSERT INTO cm_project_members (project_id, user_id, role) VALUES (20, 100, 'LEAD');"))
                        .isInstanceOf(SQLException.class);

                stmt.execute("DROP TABLE cm_project_members CASCADE;");
            }
        }
    }
}
